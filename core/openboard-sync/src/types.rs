use std::collections::BTreeMap;

use serde::{Deserialize, Serialize};

pub const SNAPSHOT_FORMAT: &str = "openboard-sync";
pub const SNAPSHOT_VERSION: u32 = 1;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncSnapshot {
    pub format: String,
    pub version: u32,
    pub exported_at: i64,
    #[serde(default)]
    pub projects: Vec<SyncProject>,
    #[serde(default)]
    pub lanes: Vec<SyncLane>,
    #[serde(default)]
    pub labels: Vec<SyncLabel>,
    #[serde(default)]
    pub cycles: Vec<SyncCycle>,
    #[serde(default)]
    pub modules: Vec<SyncModule>,
    #[serde(default)]
    pub tasks: Vec<SyncTask>,
    #[serde(default)]
    pub personal_tasks: Vec<SyncPersonalTask>,
    #[serde(default)]
    pub today_categories: Vec<SyncTodayCategory>,
    #[serde(default)]
    pub routines: Vec<SyncRoutine>,
    #[serde(default)]
    pub pins: Vec<SyncPin>,
    #[serde(default)]
    pub history: Vec<SyncTaskChange>,
    /// Map of `"{entity_kind}:{entity_id}" -> deleted_at_ms` so offline deletions propagate instead of resurrecting.
    #[serde(default)]
    pub tombstones: BTreeMap<String, i64>,
}

impl SyncSnapshot {
    pub fn empty(exported_at: i64) -> Self {
        Self {
            format: SNAPSHOT_FORMAT.to_string(),
            version: SNAPSHOT_VERSION,
            exported_at,
            projects: Vec::new(),
            lanes: Vec::new(),
            labels: Vec::new(),
            cycles: Vec::new(),
            modules: Vec::new(),
            tasks: Vec::new(),
            personal_tasks: Vec::new(),
            today_categories: Vec::new(),
            routines: Vec::new(),
            pins: Vec::new(),
            history: Vec::new(),
            tombstones: BTreeMap::new(),
        }
    }

    /// Sorts all entity collections deterministically by id so snapshots compare and serialize consistently.
    pub fn normalize(&mut self) {
        self.projects.sort_by(|a, b| a.id.cmp(&b.id));
        self.lanes.sort_by(|a, b| a.id.cmp(&b.id));
        self.labels.sort_by(|a, b| a.id.cmp(&b.id));
        self.cycles.sort_by(|a, b| a.id.cmp(&b.id));
        self.modules.sort_by(|a, b| a.id.cmp(&b.id));
        for task in &mut self.tasks {
            task.label_ids.sort();
            task.label_ids.dedup();
        }
        self.tasks.sort_by(|a, b| a.id.cmp(&b.id));
        self.personal_tasks.sort_by(|a, b| a.id.cmp(&b.id));
        self.today_categories.sort_by(|a, b| a.id.cmp(&b.id));
        for routine in &mut self.routines {
            routine.days_of_week.sort();
            routine.days_of_week.dedup();
            routine.yearly_dates.sort();
            routine.yearly_dates.dedup();
        }
        self.routines.sort_by(|a, b| a.id.cmp(&b.id));
        self.pins.sort_by(|a, b| a.id.cmp(&b.id));
        self.history.sort_by(|a, b| {
            a.at.cmp(&b.at)
                .then_with(|| a.task_id.cmp(&b.task_id))
                .then_with(|| a.field.cmp(&b.field))
                .then_with(|| a.old_value.cmp(&b.old_value))
                .then_with(|| a.new_value.cmp(&b.new_value))
        });
        self.history.dedup();
    }
}

