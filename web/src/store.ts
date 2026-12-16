import { isSameLocalDay, todayISO, tomorrowISO } from './dates';
import {
  type Priority,
  type RoutineFrequency,
  type SyncLabel,
  type SyncLane,
  type SyncModule,
  type SyncPersonalTask,
  type SyncProject,
  type SyncRoutine,
  type SyncSnapshot,
  type SyncTask,
  type SyncTodayCategory,
  type TaskKind,
  type TaskStatus,
  tombstoneKey,
} from './types';

export function newId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

export function normalizeSnapshot(snap: SyncSnapshot): SyncSnapshot {
  const projects = [...snap.projects].sort((a, b) => a.id.localeCompare(b.id));
  const lanes = [...snap.lanes].sort((a, b) => a.id.localeCompare(b.id));
  const labels = [...snap.labels].sort((a, b) => a.id.localeCompare(b.id));
  const cycles = [...snap.cycles].sort((a, b) => a.id.localeCompare(b.id));
  const modules = [...snap.modules].sort((a, b) => a.id.localeCompare(b.id));
  const tasks = [...snap.tasks]
    .map((t) => ({ ...t, label_ids: Array.from(new Set(t.label_ids)).sort() }))
    .sort((a, b) => a.id.localeCompare(b.id));
  const personal_tasks = [...snap.personal_tasks].sort((a, b) => a.id.localeCompare(b.id));
  const today_categories = [...(snap.today_categories ?? [])].sort((a, b) => a.id.localeCompare(b.id));
  const routines = [...(snap.routines ?? [])]
    .map((r) => ({
      ...r,
      days_of_week: Array.from(new Set(r.days_of_week)).sort((a, b) => a - b),
      yearly_dates: Array.from(new Set(r.yearly_dates)).sort(),
    }))
    .sort((a, b) => a.id.localeCompare(b.id));
  const pins = [...snap.pins].sort((a, b) => a.id.localeCompare(b.id));
  const history = [...snap.history].sort(
    (a, b) =>
      a.at - b.at ||
      a.task_id.localeCompare(b.task_id) ||
      a.field.localeCompare(b.field) ||
      a.old_value.localeCompare(b.old_value) ||
      a.new_value.localeCompare(b.new_value),
  );
  const tombstones: Record<string, number> = {};
  for (const k of Object.keys(snap.tombstones).sort()) {
    tombstones[k] = snap.tombstones[k];
  }
  return {
    ...snap,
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
}

export function snapshotsEqualIgnoringTimestamp(a: SyncSnapshot, b: SyncSnapshot): boolean {
  const na = { ...normalizeSnapshot(a), exported_at: 0 };
  const nb = { ...normalizeSnapshot(b), exported_at: 0 };
  return JSON.stringify(na) === JSON.stringify(nb);
}

// ---------------------------------------------------------------------------
// Personal Tasks (Standalone — no project required)
// ---------------------------------------------------------------------------

export function addPersonalTask(
  snap: SyncSnapshot,
  input: {
    title: string;
    notes?: string;
    scheduled_date: string;
    priority?: Priority;
    category_id?: string | null;
  },
  now = Date.now(),
): { snapshot: SyncSnapshot; task: SyncPersonalTask } {
  const title = input.title.trim();
  if (!title) throw new Error('Task title cannot be empty.');
  const maxOrder = snap.personal_tasks.reduce((m, t) => Math.max(m, t.sort_order), -1);
  const task: SyncPersonalTask = {
    id: newId(),
    title,
    notes: input.notes?.trim() ?? '',
    scheduled_date: input.scheduled_date,
    priority: input.priority ?? 'none',
    category_id: input.category_id ?? null,
    routine_id: null,
    sort_order: maxOrder + 1,
    created_at: now,
    completed_at: null,
  };
  return {
    task,
    snapshot: {
      ...snap,
      exported_at: now,
      personal_tasks: [...snap.personal_tasks, task],
    },
  };
}

export function updatePersonalTask(
  snap: SyncSnapshot,
  id: string,
  patch: Partial<
    Pick<SyncPersonalTask, 'title' | 'notes' | 'scheduled_date' | 'priority' | 'category_id' | 'completed_at'>
  >,
  now = Date.now(),
): SyncSnapshot {
  return {
    ...snap,
    exported_at: now,
    personal_tasks: snap.personal_tasks.map((t) =>
      t.id === id
        ? {
            ...t,
            ...patch,
            title: patch.title !== undefined ? patch.title.trim() || t.title : t.title,
          }
        : t,
    ),
  };
}

export function togglePersonalTaskCompleted(snap: SyncSnapshot, id: string, now = Date.now()): SyncSnapshot {
  return {
    ...snap,
    exported_at: now,
    personal_tasks: snap.personal_tasks.map((t) =>
      t.id === id ? { ...t, completed_at: t.completed_at ? null : now } : t,
    ),
  };
}

export function deletePersonalTask(snap: SyncSnapshot, id: string, now = Date.now()): SyncSnapshot {
  const tombstones = { ...snap.tombstones, [tombstoneKey('personal_task', id)]: now };
  return {
    ...snap,
    exported_at: now,
    personal_tasks: snap.personal_tasks.filter((t) => t.id !== id),
    tombstones,
  };
}

// ---------------------------------------------------------------------------
// Today Categories
// ---------------------------------------------------------------------------

export function addTodayCategory(
  snap: SyncSnapshot,
  input: { name: string; color?: string },
  now = Date.now(),
): { snapshot: SyncSnapshot; category: SyncTodayCategory } {
  const name = input.name.trim();
  if (!name) throw new Error('Category name cannot be empty.');
  const categories = snap.today_categories ?? [];
  const maxOrder = categories.reduce((m, c) => Math.max(m, c.sort_order), -1);
  const category: SyncTodayCategory = {
    id: newId(),
    name,
    color: input.color?.trim() || 'blue',
    sort_order: maxOrder + 1,
    created_at: now,
  };
  return {
    category,
    snapshot: {
      ...snap,
      exported_at: now,
      today_categories: [...categories, category],
    },
  };
}

export function updateTodayCategory(
  snap: SyncSnapshot,
  id: string,
  patch: Partial<Pick<SyncTodayCategory, 'name' | 'color'>>,
  now = Date.now(),
): SyncSnapshot {
  return {
    ...snap,
    exported_at: now,
    today_categories: (snap.today_categories ?? []).map((c) =>
      c.id === id
        ? {
            ...c,
            ...patch,
            name: patch.name !== undefined ? patch.name.trim() || c.name : c.name,
          }
        : c,
    ),
  };
}

export function deleteTodayCategory(snap: SyncSnapshot, id: string, now = Date.now()): SyncSnapshot {
  const tombstones = { ...snap.tombstones, [tombstoneKey('today_category', id)]: now };
  return {
    ...snap,
    exported_at: now,
    today_categories: (snap.today_categories ?? []).filter((c) => c.id !== id),
    routines: (snap.routines ?? []).map((r) => (r.category_id === id ? { ...r, category_id: null } : r)),
    personal_tasks: snap.personal_tasks.map((t) => (t.category_id === id ? { ...t, category_id: null } : t)),
    tombstones,
  };
}

// ---------------------------------------------------------------------------
// Routines
// ---------------------------------------------------------------------------

function daysInMonth(year: number, month: number): number {
  if (month === 2) {
    return year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0) ? 29 : 28;
  }
  return [4, 6, 9, 11].includes(month) ? 30 : 31;
}

