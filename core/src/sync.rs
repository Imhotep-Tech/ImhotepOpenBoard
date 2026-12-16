#[cfg(not(test))]
use openboard_sync::DEFAULT_PBKDF2_ITERATIONS;
use openboard_sync::{
    ConflictChoice, ConflictEntityKind, ConflictKind, ConflictResolution, SNAPSHOT_FORMAT, SNAPSHOT_VERSION,
    SyncConflict, SyncCycle, SyncLabel, SyncLane, SyncModule, SyncPersonalTask, SyncPin, SyncProject, SyncRoutine,
    SyncSnapshot, SyncTask, SyncTaskChange, SyncTodayCategory, apply_resolutions, decrypt_snapshot,
    encrypt_snapshot_with_iterations, merge_snapshots,
};
use rusqlite::Connection;

use crate::db;
use crate::error::CoreError;
use crate::model::{
    AgentSession, Cycle, Lane, Module, PersonalTask, Pin, PinKind, Priority, Project, Routine, RoutineFrequency,
    TaskChange, TaskItem, TaskKind, TaskLabel, TaskStatus, ThemeMode, TodayCategory,
};

const META_BASE_SNAPSHOT: &str = "base_snapshot";
const META_LAST_REMOTE_SHA: &str = "last_remote_sha";
const META_LAST_SYNCED_AT: &str = "last_synced_at";
const META_PENDING_REMOTE_SNAPSHOT: &str = "pending_remote_snapshot";
const META_PENDING_REMOTE_SHA: &str = "pending_remote_sha";
const META_PENDING_CONFLICTS: &str = "pending_conflicts";
const META_PENDING_PUSH_SNAPSHOT: &str = "pending_push_snapshot";

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum SyncConflictEntityKind {
    Project,
    Lane,
    Label,
    Cycle,
    Module,
    Task,
    PersonalTask,
    TodayCategory,
    Routine,
    Pin,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum SyncConflictKind {
    FieldConflict,
    DeleteVsEdit,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SyncConflictRecord {
    pub id: String,
    pub entity_kind: SyncConflictEntityKind,
    pub entity_id: String,
    pub entity_label: String,
    pub field: String,
    pub kind: SyncConflictKind,
    pub base_value: Option<String>,
    pub local_value: Option<String>,
    pub remote_value: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum SyncConflictChoice {
    UseLocal,
    UseRemote,
    UseCustom { value: String },
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SyncConflictResolution {
    pub conflict_id: String,
    pub choice: SyncConflictChoice,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SyncStatusInfo {
    pub last_remote_sha: Option<String>,
    pub last_synced_at: Option<i64>,
    pub has_pending_conflicts: bool,
    pub pending_remote_sha: Option<String>,
    pub local_dirty: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SyncMergeOutcome {
    pub has_conflicts: bool,
    pub conflicts: Vec<SyncConflictRecord>,
    /// Present when `has_conflicts` is false and the merged state differs from remote (needs PUT to GitHub).
    pub encrypted_payload: Option<String>,
    pub needs_push: bool,
}

pub(crate) fn snapshot_from_db(conn: &Connection) -> Result<SyncSnapshot, CoreError> {
    let projects = db::projects(conn, true)?
        .into_iter()
        .map(|p| SyncProject {
            id: p.id,
            name: p.name,
            notes: p.notes,
            archived: p.archived,
            sort_order: p.sort_order,
            created_at: p.created_at,
            key: p.key,
            icon: p.icon,
            color: p.color,
            theme_colors: p.theme_colors,
            theme_mode: p.theme_mode.as_str().to_string(),
            theme_intensity: p.theme_intensity,
            theme_grain: p.theme_grain,
        })
        .collect();
    let lanes = db::all_lanes(conn)?
        .into_iter()
        .map(|l| SyncLane {
            id: l.id,
            project_id: l.project_id,
            name: l.name,
            status: l.status.as_str().to_string(),
            sort_order: l.sort_order,
        })
        .collect();
    let labels = db::all_labels(conn)?
        .into_iter()
        .map(|l| SyncLabel {
            id: l.id,
            project_id: l.project_id,
            name: l.name,
            color: l.color,
            sort_order: l.sort_order,
        })
        .collect();
    let cycles = db::cycles(conn, None)?
        .into_iter()
        .map(|c| SyncCycle {
            id: c.id,
            project_id: c.project_id,
            name: c.name,
            start_date: c.start_date,
            end_date: c.end_date,
            sort_order: c.sort_order,
        })
        .collect();
    let modules = db::modules(conn, None)?
        .into_iter()
        .map(|m| SyncModule {
            id: m.id,
            project_id: m.project_id,
            name: m.name,
            description: m.description,
            sort_order: m.sort_order,
        })
        .collect();
    let tasks = db::all_tasks(conn)?
        .into_iter()
        .map(|t| SyncTask {
            id: t.id,
            project_id: t.project_id,
            lane_id: t.lane_id,
            number: t.number,
            title: t.title,
            notes: t.notes,
            status: t.status.as_str().to_string(),
            priority: priority_to_str(t.priority).to_string(),
            due_date: t.due_date,
            today_date: t.today_date,
            sort_order: t.sort_order,
            created_at: t.created_at,
            completed_at: t.completed_at,
            label_ids: t.label_ids,
            kind: kind_to_str(t.kind).to_string(),
            cycle_id: t.cycle_id,
            module_id: t.module_id,
            archived_at: t.archived_at,
        })
        .collect();
    let personal_tasks = db::all_personal_tasks(conn)?
        .into_iter()
        .map(|t| SyncPersonalTask {
            id: t.id,
            title: t.title,
            notes: t.notes,
            scheduled_date: t.scheduled_date,
            priority: priority_to_str(t.priority).to_string(),
            category_id: t.category_id,
            routine_id: t.routine_id,
            sort_order: t.sort_order,
            created_at: t.created_at,
            completed_at: t.completed_at,
        })
        .collect();
    let today_categories = db::all_today_categories(conn)?
        .into_iter()
        .map(|c| SyncTodayCategory {
            id: c.id,
            name: c.name,
            color: c.color,
            sort_order: c.sort_order,
            created_at: c.created_at,
        })
        .collect();
    let routines = db::all_routines(conn)?
        .into_iter()
        .map(|r| SyncRoutine {
            id: r.id,
            title: r.title,
            notes: r.notes,
            priority: priority_to_str(r.priority).to_string(),
            category_id: r.category_id,
            frequency: r.frequency.as_str().to_string(),
            days_of_week: r.days_of_week,
            day_of_month: r.day_of_month,
            yearly_dates: r.yearly_dates,
            enabled: r.enabled,
            last_generated_date: r.last_generated_date,
            sort_order: r.sort_order,
            created_at: r.created_at,
        })
        .collect();
    let pins = db::pins(conn, None)?
        .into_iter()
        .map(|p| SyncPin {
            id: p.id,
            project_id: p.project_id,
            kind: pin_kind_to_str(p.kind).to_string(),
            item_id: p.item_id,
            sort_order: p.sort_order,
        })
        .collect();
    let history = db::task_changes(conn, None)?
        .into_iter()
        .map(|h| SyncTaskChange {
            task_id: h.task_id,
            at: h.at,
            field: h.field,
            old_value: h.old_value,
            new_value: h.new_value,
        })
        .collect();
    let tombstones = db::all_tombstones(conn)?;

    let mut snap = SyncSnapshot {
        format: SNAPSHOT_FORMAT.to_string(),
        version: SNAPSHOT_VERSION,
        exported_at: db::now_millis(),
        projects,
        lanes,
        labels,
        cycles,
        modules,
        tasks,
        personal_tasks,
        today_categories,
        routines,
        pins,
        history,
        tombstones,
    };
    snap.normalize();
    Ok(snap)
}

pub(crate) fn apply_snapshot_to_db(conn: &mut Connection, snap: &SyncSnapshot) -> Result<(), CoreError> {
    let transaction = conn.transaction()?;
    transaction.execute_batch(
        "DELETE FROM task_change; DELETE FROM pin; DELETE FROM task_label; DELETE FROM task;
         DELETE FROM personal_task; DELETE FROM routine; DELETE FROM today_category;
         DELETE FROM label; DELETE FROM cycle; DELETE FROM module; DELETE FROM lane; DELETE FROM project;",
    )?;

    for p in &snap.projects {
        let project = Project {
            id: p.id.clone(),
            name: p.name.clone(),
            notes: p.notes.clone(),
            archived: p.archived,
            sort_order: p.sort_order,
            created_at: p.created_at,
            key: p.key.clone(),
            icon: p.icon.clone(),
            color: p.color.clone(),
            theme_colors: p.theme_colors.clone(),
            theme_mode: ThemeMode::parse(&p.theme_mode).unwrap_or(ThemeMode::Auto),
            theme_intensity: p.theme_intensity.clamp(0, 100),
            theme_grain: p.theme_grain.clamp(0, 100),
        };
        db::upsert_project(&transaction, &project)?;
    }

    for l in &snap.lanes {
        let lane = Lane {
            id: l.id.clone(),
            project_id: l.project_id.clone(),
            name: l.name.clone(),
            status: TaskStatus::parse(&l.status).unwrap_or(TaskStatus::Todo),
            sort_order: l.sort_order,
        };
        db::upsert_lane(&transaction, &lane)?;
    }

    for l in &snap.labels {
        let label = TaskLabel {
            id: l.id.clone(),
            project_id: l.project_id.clone(),
            name: l.name.clone(),
            color: l.color.clone(),
            sort_order: l.sort_order,
        };
        db::upsert_label(&transaction, &label)?;
    }

    for c in &snap.cycles {
        let cycle = Cycle {
            id: c.id.clone(),
            project_id: c.project_id.clone(),
            name: c.name.clone(),
            start_date: c.start_date.clone(),
            end_date: c.end_date.clone(),
            sort_order: c.sort_order,
        };
        db::upsert_cycle(&transaction, &cycle)?;
    }

    for m in &snap.modules {
        let module = Module {
            id: m.id.clone(),
            project_id: m.project_id.clone(),
            name: m.name.clone(),
            description: m.description.clone(),
            sort_order: m.sort_order,
        };
        db::upsert_module(&transaction, &module)?;
    }

    for t in &snap.tasks {
        let task = TaskItem {
            id: t.id.clone(),
            project_id: t.project_id.clone(),
            lane_id: t.lane_id.clone(),
            number: t.number,
            title: t.title.clone(),
            notes: t.notes.clone(),
            status: TaskStatus::parse(&t.status).unwrap_or(TaskStatus::Todo),
            priority: parse_priority(&t.priority),
            due_date: t.due_date.clone(),
            today_date: t.today_date.clone(),
            sort_order: t.sort_order,
            created_at: t.created_at,
            completed_at: t.completed_at,
            commit_id: None,
            commit_date: None,
            label_ids: t.label_ids.clone(),
            kind: parse_kind(&t.kind),
            cycle_id: t.cycle_id.clone(),
            module_id: t.module_id.clone(),
            archived_at: t.archived_at,
            agent: String::new(),
            agent_session: AgentSession::None,
            agent_claim: String::new(),
        };
        db::upsert_task(&transaction, &task)?;
        db::set_task_labels(&transaction, &task.id, &task.label_ids)?;
    }

    for p in &snap.projects {
        db::sync_next_number(&transaction, &p.id)?;
    }

    for c in &snap.today_categories {
        let cat = TodayCategory {
            id: c.id.clone(),
            name: c.name.clone(),
            color: c.color.clone(),
            sort_order: c.sort_order,
            created_at: c.created_at,
        };
        db::upsert_today_category(&transaction, &cat)?;
    }

    for r in &snap.routines {
        let routine = Routine {
            id: r.id.clone(),
            title: r.title.clone(),
            notes: r.notes.clone(),
            priority: parse_priority(&r.priority),
            category_id: r.category_id.clone(),
            frequency: RoutineFrequency::parse(&r.frequency).unwrap_or(RoutineFrequency::Weekly),
            days_of_week: r.days_of_week.clone(),
            day_of_month: r.day_of_month,
            yearly_dates: r.yearly_dates.clone(),
            enabled: r.enabled,
            last_generated_date: r.last_generated_date.clone(),
            sort_order: r.sort_order,
            created_at: r.created_at,
        };
        db::upsert_routine(&transaction, &routine)?;
    }

    for t in &snap.personal_tasks {
        let task = PersonalTask {
            id: t.id.clone(),
            title: t.title.clone(),
            notes: t.notes.clone(),
            scheduled_date: t.scheduled_date.clone(),
            priority: parse_priority(&t.priority),
            category_id: t.category_id.clone(),
            routine_id: t.routine_id.clone(),
            sort_order: t.sort_order,
            created_at: t.created_at,
            completed_at: t.completed_at,
        };
        db::upsert_personal_task(&transaction, &task)?;
    }

    for pin in &snap.pins {
        let kind = parse_pin_kind(&pin.kind);
        let record = Pin {
            id: pin.id.clone(),
            project_id: pin.project_id.clone(),
            kind,
            item_id: pin.item_id.clone(),
            sort_order: pin.sort_order,
        };
        db::upsert_pin(&transaction, &record)?;
    }

    for h in &snap.history {
        let change = TaskChange {
            task_id: h.task_id.clone(),
            at: h.at,
            field: h.field.clone(),
            old_value: h.old_value.clone(),
            new_value: h.new_value.clone(),
            actor: String::new(),
            outcome: String::new(),
            seq: 0,
        };
        db::record_change(&transaction, &change, false)?;
    }

    db::replace_tombstones(&transaction, &snap.tombstones)?;
    transaction.commit()?;
    Ok(())
}

pub(crate) fn status(conn: &Connection) -> Result<SyncStatusInfo, CoreError> {
    let last_remote_sha = db::get_sync_meta(conn, META_LAST_REMOTE_SHA)?;
    let last_synced_at = db::get_sync_meta(conn, META_LAST_SYNCED_AT)?.and_then(|s| s.parse::<i64>().ok());
    let pending_remote_sha = db::get_sync_meta(conn, META_PENDING_REMOTE_SHA)?;
    let has_pending_conflicts = db::get_sync_meta(conn, META_PENDING_CONFLICTS)?.is_some();

    let local_dirty = match load_snapshot_meta(conn, META_BASE_SNAPSHOT)? {
        None => true,
        Some(base) => {
            let current = snapshot_from_db(conn)?;
            !snapshots_equal_ignoring_timestamp(&base, &current)
        }
    };

    Ok(SyncStatusInfo { last_remote_sha, last_synced_at, has_pending_conflicts, pending_remote_sha, local_dirty })
}

#[cfg(not(test))]
const SYNC_PBKDF2_ITERATIONS: u32 = DEFAULT_PBKDF2_ITERATIONS;
#[cfg(test)]
const SYNC_PBKDF2_ITERATIONS: u32 = 1_000;

pub(crate) fn export_encrypted(conn: &Connection, passphrase: &str) -> Result<String, CoreError> {
    let snap = snapshot_from_db(conn)?;
    let payload = encrypt_snapshot_with_iterations(&snap, passphrase, SYNC_PBKDF2_ITERATIONS)?;
    save_snapshot_meta(conn, META_PENDING_PUSH_SNAPSHOT, &snap)?;
    Ok(payload)
}

pub(crate) fn merge_remote(
    conn: &mut Connection,
    remote_encrypted: &str,
    remote_sha: &str,
    passphrase: &str,
) -> Result<SyncMergeOutcome, CoreError> {
    let remote = decrypt_snapshot(remote_encrypted, passphrase)?;
    let base = load_snapshot_meta(conn, META_BASE_SNAPSHOT)?;
    let local = snapshot_from_db(conn)?;
    let result = merge_snapshots(base.as_ref(), &local, &remote);

    if !result.conflicts.is_empty() {
        save_snapshot_meta(conn, META_PENDING_REMOTE_SNAPSHOT, &remote)?;
        db::set_sync_meta(conn, META_PENDING_REMOTE_SHA, remote_sha)?;
        let conflicts_json = serde_json::to_string(&result.conflicts).map_err(|e| CoreError::sync(e.to_string()))?;
        db::set_sync_meta(conn, META_PENDING_CONFLICTS, &conflicts_json)?;
        return Ok(SyncMergeOutcome {
            has_conflicts: true,
            conflicts: result.conflicts.into_iter().map(to_conflict_record).collect(),
            encrypted_payload: None,
            needs_push: false,
        });
    }

    let local_changed = !snapshots_equal_ignoring_timestamp(&local, &result.merged);
    if local_changed {
        apply_snapshot_to_db(conn, &result.merged)?;
    }

    clear_pending(conn)?;

    let needs_push = !snapshots_equal_ignoring_timestamp(&remote, &result.merged);
    if !needs_push {
        // Remote already matches merged state; update base & sha immediately.
        save_snapshot_meta(conn, META_BASE_SNAPSHOT, &result.merged)?;
        db::delete_sync_meta(conn, META_PENDING_PUSH_SNAPSHOT)?;
        db::set_sync_meta(conn, META_LAST_REMOTE_SHA, remote_sha)?;
        db::set_sync_meta(conn, META_LAST_SYNCED_AT, &db::now_millis().to_string())?;
        return Ok(SyncMergeOutcome {
            has_conflicts: false,
            conflicts: Vec::new(),
            encrypted_payload: None,
            needs_push: false,
        });
    }

    let payload = encrypt_snapshot_with_iterations(&result.merged, passphrase, SYNC_PBKDF2_ITERATIONS)?;
    save_snapshot_meta(conn, META_PENDING_PUSH_SNAPSHOT, &result.merged)?;
    Ok(SyncMergeOutcome {
        has_conflicts: false,
        conflicts: Vec::new(),
        encrypted_payload: Some(payload),
        needs_push: true,
    })
}

pub(crate) fn pending_conflicts(conn: &Connection) -> Result<Vec<SyncConflictRecord>, CoreError> {
    let Some(json) = db::get_sync_meta(conn, META_PENDING_CONFLICTS)? else {
        return Ok(Vec::new());
    };
    let conflicts: Vec<SyncConflict> =
        serde_json::from_str(&json).map_err(|e| CoreError::sync(format!("bad pending conflicts: {e}")))?;
    Ok(conflicts.into_iter().map(to_conflict_record).collect())
}

pub(crate) fn resolve_conflicts(
    conn: &mut Connection,
    resolutions: &[SyncConflictResolution],
    passphrase: &str,
) -> Result<String, CoreError> {
    let remote = load_snapshot_meta(conn, META_PENDING_REMOTE_SNAPSHOT)?
        .ok_or_else(|| CoreError::sync("There are no pending sync conflicts to resolve."))?;
    let base = load_snapshot_meta(conn, META_BASE_SNAPSHOT)?;
    let local = snapshot_from_db(conn)?;
    let merge_result = merge_snapshots(base.as_ref(), &local, &remote);

    let mapped: Vec<ConflictResolution> = resolutions
        .iter()
        .map(|r| ConflictResolution {
            conflict_id: r.conflict_id.clone(),
            choice: match &r.choice {
                SyncConflictChoice::UseLocal => ConflictChoice::UseLocal,
                SyncConflictChoice::UseRemote => ConflictChoice::UseRemote,
                SyncConflictChoice::UseCustom { value } => ConflictChoice::UseCustom(value.clone()),
            },
        })
        .collect();

    let resolved = apply_resolutions(&merge_result.merged, &local, &remote, &merge_result.conflicts, &mapped)?;
    apply_snapshot_to_db(conn, &resolved)?;
    clear_pending(conn)?;
    let payload = encrypt_snapshot_with_iterations(&resolved, passphrase, SYNC_PBKDF2_ITERATIONS)?;
    save_snapshot_meta(conn, META_PENDING_PUSH_SNAPSHOT, &resolved)?;
    Ok(payload)
}

pub(crate) fn mark_pushed(conn: &Connection, new_remote_sha: &str) -> Result<(), CoreError> {
    let pushed_snap = match load_snapshot_meta(conn, META_PENDING_PUSH_SNAPSHOT)? {
        Some(snap) => snap,
        None => snapshot_from_db(conn)?,
    };
    save_snapshot_meta(conn, META_BASE_SNAPSHOT, &pushed_snap)?;
    db::delete_sync_meta(conn, META_PENDING_PUSH_SNAPSHOT)?;
    db::set_sync_meta(conn, META_LAST_REMOTE_SHA, new_remote_sha)?;
    db::set_sync_meta(conn, META_LAST_SYNCED_AT, &db::now_millis().to_string())?;
    clear_pending(conn)?;
    Ok(())
}

pub(crate) fn reset_state(conn: &Connection) -> Result<(), CoreError> {
    db::clear_all_sync_meta(conn)
}

fn clear_pending(conn: &Connection) -> Result<(), CoreError> {
    db::delete_sync_meta(conn, META_PENDING_REMOTE_SNAPSHOT)?;
    db::delete_sync_meta(conn, META_PENDING_REMOTE_SHA)?;
    db::delete_sync_meta(conn, META_PENDING_CONFLICTS)?;
    Ok(())
}

fn load_snapshot_meta(conn: &Connection, key: &str) -> Result<Option<SyncSnapshot>, CoreError> {
    let Some(json) = db::get_sync_meta(conn, key)? else {
        return Ok(None);
    };
    let snap: SyncSnapshot = serde_json::from_str(&json).map_err(|e| CoreError::sync(e.to_string()))?;
    Ok(Some(snap))
}

fn save_snapshot_meta(conn: &Connection, key: &str, snap: &SyncSnapshot) -> Result<(), CoreError> {
    let json = serde_json::to_string(snap).map_err(|e| CoreError::sync(e.to_string()))?;
    db::set_sync_meta(conn, key, &json)
}

fn snapshots_equal_ignoring_timestamp(a: &SyncSnapshot, b: &SyncSnapshot) -> bool {
    a.projects == b.projects
        && a.lanes == b.lanes
        && a.labels == b.labels
        && a.cycles == b.cycles
        && a.modules == b.modules
        && a.tasks == b.tasks
        && a.personal_tasks == b.personal_tasks
        && a.today_categories == b.today_categories
        && a.routines == b.routines
        && a.pins == b.pins
        && a.history == b.history
        && a.tombstones == b.tombstones
}

fn to_conflict_record(c: SyncConflict) -> SyncConflictRecord {
    SyncConflictRecord {
        id: c.id,
        entity_kind: match c.entity_kind {
            ConflictEntityKind::Project => SyncConflictEntityKind::Project,
            ConflictEntityKind::Lane => SyncConflictEntityKind::Lane,
            ConflictEntityKind::Label => SyncConflictEntityKind::Label,
            ConflictEntityKind::Cycle => SyncConflictEntityKind::Cycle,
            ConflictEntityKind::Module => SyncConflictEntityKind::Module,
            ConflictEntityKind::Task => SyncConflictEntityKind::Task,
            ConflictEntityKind::PersonalTask => SyncConflictEntityKind::PersonalTask,
            ConflictEntityKind::TodayCategory => SyncConflictEntityKind::TodayCategory,
            ConflictEntityKind::Routine => SyncConflictEntityKind::Routine,
            ConflictEntityKind::Pin => SyncConflictEntityKind::Pin,
        },
        entity_id: c.entity_id,
        entity_label: c.entity_label,
        field: c.field,
        kind: match c.kind {
            ConflictKind::FieldConflict => SyncConflictKind::FieldConflict,
            ConflictKind::DeleteVsEdit => SyncConflictKind::DeleteVsEdit,
        },
        base_value: c.base_value,
        local_value: c.local_value,
        remote_value: c.remote_value,
    }
}

fn priority_to_str(priority: Priority) -> &'static str {
    match priority {
        Priority::NoPriority => "none",
        Priority::Low => "low",
        Priority::Medium => "medium",
        Priority::High => "high",
        Priority::Urgent => "urgent",
    }
}

fn parse_priority(s: &str) -> Priority {
    match s {
        "low" => Priority::Low,
        "medium" => Priority::Medium,
        "high" => Priority::High,
        "urgent" => Priority::Urgent,
        _ => Priority::NoPriority,
    }
}

fn kind_to_str(kind: TaskKind) -> &'static str {
    match kind {
        TaskKind::Task => "task",
        TaskKind::Bug => "bug",
        TaskKind::Feature => "feature",
        TaskKind::Improvement => "improvement",
    }
}

fn parse_kind(s: &str) -> TaskKind {
    match s {
        "bug" => TaskKind::Bug,
        "feature" => TaskKind::Feature,
        "improvement" => TaskKind::Improvement,
        _ => TaskKind::Task,
    }
}

fn pin_kind_to_str(kind: PinKind) -> &'static str {
    match kind {
        PinKind::Task => "task",
        PinKind::Cycle => "cycle",
        PinKind::Module => "module",
    }
}

fn parse_pin_kind(s: &str) -> PinKind {
    match s {
        "cycle" => PinKind::Cycle,
        "module" => PinKind::Module,
        _ => PinKind::Task,
    }
}