pub fn tombstone_key(kind: ConflictEntityKind, id: &str) -> String {
    format!("{}:{id}", kind.as_str())
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncProject {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub notes: String,
    #[serde(default)]
    pub archived: bool,
    pub sort_order: i64,
    pub created_at: i64,
    #[serde(default)]
    pub key: String,
    #[serde(default)]
    pub icon: String,
    #[serde(default)]
    pub color: String,
    #[serde(default)]
    pub theme_colors: Vec<String>,
    #[serde(default = "default_theme_mode")]
    pub theme_mode: String,
    #[serde(default = "default_theme_intensity")]
    pub theme_intensity: i64,
    #[serde(default)]
    pub theme_grain: i64,
}

fn default_theme_mode() -> String {
    "auto".to_string()
}

fn default_theme_intensity() -> i64 {
    50
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncLane {
    pub id: String,
    pub project_id: String,
    pub name: String,
    pub status: String,
    pub sort_order: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncLabel {
    pub id: String,
    pub project_id: String,
    pub name: String,
    pub color: String,
    pub sort_order: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncCycle {
    pub id: String,
    pub project_id: String,
    pub name: String,
    pub start_date: String,
    pub end_date: String,
    pub sort_order: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncModule {
    pub id: String,
    pub project_id: String,
    pub name: String,
    #[serde(default)]
    pub description: String,
    pub sort_order: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncTask {
    pub id: String,
    pub project_id: String,
    #[serde(default)]
    pub lane_id: String,
    #[serde(default)]
    pub number: i64,
    pub title: String,
    #[serde(default)]
    pub notes: String,
    pub status: String,
    pub priority: String,
    #[serde(default)]
    pub due_date: Option<String>,
    #[serde(default)]
    pub today_date: Option<String>,
    pub sort_order: i64,
    pub created_at: i64,
    #[serde(default)]
    pub completed_at: Option<i64>,
    #[serde(default)]
    pub label_ids: Vec<String>,
    #[serde(default = "default_task_kind")]
    pub kind: String,
    #[serde(default)]
    pub cycle_id: Option<String>,
    #[serde(default)]
    pub module_id: Option<String>,
    #[serde(default)]
    pub archived_at: Option<i64>,
}

fn default_task_kind() -> String {
    "task".to_string()
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncPersonalTask {
    pub id: String,
    pub title: String,
    #[serde(default)]
    pub notes: String,
    /// Calendar date (`YYYY-MM-DD`) the task is scheduled for (Today, Tomorrow, or any future/past date).
    pub scheduled_date: String,
    #[serde(default = "default_priority")]
    pub priority: String,
    #[serde(default)]
    pub category_id: Option<String>,
    #[serde(default)]
    pub routine_id: Option<String>,
    pub sort_order: i64,
    pub created_at: i64,
    #[serde(default)]
    pub completed_at: Option<i64>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncTodayCategory {
    pub id: String,
    pub name: String,
    #[serde(default = "default_category_color")]
    pub color: String,
    pub sort_order: i64,
    pub created_at: i64,
}

fn default_category_color() -> String {
    "blue".to_string()
}

fn default_frequency() -> String {
    "weekly".to_string()
}

fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncRoutine {
    pub id: String,
    pub title: String,
    #[serde(default)]
    pub notes: String,
    #[serde(default = "default_priority")]
    pub priority: String,
    #[serde(default)]
    pub category_id: Option<String>,
    #[serde(default = "default_frequency")]
    pub frequency: String,
    #[serde(default)]
    pub days_of_week: Vec<i32>,
    #[serde(default)]
    pub day_of_month: Option<i32>,
    #[serde(default)]
    pub yearly_dates: Vec<String>,
    #[serde(default = "default_true")]
    pub enabled: bool,
    #[serde(default)]
    pub last_generated_date: Option<String>,
    pub sort_order: i64,
    pub created_at: i64,
}

fn default_priority() -> String {
    "none".to_string()
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncPin {
    pub id: String,
    pub project_id: String,
    pub kind: String,
    pub item_id: String,
    pub sort_order: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncTaskChange {
    pub task_id: String,
    pub at: i64,
    pub field: String,
    #[serde(default)]
    pub old_value: String,
    #[serde(default)]
    pub new_value: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ConflictEntityKind {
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

impl ConflictEntityKind {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Project => "project",
            Self::Lane => "lane",
            Self::Label => "label",
            Self::Cycle => "cycle",
            Self::Module => "module",
            Self::Task => "task",
            Self::PersonalTask => "personal_task",
            Self::TodayCategory => "today_category",
            Self::Routine => "routine",
            Self::Pin => "pin",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ConflictKind {
    /// Both devices changed the same field to different values.
    FieldConflict,
    /// One device deleted the item while the other edited it.
    DeleteVsEdit,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SyncConflict {
    /// Stable identifier for this conflict (`"{entity_kind}:{entity_id}:{field}"`).
    pub id: String,
    pub entity_kind: ConflictEntityKind,
    pub entity_id: String,
    /// Human-readable name (e.g. task title or project name) for the Conflict Resolution UI.
    pub entity_label: String,
    /// Field name (e.g. `"title"`, `"notes"`, `"priority"`, or `"entity"` for DeleteVsEdit).
    pub field: String,
    pub kind: ConflictKind,
    /// Serialized/display values for base, local, and remote.
    pub base_value: Option<String>,
    pub local_value: Option<String>,
    pub remote_value: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "choice", content = "value", rename_all = "snake_case")]
pub enum ConflictChoice {
    UseLocal,
    UseRemote,
    UseCustom(String),
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ConflictResolution {
    pub conflict_id: String,
    pub choice: ConflictChoice,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct MergeResult {
    pub merged: SyncSnapshot,
    pub conflicts: Vec<SyncConflict>,
}