/** ISO weekday: 1 = Monday .. 7 = Sunday */
export function isoWeekdayForDate(dateStr: string): number {
  const [y, m, d] = dateStr.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  const jsDay = dt.getUTCDay(); // 0 = Sun .. 6 = Sat
  return jsDay === 0 ? 7 : jsDay;
}

export function isRoutineDueOnDate(routine: SyncRoutine, dateStr: string): boolean {
  if (!routine.enabled) return false;
  const [y, m, d] = dateStr.split('-').map(Number);
  if (routine.frequency === 'weekly') {
    return routine.days_of_week.includes(isoWeekdayForDate(dateStr));
  }
  if (routine.frequency === 'monthly') {
    if (routine.day_of_month == null) return false;
    const maxDay = daysInMonth(y, m);
    const effective = Math.max(1, Math.min(routine.day_of_month, maxDay));
    return d === effective;
  }
  const mmdd = dateStr.slice(5, 10);
  return routine.yearly_dates.includes(mmdd);
}

export function addRoutine(
  snap: SyncSnapshot,
  input: {
    title: string;
    notes?: string;
    priority?: Priority;
    category_id?: string | null;
    frequency: RoutineFrequency;
    days_of_week?: number[];
    day_of_month?: number | null;
    yearly_dates?: string[];
    enabled?: boolean;
  },
  now = Date.now(),
): { snapshot: SyncSnapshot; routine: SyncRoutine } {
  const title = input.title.trim();
  if (!title) throw new Error('Routine title cannot be empty.');
  const routines = snap.routines ?? [];
  const maxOrder = routines.reduce((m, r) => Math.max(m, r.sort_order), -1);
  const routine: SyncRoutine = {
    id: newId(),
    title,
    notes: input.notes?.trim() ?? '',
    priority: input.priority ?? 'none',
    category_id: input.category_id ?? null,
    frequency: input.frequency,
    days_of_week: Array.from(new Set(input.days_of_week ?? [])).sort((a, b) => a - b),
    day_of_month: input.day_of_month ?? null,
    yearly_dates: Array.from(new Set(input.yearly_dates ?? [])).sort(),
    enabled: input.enabled ?? true,
    last_generated_date: null,
    sort_order: maxOrder + 1,
    created_at: now,
  };
  return {
    routine,
    snapshot: {
      ...snap,
      exported_at: now,
      routines: [...routines, routine],
    },
  };
}

