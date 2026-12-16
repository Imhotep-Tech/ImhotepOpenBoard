use std::collections::{BTreeMap, BTreeSet, HashMap, HashSet};

use crate::SyncError;
use crate::types::{
    ConflictChoice, ConflictEntityKind, ConflictKind, ConflictResolution, MergeResult, SNAPSHOT_FORMAT,
    SNAPSHOT_VERSION, SyncConflict, SyncCycle, SyncLabel, SyncLane, SyncModule, SyncPersonalTask, SyncPin, SyncProject,
    SyncRoutine, SyncSnapshot, SyncTask, SyncTaskChange, SyncTodayCategory, tombstone_key,
};

/// Performs a 3-way field-level merge of `local` and `remote` against an optional `base` snapshot.
///
/// Non-overlapping changes (different entities or different fields on the same entity) merge
/// automatically. True conflicts (same field edited differently on both devices, or one side
/// deleted an entity the other edited) are returned in `MergeResult::conflicts` while keeping a
/// lossless tentative value in `MergeResult::merged` until `apply_resolutions` is called.
pub fn merge_snapshots(base: Option<&SyncSnapshot>, local: &SyncSnapshot, remote: &SyncSnapshot) -> MergeResult {
    let mut conflicts = Vec::new();
    let exported_at = local.exported_at.max(remote.exported_at);
    let mut tombstones = merge_tombstones(&local.tombstones, &remote.tombstones);

    let projects = merge_collection(
        ConflictEntityKind::Project,
        base.map(|s| s.projects.as_slice()),
        &local.projects,
        &remote.projects,
        |p| &p.id,
        |p| p.name.clone(),
        merge_project,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let lanes = merge_collection(
        ConflictEntityKind::Lane,
        base.map(|s| s.lanes.as_slice()),
        &local.lanes,
        &remote.lanes,
        |l| &l.id,
        |l| l.name.clone(),
        merge_lane,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let labels = merge_collection(
        ConflictEntityKind::Label,
        base.map(|s| s.labels.as_slice()),
        &local.labels,
        &remote.labels,
        |l| &l.id,
        |l| l.name.clone(),
        merge_label,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let cycles = merge_collection(
        ConflictEntityKind::Cycle,
        base.map(|s| s.cycles.as_slice()),
        &local.cycles,
        &remote.cycles,
        |c| &c.id,
        |c| c.name.clone(),
        merge_cycle,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let modules = merge_collection(
        ConflictEntityKind::Module,
        base.map(|s| s.modules.as_slice()),
        &local.modules,
        &remote.modules,
        |m| &m.id,
        |m| m.name.clone(),
        merge_module,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let tasks = merge_collection(
        ConflictEntityKind::Task,
        base.map(|s| s.tasks.as_slice()),
        &local.tasks,
        &remote.tasks,
        |t| &t.id,
        |t| t.title.clone(),
        merge_task,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let personal_tasks = merge_collection(
        ConflictEntityKind::PersonalTask,
        base.map(|s| s.personal_tasks.as_slice()),
        &local.personal_tasks,
        &remote.personal_tasks,
        |t| &t.id,
        |t| t.title.clone(),
        merge_personal_task,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let today_categories = merge_collection(
        ConflictEntityKind::TodayCategory,
        base.map(|s| s.today_categories.as_slice()),
        &local.today_categories,
        &remote.today_categories,
        |c| &c.id,
        |c| c.name.clone(),
        merge_today_category,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let routines = merge_collection(
        ConflictEntityKind::Routine,
        base.map(|s| s.routines.as_slice()),
        &local.routines,
        &remote.routines,
        |r| &r.id,
        |r| r.title.clone(),
        merge_routine,
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let pins = merge_collection(
        ConflictEntityKind::Pin,
        base.map(|s| s.pins.as_slice()),
        &local.pins,
        &remote.pins,
        |p| &p.id,
        |p| format!("Pin ({})", p.kind),
        |b, l, r, _conflicts| merge_pin(b, l, r),
        &mut tombstones,
        exported_at,
        &mut conflicts,
    );

    let history = merge_history(&local.history, &remote.history);

    let mut merged = SyncSnapshot {
        format: SNAPSHOT_FORMAT.to_string(),
        version: SNAPSHOT_VERSION,
        exported_at,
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

    enforce_integrity(&mut merged);
    merged.normalize();

    MergeResult { merged, conflicts }
}

/// Applies user-supplied conflict resolutions to a tentative `merged` snapshot.
pub fn apply_resolutions(
    merged: &SyncSnapshot,
    local: &SyncSnapshot,
    remote: &SyncSnapshot,
    conflicts: &[SyncConflict],
    resolutions: &[ConflictResolution],
) -> Result<SyncSnapshot, SyncError> {
    let resolution_map: HashMap<&str, &ConflictChoice> =
        resolutions.iter().map(|r| (r.conflict_id.as_str(), &r.choice)).collect();

    for conflict in conflicts {
        if !resolution_map.contains_key(conflict.id.as_str()) {
            return Err(SyncError::InvalidResolution(format!("missing resolution for conflict '{}'", conflict.id)));
        }
    }

    let mut out = merged.clone();
    let now = out.exported_at;

    for conflict in conflicts {
        let choice = resolution_map[conflict.id.as_str()];
        match conflict.kind {
            ConflictKind::DeleteVsEdit => {
                apply_delete_vs_edit(&mut out, local, remote, conflict, choice, now)?;
            }
            ConflictKind::FieldConflict => {
                apply_field_conflict(&mut out, local, remote, conflict, choice)?;
            }
        }
    }

    enforce_integrity(&mut out);
    out.normalize();
    Ok(out)
}

#[allow(clippy::too_many_arguments)]
fn merge_collection<T, FId, FLabel, FMerge>(
    kind: ConflictEntityKind,
    base: Option<&[T]>,
    local: &[T],
    remote: &[T],
    id_of: FId,
    label_of: FLabel,
    merge_entity: FMerge,
    tombstones: &mut BTreeMap<String, i64>,
    now: i64,
    conflicts: &mut Vec<SyncConflict>,
) -> Vec<T>
where
    T: Clone + PartialEq,
    FId: Fn(&T) -> &str,
    FLabel: Fn(&T) -> String,
    FMerge: Fn(Option<&T>, &T, &T, &mut Vec<SyncConflict>) -> T,
{
    let base_map: HashMap<&str, &T> =
        base.map(|slice| slice.iter().map(|e| (id_of(e), e)).collect()).unwrap_or_default();
    let local_map: HashMap<&str, &T> = local.iter().map(|e| (id_of(e), e)).collect();
    let remote_map: HashMap<&str, &T> = remote.iter().map(|e| (id_of(e), e)).collect();

    let mut all_ids: BTreeSet<&str> = BTreeSet::new();
    all_ids.extend(base_map.keys().copied());
    all_ids.extend(local_map.keys().copied());
    all_ids.extend(remote_map.keys().copied());

    let mut result = Vec::new();
    for id in all_ids {
        let b = base_map.get(id).copied();
        let l = local_map.get(id).copied();
        let r = remote_map.get(id).copied();
        let t_key = tombstone_key(kind, id);

        match (b, l, r) {
            (None, Some(l), None) => {
                tombstones.remove(&t_key);
                result.push(l.clone());
            }
            (None, None, Some(r)) => {
                tombstones.remove(&t_key);
                result.push(r.clone());
            }
            (None, Some(l), Some(r)) => {
                tombstones.remove(&t_key);
                if l == r {
                    result.push(l.clone());
                } else {
                    result.push(merge_entity(None, l, r, conflicts));
                }
            }
            (Some(_), None, None) => {
                tombstones.entry(t_key).or_insert(now);
            }
            (Some(b), None, Some(r)) => {
                if r == b {
                    // Deleted locally, unchanged remotely -> deletion wins.
                    tombstones.entry(t_key).or_insert(now);
                } else {
                    // Deleted locally, edited remotely -> conflict.
                    conflicts.push(SyncConflict {
                        id: format!("{}:{id}:entity", kind.as_str()),
                        entity_kind: kind,
                        entity_id: id.to_string(),
                        entity_label: label_of(r),
                        field: "entity".to_string(),
                        kind: ConflictKind::DeleteVsEdit,
                        base_value: Some(label_of(b)),
                        local_value: None,
                        remote_value: Some(label_of(r)),
                    });
                    result.push(r.clone());
                }
            }
            (Some(b), Some(l), None) => {
                if l == b {
                    // Deleted remotely, unchanged locally -> deletion wins.
                    tombstones.entry(t_key).or_insert(now);
                } else {
                    // Deleted remotely, edited locally -> conflict.
                    conflicts.push(SyncConflict {
                        id: format!("{}:{id}:entity", kind.as_str()),
                        entity_kind: kind,
                        entity_id: id.to_string(),
                        entity_label: label_of(l),
                        field: "entity".to_string(),
                        kind: ConflictKind::DeleteVsEdit,
                        base_value: Some(label_of(b)),
                        local_value: Some(label_of(l)),
                        remote_value: None,
                    });
                    result.push(l.clone());
                }
            }
            (Some(b), Some(l), Some(r)) => {
                tombstones.remove(&t_key);
                if l == r {
                    result.push(l.clone());
                } else if l == b {
                    result.push(r.clone());
                } else if r == b {
                    result.push(l.clone());
                } else {
                    result.push(merge_entity(Some(b), l, r, conflicts));
                }
            }
            (None, None, None) => {}
        }
    }
    result
}

#[allow(clippy::too_many_arguments)]
fn merge_field<V: Clone + PartialEq>(
    kind: ConflictEntityKind,
    entity_id: &str,
    entity_label: &str,
    field: &str,
    base: Option<&V>,
    local: &V,
    remote: &V,
    format_val: impl Fn(&V) -> Option<String>,
    conflicts: &mut Vec<SyncConflict>,
) -> V {
    if local == remote {
        return local.clone();
    }
    if let Some(b) = base {
        if local == b {
            return remote.clone();
        }
        if remote == b {
            return local.clone();
        }
    }
    conflicts.push(SyncConflict {
        id: format!("{}:{entity_id}:{field}", kind.as_str()),
        entity_kind: kind,
        entity_id: entity_id.to_string(),
        entity_label: entity_label.to_string(),
        field: field.to_string(),
        kind: ConflictKind::FieldConflict,
        base_value: base.and_then(&format_val),
        local_value: format_val(local),
        remote_value: format_val(remote),
    });
    local.clone()
}

fn merge_order(base: Option<i64>, local: i64, remote: i64) -> i64 {
    if local == remote {
        return local;
    }
    if let Some(b) = base {
        if local == b {
            return remote;
        }
        if remote == b {
            return local;
        }
    }
    local
}

#[allow(clippy::ptr_arg)]
fn fmt_str(v: &String) -> Option<String> {
    Some(v.clone())
}

fn fmt_opt_str(v: &Option<String>) -> Option<String> {
    v.clone()
}

fn fmt_bool(v: &bool) -> Option<String> {
    Some(v.to_string())
}

fn fmt_i64(v: &i64) -> Option<String> {
    Some(v.to_string())
}

fn fmt_opt_i64(v: &Option<i64>) -> Option<String> {
    v.map(|n| n.to_string())
}

#[allow(clippy::ptr_arg)]
fn fmt_vec_str(v: &Vec<String>) -> Option<String> {
    Some(v.join(", "))
}

fn merge_project(
    base: Option<&SyncProject>,
    local: &SyncProject,
    remote: &SyncProject,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncProject {
    let id = &local.id;
    let label = &local.name;
    let k = ConflictEntityKind::Project;
    SyncProject {
        id: local.id.clone(),
        name: merge_field(k, id, label, "name", base.map(|b| &b.name), &local.name, &remote.name, fmt_str, conflicts),
        notes: merge_field(
            k,
            id,
            label,
            "notes",
            base.map(|b| &b.notes),
            &local.notes,
            &remote.notes,
            fmt_str,
            conflicts,
        ),
        archived: merge_field(
            k,
            id,
            label,
            "archived",
            base.map(|b| &b.archived),
            &local.archived,
            &remote.archived,
            fmt_bool,
            conflicts,
        ),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
        created_at: local.created_at.min(remote.created_at),
        key: merge_field(k, id, label, "key", base.map(|b| &b.key), &local.key, &remote.key, fmt_str, conflicts),
        icon: merge_field(k, id, label, "icon", base.map(|b| &b.icon), &local.icon, &remote.icon, fmt_str, conflicts),
        color: merge_field(
            k,
            id,
            label,
            "color",
            base.map(|b| &b.color),
            &local.color,
            &remote.color,
            fmt_str,
            conflicts,
        ),
        theme_colors: merge_field(
            k,
            id,
            label,
            "theme_colors",
            base.map(|b| &b.theme_colors),
            &local.theme_colors,
            &remote.theme_colors,
            fmt_vec_str,
            conflicts,
        ),
        theme_mode: merge_field(
            k,
            id,
            label,
            "theme_mode",
            base.map(|b| &b.theme_mode),
            &local.theme_mode,
            &remote.theme_mode,
            fmt_str,
            conflicts,
        ),
        theme_intensity: merge_field(
            k,
            id,
            label,
            "theme_intensity",
            base.map(|b| &b.theme_intensity),
            &local.theme_intensity,
            &remote.theme_intensity,
            fmt_i64,
            conflicts,
        ),
        theme_grain: merge_field(
            k,
            id,
            label,
            "theme_grain",
            base.map(|b| &b.theme_grain),
            &local.theme_grain,
            &remote.theme_grain,
            fmt_i64,
            conflicts,
        ),
    }
}

fn merge_lane(
    base: Option<&SyncLane>,
    local: &SyncLane,
    remote: &SyncLane,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncLane {
    let id = &local.id;
    let label = &local.name;
    let k = ConflictEntityKind::Lane;
    SyncLane {
        id: local.id.clone(),
        project_id: local.project_id.clone(),
        name: merge_field(k, id, label, "name", base.map(|b| &b.name), &local.name, &remote.name, fmt_str, conflicts),
        status: merge_field(
            k,
            id,
            label,
            "status",
            base.map(|b| &b.status),
            &local.status,
            &remote.status,
            fmt_str,
            conflicts,
        ),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
    }
}

fn merge_label(
    base: Option<&SyncLabel>,
    local: &SyncLabel,
    remote: &SyncLabel,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncLabel {
    let id = &local.id;
    let label = &local.name;
    let k = ConflictEntityKind::Label;
    SyncLabel {
        id: local.id.clone(),
        project_id: local.project_id.clone(),
        name: merge_field(k, id, label, "name", base.map(|b| &b.name), &local.name, &remote.name, fmt_str, conflicts),
        color: merge_field(
            k,
            id,
            label,
            "color",
            base.map(|b| &b.color),
            &local.color,
            &remote.color,
            fmt_str,
            conflicts,
        ),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
    }
}

fn merge_cycle(
    base: Option<&SyncCycle>,
    local: &SyncCycle,
    remote: &SyncCycle,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncCycle {
    let id = &local.id;
    let label = &local.name;
    let k = ConflictEntityKind::Cycle;
    SyncCycle {
        id: local.id.clone(),
        project_id: local.project_id.clone(),
        name: merge_field(k, id, label, "name", base.map(|b| &b.name), &local.name, &remote.name, fmt_str, conflicts),
        start_date: merge_field(
            k,
            id,
            label,
            "start_date",
            base.map(|b| &b.start_date),
            &local.start_date,
            &remote.start_date,
            fmt_str,
            conflicts,
        ),
        end_date: merge_field(
            k,
            id,
            label,
            "end_date",
            base.map(|b| &b.end_date),
            &local.end_date,
            &remote.end_date,
            fmt_str,
            conflicts,
        ),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
    }
}

fn merge_module(
    base: Option<&SyncModule>,
    local: &SyncModule,
    remote: &SyncModule,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncModule {
    let id = &local.id;
    let label = &local.name;
    let k = ConflictEntityKind::Module;
    SyncModule {
        id: local.id.clone(),
        project_id: local.project_id.clone(),
        name: merge_field(k, id, label, "name", base.map(|b| &b.name), &local.name, &remote.name, fmt_str, conflicts),
        description: merge_field(
            k,
            id,
            label,
            "description",
            base.map(|b| &b.description),
            &local.description,
            &remote.description,
            fmt_str,
            conflicts,
        ),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
    }
}

fn merge_task(
    base: Option<&SyncTask>,
    local: &SyncTask,
    remote: &SyncTask,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncTask {
    let id = &local.id;
    let label = &local.title;
    let k = ConflictEntityKind::Task;

    let lane_id = merge_field(
        k,
        id,
        label,
        "lane_id",
        base.map(|b| &b.lane_id),
        &local.lane_id,
        &remote.lane_id,
        fmt_str,
        conflicts,
    );
    // Status follows lane_id; pick the status of whichever side supplied the merged lane_id.
    let status = if lane_id == local.lane_id { local.status.clone() } else { remote.status.clone() };
    let completed_at = if status == "done" { local.completed_at.or(remote.completed_at) } else { None };

    let mut local_labels = local.label_ids.clone();
    local_labels.sort();
    let mut remote_labels = remote.label_ids.clone();
    remote_labels.sort();
    let base_labels = base.map(|b| {
        let mut v = b.label_ids.clone();
        v.sort();
        v
    });
    let label_ids = merge_field(
        k,
        id,
        label,
        "label_ids",
        base_labels.as_ref(),
        &local_labels,
        &remote_labels,
        fmt_vec_str,
        conflicts,
    );

    SyncTask {
        id: local.id.clone(),
        project_id: local.project_id.clone(),
        lane_id,
        number: local.number.max(remote.number),
        title: merge_field(
            k,
            id,
            label,
            "title",
            base.map(|b| &b.title),
            &local.title,
            &remote.title,
            fmt_str,
            conflicts,
        ),
        notes: merge_field(
            k,
            id,
            label,
            "notes",
            base.map(|b| &b.notes),
            &local.notes,
            &remote.notes,
            fmt_str,
            conflicts,
        ),
        status,
        priority: merge_field(
            k,
            id,
            label,
            "priority",
            base.map(|b| &b.priority),
            &local.priority,
            &remote.priority,
            fmt_str,
            conflicts,
        ),
        due_date: merge_field(
            k,
            id,
            label,
            "due_date",
            base.map(|b| &b.due_date),
            &local.due_date,
            &remote.due_date,
            fmt_opt_str,
            conflicts,
        ),
        today_date: merge_field(
            k,
            id,
            label,
            "today_date",
            base.map(|b| &b.today_date),
            &local.today_date,
            &remote.today_date,
            fmt_opt_str,
            conflicts,
        ),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
        created_at: local.created_at.min(remote.created_at),
        completed_at,
        label_ids,
        kind: merge_field(k, id, label, "kind", base.map(|b| &b.kind), &local.kind, &remote.kind, fmt_str, conflicts),
        cycle_id: merge_field(
            k,
            id,
            label,
            "cycle_id",
            base.map(|b| &b.cycle_id),
            &local.cycle_id,
            &remote.cycle_id,
            fmt_opt_str,
            conflicts,
        ),
        module_id: merge_field(
            k,
            id,
            label,
            "module_id",
            base.map(|b| &b.module_id),
            &local.module_id,
            &remote.module_id,
            fmt_opt_str,
            conflicts,
        ),
        archived_at: merge_field(
            k,
            id,
            label,
            "archived_at",
            base.map(|b| &b.archived_at),
            &local.archived_at,
            &remote.archived_at,
            fmt_opt_i64,
            conflicts,
        ),
    }
}

fn merge_personal_task(
    base: Option<&SyncPersonalTask>,
    local: &SyncPersonalTask,
    remote: &SyncPersonalTask,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncPersonalTask {
    let id = &local.id;
    let label = &local.title;
    let k = ConflictEntityKind::PersonalTask;
    SyncPersonalTask {
        id: local.id.clone(),
        title: merge_field(
            k,
            id,
            label,
            "title",
            base.map(|b| &b.title),
            &local.title,
            &remote.title,
            fmt_str,
            conflicts,
        ),
        notes: merge_field(
            k,
            id,
            label,
            "notes",
            base.map(|b| &b.notes),
            &local.notes,
            &remote.notes,
            fmt_str,
            conflicts,
        ),
        scheduled_date: merge_field(
            k,
            id,
            label,
            "scheduled_date",
            base.map(|b| &b.scheduled_date),
            &local.scheduled_date,
            &remote.scheduled_date,
            fmt_str,
            conflicts,
        ),
        priority: merge_field(
            k,
            id,
            label,
            "priority",
            base.map(|b| &b.priority),
            &local.priority,
            &remote.priority,
            fmt_str,
            conflicts,
        ),
        category_id: merge_field(
            k,
            id,
            label,
            "category_id",
            base.map(|b| &b.category_id),
            &local.category_id,
            &remote.category_id,
            fmt_opt_str,
            conflicts,
        ),
        routine_id: merge_field(
            k,
            id,
            label,
            "routine_id",
            base.map(|b| &b.routine_id),
            &local.routine_id,
            &remote.routine_id,
            fmt_opt_str,
            conflicts,
        ),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
        created_at: local.created_at.min(remote.created_at),
        completed_at: merge_field(
            k,
            id,
            label,
            "completed_at",
            base.map(|b| &b.completed_at),
            &local.completed_at,
            &remote.completed_at,
            fmt_opt_i64,
            conflicts,
        ),
    }
}

fn merge_today_category(
    base: Option<&SyncTodayCategory>,
    local: &SyncTodayCategory,
    remote: &SyncTodayCategory,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncTodayCategory {
    let id = &local.id;
    let label = &local.name;
    let k = ConflictEntityKind::TodayCategory;
    SyncTodayCategory {
        id: local.id.clone(),
        name: merge_field(k, id, label, "name", base.map(|b| &b.name), &local.name, &remote.name, fmt_str, conflicts),
        color: merge_field(
            k,
            id,
            label,
            "color",
            base.map(|b| &b.color),
            &local.color,
            &remote.color,
            fmt_str,
            conflicts,
        ),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
        created_at: local.created_at.min(remote.created_at),
    }
}

#[allow(clippy::ptr_arg)]
fn fmt_i32_vec(v: &Vec<i32>) -> Option<String> {
    Some(v.iter().map(i32::to_string).collect::<Vec<_>>().join(", "))
}

fn merge_routine(
    base: Option<&SyncRoutine>,
    local: &SyncRoutine,
    remote: &SyncRoutine,
    conflicts: &mut Vec<SyncConflict>,
) -> SyncRoutine {
    let id = &local.id;
    let label = &local.title;
    let k = ConflictEntityKind::Routine;
    // `last_generated_date` is monotonic (YYYY-MM-DD): take the latest date so two devices
    // generating on different days (or the same day) never trigger a conflict or duplicate.
    let last_generated_date = match (&local.last_generated_date, &remote.last_generated_date) {
        (Some(l), Some(r)) => Some(if l >= r { l.clone() } else { r.clone() }),
        (Some(l), None) => Some(l.clone()),
        (None, Some(r)) => Some(r.clone()),
        (None, None) => None,
    };
    SyncRoutine {
        id: local.id.clone(),
        title: merge_field(
            k,
            id,
            label,
            "title",
            base.map(|b| &b.title),
            &local.title,
            &remote.title,
            fmt_str,
            conflicts,
        ),
        notes: merge_field(
            k,
            id,
            label,
            "notes",
            base.map(|b| &b.notes),
            &local.notes,
            &remote.notes,
            fmt_str,
            conflicts,
        ),
        priority: merge_field(
            k,
            id,
            label,
            "priority",
            base.map(|b| &b.priority),
            &local.priority,
            &remote.priority,
            fmt_str,
            conflicts,
        ),
        category_id: merge_field(
            k,
            id,
            label,
            "category_id",
            base.map(|b| &b.category_id),
            &local.category_id,
            &remote.category_id,
            fmt_opt_str,
            conflicts,
        ),
        frequency: merge_field(
            k,
            id,
            label,
            "frequency",
            base.map(|b| &b.frequency),
            &local.frequency,
            &remote.frequency,
            fmt_str,
            conflicts,
        ),
        days_of_week: merge_field(
            k,
            id,
            label,
            "days_of_week",
            base.map(|b| &b.days_of_week),
            &local.days_of_week,
            &remote.days_of_week,
            fmt_i32_vec,
            conflicts,
        ),
        day_of_month: merge_field(
            k,
            id,
            label,
            "day_of_month",
            base.map(|b| &b.day_of_month),
            &local.day_of_month,
            &remote.day_of_month,
            |v| v.map(|n| n.to_string()),
            conflicts,
        ),
        yearly_dates: merge_field(
            k,
            id,
            label,
            "yearly_dates",
            base.map(|b| &b.yearly_dates),
            &local.yearly_dates,
            &remote.yearly_dates,
            fmt_vec_str,
            conflicts,
        ),
        enabled: merge_field(
            k,
            id,
            label,
            "enabled",
            base.map(|b| &b.enabled),
            &local.enabled,
            &remote.enabled,
            fmt_bool,
            conflicts,
        ),
        last_generated_date,
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
        created_at: local.created_at.min(remote.created_at),
    }
}

fn merge_pin(base: Option<&SyncPin>, local: &SyncPin, remote: &SyncPin) -> SyncPin {
    SyncPin {
        id: local.id.clone(),
        project_id: local.project_id.clone(),
        kind: local.kind.clone(),
        item_id: local.item_id.clone(),
        sort_order: merge_order(base.map(|b| b.sort_order), local.sort_order, remote.sort_order),
    }
}

fn merge_history(local: &[SyncTaskChange], remote: &[SyncTaskChange]) -> Vec<SyncTaskChange> {
    let mut combined = Vec::with_capacity(local.len() + remote.len());
    combined.extend_from_slice(local);
    combined.extend_from_slice(remote);
    combined.sort_by(|a, b| {
        a.at.cmp(&b.at)
            .then_with(|| a.task_id.cmp(&b.task_id))
            .then_with(|| a.field.cmp(&b.field))
            .then_with(|| a.old_value.cmp(&b.old_value))
            .then_with(|| a.new_value.cmp(&b.new_value))
    });
    combined.dedup();
    combined
}

fn merge_tombstones(local: &BTreeMap<String, i64>, remote: &BTreeMap<String, i64>) -> BTreeMap<String, i64> {
    let mut merged = local.clone();
    for (key, &ts) in remote {
        merged.entry(key.clone()).and_modify(|existing| *existing = (*existing).max(ts)).or_insert(ts);
    }
    merged
}

/// Ensures no orphaned child records or dangling foreign keys survive after deletions/merges.
fn enforce_integrity(snapshot: &mut SyncSnapshot) {
    let project_ids: HashSet<String> = snapshot.projects.iter().map(|p| p.id.clone()).collect();
    snapshot.lanes.retain(|l| project_ids.contains(&l.project_id));
    snapshot.labels.retain(|l| project_ids.contains(&l.project_id));
    snapshot.cycles.retain(|c| project_ids.contains(&c.project_id));
    snapshot.modules.retain(|m| project_ids.contains(&m.project_id));
    snapshot.tasks.retain(|t| project_ids.contains(&t.project_id));

    let lane_status: HashMap<String, String> =
        snapshot.lanes.iter().map(|l| (l.id.clone(), l.status.clone())).collect();
    let label_ids: HashSet<String> = snapshot.labels.iter().map(|l| l.id.clone()).collect();
    let cycle_ids: HashSet<String> = snapshot.cycles.iter().map(|c| c.id.clone()).collect();
    let module_ids: HashSet<String> = snapshot.modules.iter().map(|m| m.id.clone()).collect();

    for task in &mut snapshot.tasks {
        // Keep task status in sync with its lane, or fall back to the first lane in its project if the lane was deleted.
        if let Some(status) = lane_status.get(&task.lane_id) {
            task.status = status.clone();
        } else if let Some(fallback) = snapshot.lanes.iter().find(|l| l.project_id == task.project_id) {
            task.lane_id = fallback.id.clone();
            task.status = fallback.status.clone();
        }
        task.label_ids.retain(|id| label_ids.contains(id));
        if task.cycle_id.as_ref().is_some_and(|id| !cycle_ids.contains(id)) {
            task.cycle_id = None;
        }
        if task.module_id.as_ref().is_some_and(|id| !module_ids.contains(id)) {
            task.module_id = None;
        }
    }

    let task_ids: HashSet<String> = snapshot.tasks.iter().map(|t| t.id.clone()).collect();
    snapshot.pins.retain(|pin| {
        project_ids.contains(&pin.project_id)
            && match pin.kind.as_str() {
                "task" => task_ids.contains(&pin.item_id),
                "cycle" => cycle_ids.contains(&pin.item_id),
                "module" => module_ids.contains(&pin.item_id),
                _ => false,
            }
    });

    let category_ids: HashSet<String> = snapshot.today_categories.iter().map(|c| c.id.clone()).collect();
    let routine_ids: HashSet<String> = snapshot.routines.iter().map(|r| r.id.clone()).collect();
    for routine in &mut snapshot.routines {
        if routine.category_id.as_ref().is_some_and(|id| !category_ids.contains(id)) {
            routine.category_id = None;
        }
    }
    for task in &mut snapshot.personal_tasks {
        if task.category_id.as_ref().is_some_and(|id| !category_ids.contains(id)) {
            task.category_id = None;
        }
        if task.routine_id.as_ref().is_some_and(|id| !routine_ids.contains(id)) {
            task.routine_id = None;
        }
    }
    snapshot.history.retain(|h| task_ids.contains(&h.task_id));
}

fn apply_delete_vs_edit(
    out: &mut SyncSnapshot,
    local: &SyncSnapshot,
    remote: &SyncSnapshot,
    conflict: &SyncConflict,
    choice: &ConflictChoice,
    now: i64,
) -> Result<(), SyncError> {
    let keep_from = match choice {
        ConflictChoice::UseLocal => Some(local),
        ConflictChoice::UseRemote => Some(remote),
        ConflictChoice::UseCustom(_) => {
            return Err(SyncError::InvalidResolution("Delete-vs-edit conflicts must choose Local or Remote.".into()));
        }
    };
    let source = keep_from.unwrap();
    let id = &conflict.entity_id;
    let t_key = tombstone_key(conflict.entity_kind, id);

    match conflict.entity_kind {
        ConflictEntityKind::Project => {
            out.projects.retain(|e| &e.id != id);
            if let Some(item) = source.projects.iter().find(|e| &e.id == id) {
                out.projects.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::Lane => {
            out.lanes.retain(|e| &e.id != id);
            if let Some(item) = source.lanes.iter().find(|e| &e.id == id) {
                out.lanes.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::Label => {
            out.labels.retain(|e| &e.id != id);
            if let Some(item) = source.labels.iter().find(|e| &e.id == id) {
                out.labels.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::Cycle => {
            out.cycles.retain(|e| &e.id != id);
            if let Some(item) = source.cycles.iter().find(|e| &e.id == id) {
                out.cycles.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::Module => {
            out.modules.retain(|e| &e.id != id);
            if let Some(item) = source.modules.iter().find(|e| &e.id == id) {
                out.modules.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::Task => {
            out.tasks.retain(|e| &e.id != id);
            if let Some(item) = source.tasks.iter().find(|e| &e.id == id) {
                out.tasks.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::PersonalTask => {
            out.personal_tasks.retain(|e| &e.id != id);
            if let Some(item) = source.personal_tasks.iter().find(|e| &e.id == id) {
                out.personal_tasks.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::TodayCategory => {
            out.today_categories.retain(|e| &e.id != id);
            if let Some(item) = source.today_categories.iter().find(|e| &e.id == id) {
                out.today_categories.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::Routine => {
            out.routines.retain(|e| &e.id != id);
            if let Some(item) = source.routines.iter().find(|e| &e.id == id) {
                out.routines.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
        ConflictEntityKind::Pin => {
            out.pins.retain(|e| &e.id != id);
            if let Some(item) = source.pins.iter().find(|e| &e.id == id) {
                out.pins.push(item.clone());
                out.tombstones.remove(&t_key);
            } else {
                out.tombstones.insert(t_key, now);
            }
        }
    }
    Ok(())
}

fn apply_field_conflict(
    out: &mut SyncSnapshot,
    local: &SyncSnapshot,
    remote: &SyncSnapshot,
    conflict: &SyncConflict,
    choice: &ConflictChoice,
) -> Result<(), SyncError> {
    let id = &conflict.entity_id;
    let field = conflict.field.as_str();

    match conflict.entity_kind {
        ConflictEntityKind::Project => {
            let Some(target) = out.projects.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            let src = match choice {
                ConflictChoice::UseLocal => local.projects.iter().find(|e| &e.id == id),
                ConflictChoice::UseRemote => remote.projects.iter().find(|e| &e.id == id),
                ConflictChoice::UseCustom(custom) => {
                    match field {
                        "name" => target.name = custom.clone(),
                        "notes" => target.notes = custom.clone(),
                        "key" => target.key = custom.clone(),
                        "icon" => target.icon = custom.clone(),
                        "color" => target.color = custom.clone(),
                        "theme_mode" => target.theme_mode = custom.clone(),
                        _ => {
                            return Err(SyncError::InvalidResolution(format!(
                                "custom value not supported for project.{field}"
                            )));
                        }
                    }
                    return Ok(());
                }
            };
            if let Some(s) = src {
                match field {
                    "name" => target.name = s.name.clone(),
                    "notes" => target.notes = s.notes.clone(),
                    "archived" => target.archived = s.archived,
                    "key" => target.key = s.key.clone(),
                    "icon" => target.icon = s.icon.clone(),
                    "color" => target.color = s.color.clone(),
                    "theme_colors" => target.theme_colors = s.theme_colors.clone(),
                    "theme_mode" => target.theme_mode = s.theme_mode.clone(),
                    "theme_intensity" => target.theme_intensity = s.theme_intensity,
                    "theme_grain" => target.theme_grain = s.theme_grain,
                    _ => {}
                }
            }
        }
        ConflictEntityKind::Lane => {
            let Some(target) = out.lanes.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            match choice {
                ConflictChoice::UseLocal | ConflictChoice::UseRemote => {
                    let src = if matches!(choice, ConflictChoice::UseLocal) {
                        local.lanes.iter().find(|e| &e.id == id)
                    } else {
                        remote.lanes.iter().find(|e| &e.id == id)
                    };
                    if let Some(s) = src {
                        match field {
                            "name" => target.name = s.name.clone(),
                            "status" => target.status = s.status.clone(),
                            _ => {}
                        }
                    }
                }
                ConflictChoice::UseCustom(custom) => match field {
                    "name" => target.name = custom.clone(),
                    "status" => target.status = custom.clone(),
                    _ => {
                        return Err(SyncError::InvalidResolution(format!(
                            "custom value not supported for lane.{field}"
                        )));
                    }
                },
            }
        }
        ConflictEntityKind::Label => {
            let Some(target) = out.labels.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            match choice {
                ConflictChoice::UseLocal | ConflictChoice::UseRemote => {
                    let src = if matches!(choice, ConflictChoice::UseLocal) {
                        local.labels.iter().find(|e| &e.id == id)
                    } else {
                        remote.labels.iter().find(|e| &e.id == id)
                    };
                    if let Some(s) = src {
                        match field {
                            "name" => target.name = s.name.clone(),
                            "color" => target.color = s.color.clone(),
                            _ => {}
                        }
                    }
                }
                ConflictChoice::UseCustom(custom) => match field {
                    "name" => target.name = custom.clone(),
                    "color" => target.color = custom.clone(),
                    _ => {
                        return Err(SyncError::InvalidResolution(format!(
                            "custom value not supported for label.{field}"
                        )));
                    }
                },
            }
        }
        ConflictEntityKind::Cycle => {
            let Some(target) = out.cycles.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            match choice {
                ConflictChoice::UseLocal | ConflictChoice::UseRemote => {
                    let src = if matches!(choice, ConflictChoice::UseLocal) {
                        local.cycles.iter().find(|e| &e.id == id)
                    } else {
                        remote.cycles.iter().find(|e| &e.id == id)
                    };
                    if let Some(s) = src {
                        match field {
                            "name" => target.name = s.name.clone(),
                            "start_date" => target.start_date = s.start_date.clone(),
                            "end_date" => target.end_date = s.end_date.clone(),
                            _ => {}
                        }
                    }
                }
                ConflictChoice::UseCustom(custom) => match field {
                    "name" => target.name = custom.clone(),
                    "start_date" => target.start_date = custom.clone(),
                    "end_date" => target.end_date = custom.clone(),
                    _ => {
                        return Err(SyncError::InvalidResolution(format!(
                            "custom value not supported for cycle.{field}"
                        )));
                    }
                },
            }
        }
        ConflictEntityKind::Module => {
            let Some(target) = out.modules.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            match choice {
                ConflictChoice::UseLocal | ConflictChoice::UseRemote => {
                    let src = if matches!(choice, ConflictChoice::UseLocal) {
                        local.modules.iter().find(|e| &e.id == id)
                    } else {
                        remote.modules.iter().find(|e| &e.id == id)
                    };
                    if let Some(s) = src {
                        match field {
                            "name" => target.name = s.name.clone(),
                            "description" => target.description = s.description.clone(),
                            _ => {}
                        }
                    }
                }
                ConflictChoice::UseCustom(custom) => match field {
                    "name" => target.name = custom.clone(),
                    "description" => target.description = custom.clone(),
                    _ => {
                        return Err(SyncError::InvalidResolution(format!(
                            "custom value not supported for module.{field}"
                        )));
                    }
                },
            }
        }
        ConflictEntityKind::Task => {
            let Some(target) = out.tasks.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            match choice {
                ConflictChoice::UseLocal | ConflictChoice::UseRemote => {
                    let src = if matches!(choice, ConflictChoice::UseLocal) {
                        local.tasks.iter().find(|e| &e.id == id)
                    } else {
                        remote.tasks.iter().find(|e| &e.id == id)
                    };
                    if let Some(s) = src {
                        match field {
                            "title" => target.title = s.title.clone(),
                            "notes" => target.notes = s.notes.clone(),
                            "lane_id" => {
                                target.lane_id = s.lane_id.clone();
                                target.status = s.status.clone();
                                target.completed_at = s.completed_at;
                            }
                            "priority" => target.priority = s.priority.clone(),
                            "due_date" => target.due_date = s.due_date.clone(),
                            "today_date" => target.today_date = s.today_date.clone(),
                            "label_ids" => target.label_ids = s.label_ids.clone(),
                            "kind" => target.kind = s.kind.clone(),
                            "cycle_id" => target.cycle_id = s.cycle_id.clone(),
                            "module_id" => target.module_id = s.module_id.clone(),
                            "archived_at" => target.archived_at = s.archived_at,
                            _ => {}
                        }
                    }
                }
                ConflictChoice::UseCustom(custom) => match field {
                    "title" => target.title = custom.clone(),
                    "notes" => target.notes = custom.clone(),
                    "priority" => target.priority = custom.clone(),
                    "due_date" => target.due_date = if custom.trim().is_empty() { None } else { Some(custom.clone()) },
                    "today_date" => {
                        target.today_date = if custom.trim().is_empty() { None } else { Some(custom.clone()) }
                    }
                    "kind" => target.kind = custom.clone(),
                    _ => {
                        return Err(SyncError::InvalidResolution(format!(
                            "custom value not supported for task.{field}"
                        )));
                    }
                },
            }
        }
        ConflictEntityKind::PersonalTask => {
            let Some(target) = out.personal_tasks.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            match choice {
                ConflictChoice::UseLocal | ConflictChoice::UseRemote => {
                    let src = if matches!(choice, ConflictChoice::UseLocal) {
                        local.personal_tasks.iter().find(|e| &e.id == id)
                    } else {
                        remote.personal_tasks.iter().find(|e| &e.id == id)
                    };
                    if let Some(s) = src {
                        match field {
                            "title" => target.title = s.title.clone(),
                            "notes" => target.notes = s.notes.clone(),
                            "scheduled_date" => target.scheduled_date = s.scheduled_date.clone(),
                            "priority" => target.priority = s.priority.clone(),
                            "category_id" => target.category_id = s.category_id.clone(),
                            "routine_id" => target.routine_id = s.routine_id.clone(),
                            "completed_at" => target.completed_at = s.completed_at,
                            _ => {}
                        }
                    }
                }
                ConflictChoice::UseCustom(custom) => match field {
                    "title" => target.title = custom.clone(),
                    "notes" => target.notes = custom.clone(),
                    "scheduled_date" => target.scheduled_date = custom.clone(),
                    "priority" => target.priority = custom.clone(),
                    _ => {
                        return Err(SyncError::InvalidResolution(format!(
                            "custom value not supported for personal_task.{field}"
                        )));
                    }
                },
            }
        }
        ConflictEntityKind::TodayCategory => {
            let Some(target) = out.today_categories.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            match choice {
                ConflictChoice::UseLocal | ConflictChoice::UseRemote => {
                    let src = if matches!(choice, ConflictChoice::UseLocal) {
                        local.today_categories.iter().find(|e| &e.id == id)
                    } else {
                        remote.today_categories.iter().find(|e| &e.id == id)
                    };
                    if let Some(s) = src {
                        match field {
                            "name" => target.name = s.name.clone(),
                            "color" => target.color = s.color.clone(),
                            _ => {}
                        }
                    }
                }
                ConflictChoice::UseCustom(custom) => match field {
                    "name" => target.name = custom.clone(),
                    "color" => target.color = custom.clone(),
                    _ => {
                        return Err(SyncError::InvalidResolution(format!(
                            "custom value not supported for today_category.{field}"
                        )));
                    }
                },
            }
        }
        ConflictEntityKind::Routine => {
            let Some(target) = out.routines.iter_mut().find(|e| &e.id == id) else { return Ok(()) };
            match choice {
                ConflictChoice::UseLocal | ConflictChoice::UseRemote => {
                    let src = if matches!(choice, ConflictChoice::UseLocal) {
                        local.routines.iter().find(|e| &e.id == id)
                    } else {
                        remote.routines.iter().find(|e| &e.id == id)
                    };
                    if let Some(s) = src {
                        match field {
                            "title" => target.title = s.title.clone(),
                            "notes" => target.notes = s.notes.clone(),
                            "priority" => target.priority = s.priority.clone(),
                            "category_id" => target.category_id = s.category_id.clone(),
                            "frequency" => target.frequency = s.frequency.clone(),
                            "days_of_week" => target.days_of_week = s.days_of_week.clone(),
                            "day_of_month" => target.day_of_month = s.day_of_month,
                            "yearly_dates" => target.yearly_dates = s.yearly_dates.clone(),
                            "enabled" => target.enabled = s.enabled,
                            _ => {}
                        }
                    }
                }
                ConflictChoice::UseCustom(custom) => match field {
                    "title" => target.title = custom.clone(),
                    "notes" => target.notes = custom.clone(),
                    "priority" => target.priority = custom.clone(),
                    "frequency" => target.frequency = custom.clone(),
                    _ => {
                        return Err(SyncError::InvalidResolution(format!(
                            "custom value not supported for routine.{field}"
                        )));
                    }
                },
            }
        }
        ConflictEntityKind::Pin => {}
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::crypto::{decrypt_snapshot, encrypt_snapshot_with_iterations};

    fn sample_project(id: &str, name: &str) -> SyncProject {
        SyncProject {
            id: id.into(),
            name: name.into(),
            notes: String::new(),
            archived: false,
            sort_order: 1,
            created_at: 1000,
            key: "WEB".into(),
            icon: "globe".into(),
            color: "blue".into(),
            theme_colors: vec![],
            theme_mode: "auto".into(),
            theme_intensity: 50,
            theme_grain: 0,
        }
    }

    fn sample_lane(id: &str, project_id: &str, name: &str, status: &str) -> SyncLane {
        SyncLane {
            id: id.into(),
            project_id: project_id.into(),
            name: name.into(),
            status: status.into(),
            sort_order: 1,
        }
    }

    fn sample_task(id: &str, project_id: &str, lane_id: &str, title: &str) -> SyncTask {
        SyncTask {
            id: id.into(),
            project_id: project_id.into(),
            lane_id: lane_id.into(),
            number: 1,
            title: title.into(),
            notes: "base notes".into(),
            status: "todo".into(),
            priority: "medium".into(),
            due_date: None,
            today_date: None,
            sort_order: 1,
            created_at: 1000,
            completed_at: None,
            label_ids: vec![],
            kind: "task".into(),
            cycle_id: None,
            module_id: None,
            archived_at: None,
        }
    }

    fn base_snapshot() -> SyncSnapshot {
        let mut s = SyncSnapshot::empty(1000);
        s.projects.push(sample_project("p1", "Website"));
        s.lanes.push(sample_lane("l1", "p1", "To Do", "todo"));
        s.lanes.push(sample_lane("l2", "p1", "Done", "done"));
        s.tasks.push(sample_task("t1", "p1", "l1", "Fix header"));
        s.normalize();
        s
    }

    #[test]
    fn crypto_roundtrip_and_wrong_passphrase() {
        let snap = base_snapshot();
        let encrypted = encrypt_snapshot_with_iterations(&snap, "correct-horse-battery", 1_000).unwrap();
        assert!(!encrypted.contains("Fix header"));
        let decrypted = decrypt_snapshot(&encrypted, "correct-horse-battery").unwrap();
        assert_eq!(decrypted, snap);

        let err = decrypt_snapshot(&encrypted, "wrong-passphrase").unwrap_err();
        assert!(matches!(err, SyncError::DecryptionFailed));
    }

    #[test]
    fn auto_merges_non_overlapping_field_edits() {
        let base = base_snapshot();
        let mut local = base.clone();
        local.exported_at = 2000;
        local.tasks[0].title = "Fix header on Safari".into();
        local.tasks[0].today_date = Some("2026-12-13".into());

        let mut remote = base.clone();
        remote.exported_at = 2100;
        remote.tasks[0].priority = "urgent".into();
        remote.tasks[0].notes = "Updated notes from Samsung".into();

        let result = merge_snapshots(Some(&base), &local, &remote);
        assert!(result.conflicts.is_empty());
        let t = &result.merged.tasks[0];
        assert_eq!(t.title, "Fix header on Safari");
        assert_eq!(t.today_date.as_deref(), Some("2026-12-13"));
        assert_eq!(t.priority, "urgent");
        assert_eq!(t.notes, "Updated notes from Samsung");
    }

    #[test]
    fn detects_and_resolves_same_field_conflict() {
        let base = base_snapshot();
        let mut local = base.clone();
        local.tasks[0].title = "Title from Mac".into();
        let mut remote = base.clone();
        remote.tasks[0].title = "Title from Samsung".into();

        let result = merge_snapshots(Some(&base), &local, &remote);
        assert_eq!(result.conflicts.len(), 1);
        let c = &result.conflicts[0];
        assert_eq!(c.field, "title");
        assert_eq!(c.local_value.as_deref(), Some("Title from Mac"));
        assert_eq!(c.remote_value.as_deref(), Some("Title from Samsung"));

        // Resolve using remote
        let resolved = apply_resolutions(
            &result.merged,
            &local,
            &remote,
            &result.conflicts,
            &[ConflictResolution { conflict_id: c.id.clone(), choice: ConflictChoice::UseRemote }],
        )
        .unwrap();
        assert_eq!(resolved.tasks[0].title, "Title from Samsung");

        // Resolve using custom merged text
        let custom = apply_resolutions(
            &result.merged,
            &local,
            &remote,
            &result.conflicts,
            &[ConflictResolution {
                conflict_id: c.id.clone(),
                choice: ConflictChoice::UseCustom("Combined title".into()),
            }],
        )
        .unwrap();
        assert_eq!(custom.tasks[0].title, "Combined title");
    }

    #[test]
    fn deletion_propagates_when_unchanged_and_conflicts_when_edited() {
        let base = base_snapshot();

        // Unchanged on remote, deleted locally -> deletion propagates
        let mut local_deleted = base.clone();
        local_deleted.tasks.clear();
        local_deleted.tombstones.insert(tombstone_key(ConflictEntityKind::Task, "t1"), 2000);

        let clean = merge_snapshots(Some(&base), &local_deleted, &base);
        assert!(clean.conflicts.is_empty());
        assert!(clean.merged.tasks.is_empty());
        assert!(clean.merged.tombstones.contains_key("task:t1"));

        // Edited on remote, deleted locally -> DeleteVsEdit conflict
        let mut remote_edited = base.clone();
        remote_edited.tasks[0].notes = "Important note added on phone".into();

        let conflicted = merge_snapshots(Some(&base), &local_deleted, &remote_edited);
        assert_eq!(conflicted.conflicts.len(), 1);
        assert_eq!(conflicted.conflicts[0].kind, ConflictKind::DeleteVsEdit);
        // Tentative merged keeps the edited version so nothing is silently lost.
        assert_eq!(conflicted.merged.tasks.len(), 1);

        // User chooses Local (delete)
        let resolved_delete = apply_resolutions(
            &conflicted.merged,
            &local_deleted,
            &remote_edited,
            &conflicted.conflicts,
            &[ConflictResolution { conflict_id: conflicted.conflicts[0].id.clone(), choice: ConflictChoice::UseLocal }],
        )
        .unwrap();
        assert!(resolved_delete.tasks.is_empty());
    }
}
