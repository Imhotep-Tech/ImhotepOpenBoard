import 'fake-indexeddb/auto';
import { describe, expect, it } from 'vitest';
import { addDaysISO } from './dates';
import { clearAllData, loadSnapshot, loadSyncMeta, saveSnapshot, saveSyncMeta } from './db';
import {
  addLabel,
  addModule,
  addPersonalTask,
  addRoutine,
  addTodayCategory,
  applyDueRoutines,
  createProject,
  createProjectTask,
  deletePersonalTask,
  deleteProjectTask,
  deleteTodayCategory,
  getTodayProjectTasks,
  partitionPersonalTasks,
  setProjectTaskToday,
  togglePersonalTaskCompleted,
  toggleProjectTaskDone,
  updatePersonalTask,
  updateProjectTask,
} from './store';
import { base64ToUtf8, utf8ToBase64 } from './sync';
import { defaultSyncMeta, emptySnapshot } from './types';

describe('Personal tasks: Today / Tomorrow / Upcoming & auto-surfacing', () => {
  it('partitions tasks into Today, Tomorrow, and Upcoming and auto-surfaces future tasks on their day', () => {
    const day1 = '2026-12-13';
    const day2 = addDaysISO(day1, 1); // 2026-12-14
    const day5 = addDaysISO(day1, 4); // 2026-12-17
    const yesterday = addDaysISO(day1, -1); // 2026-12-12

    let snap = emptySnapshot(1000);
    snap = addPersonalTask(snap, { title: 'Carryover from yesterday', scheduled_date: yesterday }, 1001).snapshot;
    snap = addPersonalTask(snap, { title: 'Today task', scheduled_date: day1, priority: 'high' }, 1002).snapshot;
    snap = addPersonalTask(snap, { title: 'Tomorrow task', scheduled_date: day2 }, 1003).snapshot;
    snap = addPersonalTask(snap, { title: 'Upcoming task', scheduled_date: day5 }, 1004).snapshot;

    // On day1: yesterday + day1 are in Today; day2 in Tomorrow; day5 in Upcoming
    const b1 = partitionPersonalTasks(snap.personal_tasks, day1, day2);
    expect(b1.todayOpen.map((t) => t.title)).toEqual(['Carryover from yesterday', 'Today task']);
    expect(b1.tomorrowOpen.map((t) => t.title)).toEqual(['Tomorrow task']);
    expect(b1.upcomingCount).toBe(1);
    expect(b1.upcomingGroups[0].date).toBe(day5);

    // Advance calendar to day2: Tomorrow task automatically surfaces in Today!
    const day3 = addDaysISO(day2, 1);
    const b2 = partitionPersonalTasks(snap.personal_tasks, day2, day3);
    expect(b2.todayOpen.map((t) => t.title)).toEqual([
      'Carryover from yesterday',
      'Today task',
      'Tomorrow task',
    ]);
    expect(b2.tomorrowOpen).toHaveLength(0);
    expect(b2.upcomingCount).toBe(1);

    // Advance calendar to day5: Upcoming task automatically surfaces in Today!
    const day6 = addDaysISO(day5, 1);
    const b5 = partitionPersonalTasks(snap.personal_tasks, day5, day6);
    expect(b5.todayOpen).toHaveLength(4);
    expect(b5.upcomingCount).toBe(0);
  });

  it('supports editing, rescheduling, completing, and deleting with tombstone', () => {
    const today = '2026-12-13';
    const now = new Date(2026, 11, 13, 14, 0, 0).getTime();

    let snap = emptySnapshot(now);
    const created = addPersonalTask(snap, { title: 'Buy coffee', scheduled_date: today }, now);
    snap = created.snapshot;

    snap = updatePersonalTask(snap, created.task.id, { title: 'Buy espresso beans', priority: 'medium' }, now + 10);
    expect(snap.personal_tasks[0].title).toBe('Buy espresso beans');
    expect(snap.personal_tasks[0].priority).toBe('medium');

    snap = togglePersonalTaskCompleted(snap, created.task.id, now + 20);
    const buckets = partitionPersonalTasks(snap.personal_tasks, today, addDaysISO(today, 1));
    expect(buckets.todayOpen).toHaveLength(0);
    expect(buckets.completedToday).toHaveLength(1);

    snap = deletePersonalTask(snap, created.task.id, now + 30);
    expect(snap.personal_tasks).toHaveLength(0);
    expect(snap.tombstones[`personal_task:${created.task.id}`]).toBe(now + 30);
  });
});