export function updateRoutine(
  snap: SyncSnapshot,
  id: string,
  patch: Partial<
    Pick<
      SyncRoutine,
      'title' | 'notes' | 'priority' | 'category_id' | 'frequency' | 'days_of_week' | 'day_of_month' | 'yearly_dates' | 'enabled'
    >
  >,
  now = Date.now(),
): SyncSnapshot {
  return {
    ...snap,
    exported_at: now,
    routines: (snap.routines ?? []).map((r) =>
      r.id === id
        ? {
            ...r,
            ...patch,
            title: patch.title !== undefined ? patch.title.trim() || r.title : r.title,
          }
        : r,
    ),
  };
}

export function deleteRoutine(snap: SyncSnapshot, id: string, now = Date.now()): SyncSnapshot {
  const tombstones = { ...snap.tombstones, [tombstoneKey('routine', id)]: now };
  return {
    ...snap,
    exported_at: now,
    routines: (snap.routines ?? []).filter((r) => r.id !== id),
    personal_tasks: snap.personal_tasks.map((t) => (t.routine_id === id ? { ...t, routine_id: null } : t)),
    tombstones,
  };
}

export function applyDueRoutines(
  snap: SyncSnapshot,
  currentDate: string,
  now = Date.now(),
): { snapshot: SyncSnapshot; created: SyncPersonalTask[] } {
  const routines = snap.routines ?? [];
  if (routines.length === 0) return { snapshot: snap, created: [] };
  let nextTasks = [...snap.personal_tasks];
  let nextOrder = nextTasks
    .filter((t) => t.scheduled_date === currentDate)
    .reduce((m, t) => Math.max(m, t.sort_order), -1);
  const created: SyncPersonalTask[] = [];
  let changed = false;

  const nextRoutines = routines.map((routine) => {
    if (!routine.enabled) return routine;
    if (routine.last_generated_date && routine.last_generated_date >= currentDate) return routine;
    if (!isRoutineDueOnDate(routine, currentDate)) return routine;

    changed = true;
    const taskId = `rt-${routine.id}-${currentDate}`;
    if (!nextTasks.some((t) => t.id === taskId)) {
      nextOrder += 1;
      const task: SyncPersonalTask = {
        id: taskId,
        title: routine.title,
        notes: routine.notes,
        scheduled_date: currentDate,
        priority: routine.priority,
        category_id: routine.category_id,
        routine_id: routine.id,
        sort_order: nextOrder,
        created_at: now,
        completed_at: null,
      };
      nextTasks.push(task);
      created.push(task);
    }
    return { ...routine, last_generated_date: currentDate };
  });

  if (!changed) return { snapshot: snap, created: [] };
  return {
    created,
    snapshot: {
      ...snap,
      exported_at: now,
      personal_tasks: nextTasks,
      routines: nextRoutines,
    },
  };
}

