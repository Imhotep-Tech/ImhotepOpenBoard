export const SNAPSHOT_FORMAT = 'openboard-sync';
export const SNAPSHOT_VERSION = 1;

export type TaskStatus = 'backlog' | 'todo' | 'doing' | 'done';
export type Priority = 'none' | 'low' | 'medium' | 'high' | 'urgent';
export type TaskKind = 'task' | 'bug' | 'feature' | 'improvement';
export type RoutineFrequency = 'weekly' | 'monthly' | 'yearly';

export interface SyncProject {
  id: string;
  name: string;
  notes: string;
  archived: boolean;
  sort_order: number;
  created_at: number;
  key: string;
  icon: string;
  color: string;
  theme_colors: string[];
  theme_mode: string;
  theme_intensity: number;
  theme_grain: number;
}

export interface SyncLane {
  id: string;
  project_id: string;
  name: string;
  status: TaskStatus;
  sort_order: number;
}

export interface SyncLabel {
  id: string;
  project_id: string;
  name: string;
  color: string;
  sort_order: number;
}

export interface SyncCycle {
  id: string;
  project_id: string;
  name: string;
  start_date: string;
  end_date: string;
  sort_order: number;
}

export interface SyncModule {
  id: string;
  project_id: string;
  name: string;
  description: string;
  sort_order: number;
}

export interface SyncTask {
  id: string;
  project_id: string;
  lane_id: string;
  number: number;
  title: string;
  notes: string;
  status: TaskStatus;
  priority: Priority;
  due_date: string | null;
  today_date: string | null;
  sort_order: number;
  created_at: number;
  completed_at: number | null;
  label_ids: string[];
  kind: TaskKind;
  cycle_id: string | null;
  module_id: string | null;
  archived_at: number | null;
}

export interface SyncPersonalTask {
  id: string;
  title: string;
  notes: string;
  /** YYYY-MM-DD */
  scheduled_date: string;
  priority: Priority;
  category_id?: string | null;
  routine_id?: string | null;
  sort_order: number;
  created_at: number;
  completed_at: number | null;
}

export interface SyncTodayCategory {
  id: string;
  name: string;
  color: string;
  sort_order: number;
  created_at: number;
}

export interface SyncRoutine {
  id: string;
  title: string;
  notes: string;
  priority: Priority;
  category_id: string | null;
  frequency: RoutineFrequency;
  days_of_week: number[];
  day_of_month: number | null;
  yearly_dates: string[];
  enabled: boolean;
  last_generated_date: string | null;
  sort_order: number;
  created_at: number;
}

export interface SyncPin {
  id: string;
  project_id: string;
  kind: string;
  item_id: string;
  sort_order: number;
}

export interface SyncTaskChange {
  task_id: string;
  at: number;
  field: string;
  old_value: string;
  new_value: string;
}

export interface SyncSnapshot {
  format: string;
  version: number;
  exported_at: number;
  projects: SyncProject[];
  lanes: SyncLane[];
  labels: SyncLabel[];
  cycles: SyncCycle[];
  modules: SyncModule[];
  tasks: SyncTask[];
  personal_tasks: SyncPersonalTask[];
  today_categories?: SyncTodayCategory[];
  routines?: SyncRoutine[];
  pins: SyncPin[];
  history: SyncTaskChange[];
  tombstones: Record<string, number>;
}

export type ConflictEntityKind =
  | 'project'
  | 'lane'
  | 'label'
  | 'cycle'
  | 'module'
  | 'task'
  | 'personaltask'
  | 'personal_task'
  | 'todaycategory'
  | 'today_category'
  | 'routine'
  | 'pin';

export type ConflictKind = 'field_conflict' | 'delete_vs_edit';

export interface SyncConflict {
  id: string;
  entity_kind: ConflictEntityKind;
  entity_id: string;
  entity_label: string;
  field: string;
  kind: ConflictKind;
  base_value: string | null;
  local_value: string | null;
  remote_value: string | null;
}

export type ConflictChoice =
  | { choice: 'use_local' }
  | { choice: 'use_remote' }
  | { choice: 'use_custom'; value: string };

export interface ConflictResolution {
  conflict_id: string;
  choice: ConflictChoice;
}

export interface MergeResult {
  merged: SyncSnapshot;
  conflicts: SyncConflict[];
}

export interface GitHubSyncConfig {
  owner: string;
  repo: string;
  pat: string;
  passphrase: string;
  autoSync: boolean;
}

export interface SyncMeta {
  base_snapshot: SyncSnapshot | null;
  last_remote_sha: string | null;
  last_synced_at: number | null;
  pending_remote_snapshot: SyncSnapshot | null;
  pending_remote_sha: string | null;
  pending_conflicts: SyncConflict[];
  config: GitHubSyncConfig;
}

export type ThemePreference = 'dark' | 'light';

export function emptySnapshot(now = Date.now()): SyncSnapshot {
  return {
    format: SNAPSHOT_FORMAT,
    version: SNAPSHOT_VERSION,
    exported_at: now,
    projects: [],
    lanes: [],
    labels: [],
    cycles: [],
    modules: [],
    tasks: [],
    personal_tasks: [],
    today_categories: [],
    routines: [],
    pins: [],
    history: [],
    tombstones: {},
  };
}

export function defaultSyncMeta(): SyncMeta {
  return {
    base_snapshot: null,
    last_remote_sha: null,
    last_synced_at: null,
    pending_remote_snapshot: null,
    pending_remote_sha: null,
    pending_conflicts: [],
    config: {
      owner: '',
      repo: '',
      pat: '',
      passphrase: '',
      autoSync: true,
    },
  };
}

export function tombstoneKey(
  kind: 'project' | 'lane' | 'label' | 'cycle' | 'module' | 'task' | 'personal_task' | 'today_category' | 'routine' | 'pin',
  id: string,
): string {
  return `${kind}:${id}`;
}