describe('Projects & Project Tasks CRUD', () => {
  it('creates project with default lanes, moves tasks across lanes, toggles Today, and records tombstones on delete', () => {
    const today = '2026-12-13';
    const now = new Date(2026, 11, 13, 15, 0, 0).getTime();

    let snap = emptySnapshot(now);
    const projRes = createProject(snap, { name: 'Web PWA', key: 'WEB' }, now);
    snap = projRes.snapshot;
    expect(snap.projects).toHaveLength(1);
    expect(snap.lanes).toHaveLength(4);

    const lblRes = addLabel(snap, projRes.project.id, 'Frontend', '#EAB308', now);
    snap = lblRes.snapshot;
    const modRes = addModule(snap, projRes.project.id, 'Sync Engine', '', now);
    snap = modRes.snapshot;

    const taskRes = createProjectTask(
      snap,
      {
        project_id: projRes.project.id,
        title: 'Wire WASM crypto',
        label_ids: [lblRes.label.id],
        module_id: modRes.module.id,
      },
      now,
    );
    snap = taskRes.snapshot;
    expect(taskRes.task.number).toBe(1);
    expect(taskRes.task.status).toBe('todo');

    // Pull into Today
    snap = setProjectTaskToday(snap, taskRes.task.id, today, now + 10);
    expect(getTodayProjectTasks(snap, today).open).toHaveLength(1);

    // Move to Done lane
    const doneLane = snap.lanes.find((l) => l.status === 'done')!;
    snap = updateProjectTask(snap, taskRes.task.id, { lane_id: doneLane.id }, now + 20);
    expect(snap.tasks[0].status).toBe('done');
    expect(snap.tasks[0].completed_at).toBe(now + 20);
    expect(getTodayProjectTasks(snap, today).completedToday).toHaveLength(1);

    // Toggle back to open
    snap = toggleProjectTaskDone(snap, taskRes.task.id, now + 30);
    expect(snap.tasks[0].status).toBe('todo');
    expect(snap.tasks[0].completed_at).toBeNull();

    // Delete records tombstone
    snap = deleteProjectTask(snap, taskRes.task.id, now + 40);
    expect(snap.tasks).toHaveLength(0);
    expect(snap.tombstones[`task:${taskRes.task.id}`]).toBe(now + 40);
  });
});

describe('IndexedDB persistence and UTF-8 base64 helpers', () => {
  it('persists and reloads snapshots and sync metadata from IndexedDB', async () => {
    await clearAllData();
    const snap = addPersonalTask(emptySnapshot(5000), { title: 'Offline task 🚀', scheduled_date: '2026-12-13' }, 5000)
      .snapshot;
    const meta = {
      ...defaultSyncMeta(),
      last_remote_sha: 'abc123',
      config: { owner: 'imhotep', repo: 'sync-vault', pat: 'pat_test', passphrase: 'secret', autoSync: true },
    };

    await saveSnapshot(snap);
    await saveSyncMeta(meta);

    const loadedSnap = await loadSnapshot();
    const loadedMeta = await loadSyncMeta();

    expect(loadedSnap.personal_tasks).toHaveLength(1);
    expect(loadedSnap.personal_tasks[0].title).toBe('Offline task 🚀');
    expect(loadedMeta.last_remote_sha).toBe('abc123');
    expect(loadedMeta.config.repo).toBe('sync-vault');
  });

  it('round-trips UTF-8 strings with emojis and non-ASCII via base64', () => {
    const sample = '{"title":"ImhotepOpenBoard ⚡ مرحبا 日本語"}';
    expect(base64ToUtf8(utf8ToBase64(sample))).toBe(sample);
  });
});

describe('Today categories and Routines', () => {
  it('creates categories, evaluates weekly/monthly/yearly routines without duplication, and handles category deletion', () => {
    let snap = emptySnapshot(1_700_000_000_000);
    const catRes = addTodayCategory(snap, { name: 'Health', color: 'green' });
    snap = catRes.snapshot;
    const healthId = catRes.category.id;

    // 2026-12-16 is Wednesday (ISO weekday 3)
    const weekly = addRoutine(snap, {
      title: 'Workout',
      priority: 'high',
      category_id: healthId,
      frequency: 'weekly',
      days_of_week: [1, 3, 5],
    });
    snap = weekly.snapshot;

    const monthly = addRoutine(snap, {
      title: 'Pay rent',
      frequency: 'monthly',
      day_of_month: 31,
    });
    snap = monthly.snapshot;

    const yearly = addRoutine(snap, {
      title: 'Annual review',
      frequency: 'yearly',
      yearly_dates: ['12-16'],
    });
    snap = yearly.snapshot;

    const run1 = applyDueRoutines(snap, '2026-12-16');
    expect(run1.created.map((t) => t.title)).toEqual(['Workout', 'Annual review']);
    expect(run1.created[0].category_id).toBe(healthId);
    expect(run1.created[0].routine_id).toBe(weekly.routine.id);

    // Re-running on the same day does not duplicate
    const run2 = applyDueRoutines(run1.snapshot, '2026-12-16');
    expect(run2.created).toHaveLength(0);

    // Monthly day 31 clamps to Feb 28 in non-leap year 2027-02-28
    const feb = applyDueRoutines(run2.snapshot, '2027-02-28');
    expect(feb.created.some((t) => t.routine_id === monthly.routine.id)).toBe(true);

    // Deleting category clears category_id on tasks & routines without deleting them
    const afterDel = deleteTodayCategory(feb.snapshot, healthId);
    expect(afterDel.today_categories).toHaveLength(0);
    expect(afterDel.personal_tasks.find((t) => t.title === 'Workout')?.category_id).toBeNull();
  });
});