export interface PersonalTaskBuckets {
  /** Open personal tasks with scheduled_date <= today (auto-surfaces future tasks once their day arrives + carryovers). */
  todayOpen: SyncPersonalTask[];
  /** Personal tasks completed today. */
  completedToday: SyncPersonalTask[];
  /** Open personal tasks scheduled for tomorrow. */
  tomorrowOpen: SyncPersonalTask[];
  /** Open personal tasks scheduled strictly after tomorrow, grouped by date ascending. */
  upcomingGroups: { date: string; tasks: SyncPersonalTask[] }[];
  upcomingCount: number;
}

export function partitionPersonalTasks(
  tasks: SyncPersonalTask[],
  today = todayISO(),
  tomorrow = tomorrowISO(),
): PersonalTaskBuckets {
  const byOrder = (a: SyncPersonalTask, b: SyncPersonalTask) =>
    a.scheduled_date.localeCompare(b.scheduled_date) || a.sort_order - b.sort_order || a.created_at - b.created_at;

  const todayOpen: SyncPersonalTask[] = [];
  const completedToday: SyncPersonalTask[] = [];
  const tomorrowOpen: SyncPersonalTask[] = [];
  const upcomingMap = new Map<string, SyncPersonalTask[]>();

  for (const t of tasks) {
    if (t.completed_at !== null) {
      if (isSameLocalDay(t.completed_at, today)) {
        completedToday.push(t);
      }
      continue;
    }
    if (t.scheduled_date <= today) {
      todayOpen.push(t);
    } else if (t.scheduled_date === tomorrow) {
      tomorrowOpen.push(t);
    } else {
      const list = upcomingMap.get(t.scheduled_date) ?? [];
      list.push(t);
      upcomingMap.set(t.scheduled_date, list);
    }
  }

  todayOpen.sort(byOrder);
  completedToday.sort((a, b) => (b.completed_at ?? 0) - (a.completed_at ?? 0));
  tomorrowOpen.sort(byOrder);

  const upcomingGroups = Array.from(upcomingMap.entries())
    .sort(([d1], [d2]) => d1.localeCompare(d2))
    .map(([date, list]) => ({ date, tasks: list.sort(byOrder) }));

  const upcomingCount = upcomingGroups.reduce((acc, g) => acc + g.tasks.length, 0);

  return { todayOpen, completedToday, tomorrowOpen, upcomingGroups, upcomingCount };
}

// ---------------------------------------------------------------------------
// Projects, Lanes, Labels, Modules
// ---------------------------------------------------------------------------

export function deriveProjectKey(name: string, existingKeys: Set<string>): string {
  const cleaned = name
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, '')
    .slice(0, 4);
  const base = cleaned.length >= 2 ? cleaned : 'PRJ';
  if (!existingKeys.has(base)) return base;
  for (let i = 2; i < 100; i++) {
    const candidate = `${base.slice(0, 3)}${i}`;
    if (!existingKeys.has(candidate)) return candidate;
  }
  return `${base}${Math.floor(Math.random() * 90 + 10)}`;
}

export function createProject(
  snap: SyncSnapshot,
  input: { name: string; key?: string; icon?: string; color?: string; notes?: string },
  now = Date.now(),
): { snapshot: SyncSnapshot; project: SyncProject } {
  const name = input.name.trim();
  if (!name) throw new Error('Project name cannot be empty.');
  const existingKeys = new Set(snap.projects.map((p) => p.key.toUpperCase()));
  const key = (input.key?.trim().toUpperCase() || deriveProjectKey(name, existingKeys)).slice(0, 8);
  const maxOrder = snap.projects.reduce((m, p) => Math.max(m, p.sort_order), -1);
  const projectId = newId();

  const project: SyncProject = {
    id: projectId,
    name,
    notes: input.notes?.trim() ?? '',
    archived: false,
    sort_order: maxOrder + 1,
    created_at: now,
    key,
    icon: input.icon?.trim() || '📁',
    color: input.color?.trim() || '#EAB308',
    theme_colors: [],
    theme_mode: 'auto',
    theme_intensity: 50,
    theme_grain: 0,
  };

  const defaultLanes: SyncLane[] = [
    { id: newId(), project_id: projectId, name: 'Backlog', status: 'backlog', sort_order: 0 },
    { id: newId(), project_id: projectId, name: 'To Do', status: 'todo', sort_order: 1 },
    { id: newId(), project_id: projectId, name: 'In Progress', status: 'doing', sort_order: 2 },
    { id: newId(), project_id: projectId, name: 'Done', status: 'done', sort_order: 3 },
  ];

  return {
    project,
    snapshot: {
      ...snap,
      exported_at: now,
      projects: [...snap.projects, project],
      lanes: [...snap.lanes, ...defaultLanes],
    },
  };
}

export function addLabel(
  snap: SyncSnapshot,
  projectId: string,
  name: string,
  color = '#EAB308',
  now = Date.now(),
): { snapshot: SyncSnapshot; label: SyncLabel } {
  const trimmed = name.trim();
  if (!trimmed) throw new Error('Label name cannot be empty.');
  const projectLabels = snap.labels.filter((l) => l.project_id === projectId);
  const label: SyncLabel = {
    id: newId(),
    project_id: projectId,
    name: trimmed,
    color,
    sort_order: projectLabels.length,
  };
  return {
    label,
    snapshot: {
      ...snap,
      exported_at: now,
      labels: [...snap.labels, label],
    },
  };
}

export function addModule(
  snap: SyncSnapshot,
  projectId: string,
  name: string,
  description = '',
  now = Date.now(),
): { snapshot: SyncSnapshot; module: SyncModule } {
  const trimmed = name.trim();
  if (!trimmed) throw new Error('Module name cannot be empty.');
  const projectModules = snap.modules.filter((m) => m.project_id === projectId);
  const mod: SyncModule = {
    id: newId(),
    project_id: projectId,
    name: trimmed,
    description: description.trim(),
    sort_order: projectModules.length,
  };
  return {
    module: mod,
    snapshot: {
      ...snap,
      exported_at: now,
      modules: [...snap.modules, mod],
    },
  };
}

// ---------------------------------------------------------------------------
// Project Tasks
// ---------------------------------------------------------------------------

export function createProjectTask(
  snap: SyncSnapshot,
  input: {
    project_id: string;
    title: string;
    notes?: string;
    lane_id?: string;
    priority?: Priority;
    kind?: TaskKind;
    due_date?: string | null;
    today_date?: string | null;
    label_ids?: string[];
    module_id?: string | null;
  },
  now = Date.now(),
): { snapshot: SyncSnapshot; task: SyncTask } {
  const title = input.title.trim();
  if (!title) throw new Error('Task title cannot be empty.');

  const projectLanes = snap.lanes
    .filter((l) => l.project_id === input.project_id)
    .sort((a, b) => a.sort_order - b.sort_order);

  const chosenLane =
    projectLanes.find((l) => l.id === input.lane_id) ??
    projectLanes.find((l) => l.status === 'todo') ??
    projectLanes[0];

  const status: TaskStatus = chosenLane?.status ?? 'todo';
  const projectTasks = snap.tasks.filter((t) => t.project_id === input.project_id);
  const nextNumber = projectTasks.reduce((m, t) => Math.max(m, t.number), 0) + 1;
  const maxOrder = projectTasks.reduce((m, t) => Math.max(m, t.sort_order), -1);

  const task: SyncTask = {
    id: newId(),
    project_id: input.project_id,
    lane_id: chosenLane?.id ?? '',
    number: nextNumber,
    title,
    notes: input.notes ?? '',
    status,
    priority: input.priority ?? 'none',
    due_date: input.due_date ?? null,
    today_date: input.today_date ?? null,
    sort_order: maxOrder + 1,
    created_at: now,
    completed_at: status === 'done' ? now : null,
    label_ids: input.label_ids ?? [],
    kind: input.kind ?? 'task',
    cycle_id: null,
    module_id: input.module_id ?? null,
    archived_at: null,
  };

  return {
    task,
    snapshot: {
      ...snap,
      exported_at: now,
      tasks: [...snap.tasks, task],
    },
  };
}

export function updateProjectTask(
  snap: SyncSnapshot,
  taskId: string,
  patch: Partial<
    Pick<
      SyncTask,
      | 'title'
      | 'notes'
      | 'lane_id'
      | 'status'
      | 'priority'
      | 'kind'
      | 'due_date'
      | 'today_date'
      | 'label_ids'
      | 'module_id'
      | 'archived_at'
      | 'completed_at'
      | 'sort_order'
    >
  >,
  now = Date.now(),
): SyncSnapshot {
  const laneById = new Map(snap.lanes.map((l) => [l.id, l]));
  return {
    ...snap,
    exported_at: now,
    tasks: snap.tasks.map((t) => {
      if (t.id !== taskId) return t;
      let nextStatus = patch.status ?? t.status;
      if (patch.lane_id && patch.lane_id !== t.lane_id) {
        const targetLane = laneById.get(patch.lane_id);
        if (targetLane) nextStatus = targetLane.status;
      }
      let nextCompletedAt = patch.completed_at !== undefined ? patch.completed_at : t.completed_at;
      if (nextStatus === 'done' && t.status !== 'done' && patch.completed_at === undefined) {
        nextCompletedAt = now;
      } else if (nextStatus !== 'done' && t.status === 'done' && patch.completed_at === undefined) {
        nextCompletedAt = null;
      }
      return {
        ...t,
        ...patch,
        title: patch.title !== undefined ? patch.title.trim() || t.title : t.title,
        status: nextStatus,
        completed_at: nextCompletedAt,
      };
    }),
  };
}

export function toggleProjectTaskDone(snap: SyncSnapshot, taskId: string, now = Date.now()): SyncSnapshot {
  const task = snap.tasks.find((t) => t.id === taskId);
  if (!task) return snap;
  const projectLanes = snap.lanes
    .filter((l) => l.project_id === task.project_id)
    .sort((a, b) => a.sort_order - b.sort_order);

  if (task.status === 'done') {
    const todoLane =
      projectLanes.find((l) => l.status === 'todo') ??
      projectLanes.find((l) => l.status !== 'done') ??
      projectLanes[0];
    return updateProjectTask(
      snap,
      taskId,
      { lane_id: todoLane?.id ?? task.lane_id, status: todoLane?.status ?? 'todo', completed_at: null },
      now,
    );
  }
  const doneLane = projectLanes.find((l) => l.status === 'done');
  return updateProjectTask(
    snap,
    taskId,
    { lane_id: doneLane?.id ?? task.lane_id, status: 'done', completed_at: now },
    now,
  );
}

export function setProjectTaskToday(
  snap: SyncSnapshot,
  taskId: string,
  todayDate: string | null,
  now = Date.now(),
): SyncSnapshot {
  return updateProjectTask(snap, taskId, { today_date: todayDate }, now);
}

export function deleteProjectTask(snap: SyncSnapshot, taskId: string, now = Date.now()): SyncSnapshot {
  const tombstones = { ...snap.tombstones, [tombstoneKey('task', taskId)]: now };
  return {
    ...snap,
    exported_at: now,
    tasks: snap.tasks.filter((t) => t.id !== taskId),
    tombstones,
  };
}

export function getTodayProjectTasks(
  snap: SyncSnapshot,
  today = todayISO(),
): { open: SyncTask[]; completedToday: SyncTask[] } {
  const open: SyncTask[] = [];
  const completedToday: SyncTask[] = [];

  for (const t of snap.tasks) {
    if (t.archived_at !== null) continue;
    if (!t.today_date) continue;
    if (t.status === 'done') {
      if (isSameLocalDay(t.completed_at, today)) {
        completedToday.push(t);
      }
      continue;
    }
    if (t.today_date <= today) {
      open.push(t);
    }
  }

  open.sort((a, b) => (a.today_date ?? '').localeCompare(b.today_date ?? '') || a.sort_order - b.sort_order);
  completedToday.sort((a, b) => (b.completed_at ?? 0) - (a.completed_at ?? 0));
  return { open, completedToday };
}
