import { useMemo, useState } from 'react';
import {
  Calendar,
  Check,
  ChevronDown,
  ChevronRight,
  FolderPlus,
  MoreHorizontal,
  Pencil,
  Plus,
  Repeat,
  Sun,
  Tag,
  Trash2,
  X,
} from 'lucide-react';
import { formatFriendlyDate, nextWeekISO, todayISO, tomorrowISO } from '../dates';
import { getTodayProjectTasks, partitionPersonalTasks } from '../store';
import type {
  Priority,
  RoutineFrequency,
  SyncPersonalTask,
  SyncProject,
  SyncRoutine,
  SyncSnapshot,
  SyncTask,
  SyncTodayCategory,
} from '../types';

type TodayTab = 'today' | 'tomorrow' | 'upcoming' | 'routines';

const CATEGORY_COLORS: { value: string; hex: string }[] = [
  { value: 'indigo', hex: '#6366f1' },
  { value: 'blue', hex: '#3b82f6' },
  { value: 'teal', hex: '#14b8a6' },
  { value: 'green', hex: '#22c55e' },
  { value: 'amber', hex: '#f59e0b' },
  { value: 'orange', hex: '#f97316' },
  { value: 'red', hex: '#ef4444' },
  { value: 'pink', hex: '#ec4899' },
  { value: 'purple', hex: '#a855f7' },
  { value: 'gray', hex: '#94a3b8' },
];

function categoryColorHex(color: string): string {
  return CATEGORY_COLORS.find((c) => c.value === color)?.hex ?? '#3b82f6';
}

interface TodayViewProps {
  snapshot: SyncSnapshot;
  onAddPersonalTask: (input: {
    title: string;
    scheduled_date: string;
    priority: Priority;
    category_id?: string | null;
  }) => void;
  onUpdatePersonalTask: (
    id: string,
    patch: Partial<Pick<SyncPersonalTask, 'title' | 'notes' | 'scheduled_date' | 'priority' | 'category_id'>>,
  ) => void;
  onTogglePersonalTask: (id: string) => void;
  onDeletePersonalTask: (id: string) => void;
  onToggleProjectTaskDone: (taskId: string) => void;
  onSetProjectTaskToday: (taskId: string, todayDate: string | null) => void;
  onOpenProjectTask: (task: SyncTask) => void;
  onAddCategory: (name: string, color: string) => void;
  onUpdateCategory: (id: string, patch: Partial<Pick<SyncTodayCategory, 'name' | 'color'>>) => void;
  onDeleteCategory: (id: string) => void;
  onAddRoutine: (input: {
    title: string;
    notes?: string;
    priority?: Priority;
    category_id?: string | null;
    frequency: RoutineFrequency;
    days_of_week?: number[];
    day_of_month?: number | null;
    yearly_dates?: string[];
    enabled?: boolean;
  }) => void;
  onUpdateRoutine: (
    id: string,
    patch: Partial<
      Pick<
        SyncRoutine,
        'title' | 'notes' | 'priority' | 'category_id' | 'frequency' | 'days_of_week' | 'day_of_month' | 'yearly_dates' | 'enabled'
      >
    >,
  ) => void;
  onDeleteRoutine: (id: string) => void;
}

const PRIORITIES: { value: Priority; label: string }[] = [
  { value: 'none', label: 'No priority' },
  { value: 'low', label: 'Low' },
  { value: 'medium', label: 'Medium' },
  { value: 'high', label: 'High' },
  { value: 'urgent', label: 'Urgent' },
];

export function TodayView({
  snapshot,
  onAddPersonalTask,
  onUpdatePersonalTask,
  onTogglePersonalTask,
  onDeletePersonalTask,
  onToggleProjectTaskDone,
  onSetProjectTaskToday,
  onOpenProjectTask,
  onAddCategory,
  onUpdateCategory,
  onDeleteCategory,
  onAddRoutine,
  onUpdateRoutine,
  onDeleteRoutine,
}: TodayViewProps) {
  const today = todayISO();
  const tomorrow = tomorrowISO();
  const nextWeek = nextWeekISO();

  const [tab, setTab] = useState<TodayTab>('today');
  const [quickTitle, setQuickTitle] = useState('');
  const [quickDate, setQuickDate] = useState<string>(today);
  const [quickPriority, setQuickPriority] = useState<Priority>('none');
  const [quickCategoryId, setQuickCategoryId] = useState<string>('');
  const [categoryFilter, setCategoryFilter] = useState<string | null>(null);
  const [showDatePicker, setShowDatePicker] = useState(false);

  const [openMenuId, setOpenMenuId] = useState<string | null>(null);
  const [editingPersonal, setEditingPersonal] = useState<SyncPersonalTask | null>(null);
  const [showProjectPicker, setShowProjectPicker] = useState(false);
  const [showCategoriesModal, setShowCategoriesModal] = useState(false);
  const [editingRoutine, setEditingRoutine] = useState<SyncRoutine | 'new' | null>(null);
  const [completedOpen, setCompletedOpen] = useState(false);

  const categories = snapshot.today_categories ?? [];
  const routines = snapshot.routines ?? [];

  const categoryMap = useMemo(() => {
    const map = new Map<string, SyncTodayCategory>();
    for (const c of categories) map.set(c.id, c);
    return map;
  }, [categories]);

  const filteredPersonalTasks = useMemo(() => {
    if (!categoryFilter) return snapshot.personal_tasks;
    return snapshot.personal_tasks.filter((t) => (t.category_id ?? null) === categoryFilter);
  }, [snapshot.personal_tasks, categoryFilter]);

  const buckets = useMemo(
    () => partitionPersonalTasks(filteredPersonalTasks, today, tomorrow),
    [filteredPersonalTasks, today, tomorrow],
  );

  const projectToday = useMemo(
    () => getTodayProjectTasks(snapshot, today),
    [snapshot, today],
  );

  const projectMap = useMemo(() => {
    const map = new Map<string, SyncProject>();
    for (const p of snapshot.projects) map.set(p.id, p);
    return map;
  }, [snapshot.projects]);

  const todayTotalCount = buckets.todayOpen.length + projectToday.open.length;
  const completedTotalCount = buckets.completedToday.length + projectToday.completedToday.length;

  const handleQuickAdd = (e: React.FormEvent) => {
    e.preventDefault();
    const title = quickTitle.trim();
    if (!title) return;
    onAddPersonalTask({
      title,
      scheduled_date: quickDate || today,
      priority: quickPriority,
      category_id: quickCategoryId || null,
    });
    setQuickTitle('');
    setQuickPriority('none');
  };

  const handleTabSwitch = (next: TodayTab) => {
    setTab(next);
    if (next === 'today') setQuickDate(today);
    if (next === 'tomorrow') setQuickDate(tomorrow);
    if (next === 'upcoming') setQuickDate(nextWeek);
  };

  const renderPersonalRow = (task: SyncPersonalTask) => {
    const isDone = task.completed_at !== null;
    const isCarryover = !isDone && task.scheduled_date < today;
    const cat = task.category_id ? categoryMap.get(task.category_id) : undefined;

    return (
      <div key={task.id} className={`task-row ${isDone ? 'done' : ''}`}>
        <button
          type="button"
          className={`check-circle ${isDone ? 'checked' : ''}`}
          aria-label={isDone ? 'Mark incomplete' : 'Mark complete'}
          onClick={() => onTogglePersonalTask(task.id)}
        >
          {isDone && <Check size={12} strokeWidth={3} />}
        </button>

        <div
          className="task-row-body"
          onClick={() => setEditingPersonal(task)}
          role="button"
          tabIndex={0}
          onKeyDown={(e) => {
            if (e.key === 'Enter' || e.key === ' ') {
              e.preventDefault();
              setEditingPersonal(task);
            }
          }}
        >
          <div className="task-row-title">{task.title}</div>
          <div className="task-row-meta">
            {isCarryover && (
              <span className="badge badge-warn">
                From {formatFriendlyDate(task.scheduled_date, today).toLowerCase()}
              </span>
            )}
            {cat && (
              <span className="label-pill" style={{ borderColor: categoryColorHex(cat.color) }}>
                <span
                  style={{
                    width: 7,
                    height: 7,
                    borderRadius: '50%',
                    background: categoryColorHex(cat.color),
                    display: 'inline-block',
                  }}
                />
                {cat.name}
              </span>
            )}
            {task.routine_id && (
              <span className="label-pill">
                <Repeat size={11} /> Routine
              </span>
            )}
            {task.priority !== 'none' && (
              <span className="label-pill">
                <span className={`priority-dot priority-${task.priority}`} />
                {task.priority}
              </span>
            )}
            {task.notes && <span>Has notes</span>}
          </div>
        </div>

        <div className="task-row-actions">
          <div className="menu-wrap">
            <button
              type="button"
              className="icon-btn"
              aria-label="Reschedule or edit task"
              onClick={() => setOpenMenuId((cur) => (cur === task.id ? null : task.id))}
            >
              <MoreHorizontal size={16} />
            </button>

            {openMenuId === task.id && (
              <div className="menu-popover" onMouseLeave={() => setOpenMenuId(null)}>
                {task.scheduled_date !== today && (
                  <button
                    type="button"
                    className="menu-item"
                    onClick={() => {
                      onUpdatePersonalTask(task.id, { scheduled_date: today });
                      setOpenMenuId(null);
                    }}
                  >
                    <Sun size={14} /> Move to Today
                  </button>
                )}
                {task.scheduled_date !== tomorrow && (
                  <button
                    type="button"
                    className="menu-item"
                    onClick={() => {
                      onUpdatePersonalTask(task.id, { scheduled_date: tomorrow });
                      setOpenMenuId(null);
                    }}
                  >
                    <Calendar size={14} /> Move to Tomorrow
                  </button>
                )}
                <button
                  type="button"
                  className="menu-item"
                  onClick={() => {
                    onUpdatePersonalTask(task.id, { scheduled_date: nextWeek });
                    setOpenMenuId(null);
                  }}
                >
                  <Calendar size={14} /> Move to Next Week
                </button>
                <button
                  type="button"
                  className="menu-item"
                  onClick={() => {
                    setEditingPersonal(task);
                    setOpenMenuId(null);
                  }}
                >
                  <Pencil size={14} /> Edit &amp; Pick Date
                </button>
                <button
                  type="button"
                  className="menu-item danger"
                  onClick={() => {
                    onDeletePersonalTask(task.id);
                    setOpenMenuId(null);
                  }}
                >
                  <Trash2 size={14} /> Delete
                </button>
              </div>
            )}
          </div>
        </div>
      </div>
    );
  };

  const renderProjectRow = (task: SyncTask) => {
    const project = projectMap.get(task.project_id);
    const isDone = task.status === 'done';
    const isCarryover = !isDone && Boolean(task.today_date && task.today_date < today);
    const code = project?.key ? `${project.key}-${task.number}` : `#${task.number}`;

    return (
      <div key={task.id} className={`task-row ${isDone ? 'done' : ''}`}>
        <button
          type="button"
          className={`check-circle ${isDone ? 'checked' : ''}`}
          aria-label={isDone ? 'Mark project task incomplete' : 'Mark project task done'}
          onClick={() => onToggleProjectTaskDone(task.id)}
        >
          {isDone && <Check size={12} strokeWidth={3} />}
        </button>

        <div className="task-row-body" onClick={() => onOpenProjectTask(task)}>
          <div className="task-row-title">{task.title}</div>
          <div className="task-row-meta">
            <span className="label-pill">
              {project?.icon || '📁'} {project?.name ?? 'Project'} · {code}
            </span>
            {isCarryover && <span className="badge badge-warn">From yesterday</span>}
            {task.priority !== 'none' && (
              <span className="label-pill">
                <span className={`priority-dot priority-${task.priority}`} />
                {task.priority}
              </span>
            )}
          </div>
        </div>

        {!isDone && (
          <div className="task-row-actions">
            <button
              type="button"
              className="icon-btn"
              title="Remove from Today"
              onClick={() => onSetProjectTaskToday(task.id, null)}
            >
              <X size={15} />
            </button>
          </div>
        )}
      </div>
    );
  };

  const candidateProjectTasks = useMemo(
    () =>
      snapshot.tasks.filter(
        (t) =>
          t.archived_at === null &&
          t.status !== 'done' &&
          (!t.today_date || t.today_date > today),
      ),
    [snapshot.tasks, today],
  );

  return (
    <div className="page-scroll">
      <div className="page-container">
        <div className="page-header">
          <div>
            <h1 className="page-title">Today &amp; My Tasks</h1>
            <p className="page-sub">
              {new Date().toLocaleDateString(undefined, {
                weekday: 'long',
                month: 'long',
                day: 'numeric',
              })}
            </p>
          </div>

          <div className="tabs" role="tablist" aria-label="Schedule view">
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'today'}
              className={`tab-btn ${tab === 'today' ? 'active' : ''}`}
              onClick={() => handleTabSwitch('today')}
            >
              Today <span className="badge">{todayTotalCount}</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'tomorrow'}
              className={`tab-btn ${tab === 'tomorrow' ? 'active' : ''}`}
              onClick={() => handleTabSwitch('tomorrow')}
            >
              Tomorrow <span className="badge">{buckets.tomorrowOpen.length}</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'upcoming'}
              className={`tab-btn ${tab === 'upcoming' ? 'active' : ''}`}
              onClick={() => handleTabSwitch('upcoming')}
            >
              Upcoming <span className="badge">{buckets.upcomingCount}</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'routines'}
              className={`tab-btn ${tab === 'routines' ? 'active' : ''}`}
              onClick={() => handleTabSwitch('routines')}
            >
              <Repeat size={13} /> Routines <span className="badge">{routines.filter((r) => r.enabled).length}</span>
            </button>
            <button
              type="button"
              className="btn btn-sm"
              onClick={() => setShowCategoriesModal(true)}
              title="Manage Today categories"
            >
              <Tag size={13} /> Categories
            </button>
          </div>
        </div>

        {/* Inline Quick-Add Bar */}
        {tab !== 'routines' && (
          <form className="quick-add-card" onSubmit={handleQuickAdd}>
          <div className="quick-add-row">
            <input
              type="text"
              className="quick-add-input"
              placeholder="Add a personal task (no project needed)…"
              value={quickTitle}
              onChange={(e) => setQuickTitle(e.target.value)}
            />
            <button type="submit" className="btn btn-primary" disabled={!quickTitle.trim()}>
              <Plus size={15} /> Add
            </button>
          </div>

          <div className="quick-add-controls">
            <button
              type="button"
              className={`chip-btn ${quickDate === today ? 'active' : ''}`}
              onClick={() => {
                setQuickDate(today);
                setShowDatePicker(false);
              }}
            >
              Today
            </button>
            <button
              type="button"
              className={`chip-btn ${quickDate === tomorrow ? 'active' : ''}`}
              onClick={() => {
                setQuickDate(tomorrow);
                setShowDatePicker(false);
              }}
            >
              Tomorrow
            </button>
            <button
              type="button"
              className={`chip-btn ${quickDate === nextWeek ? 'active' : ''}`}
              onClick={() => {
                setQuickDate(nextWeek);
                setShowDatePicker(false);
              }}
            >
              +1 wk
            </button>
            <button
              type="button"
              className={`chip-btn ${
                quickDate !== today && quickDate !== tomorrow && quickDate !== nextWeek ? 'active' : ''
              }`}
              onClick={() => setShowDatePicker((v) => !v)}
            >
              <Calendar size={12} />
              {quickDate !== today && quickDate !== tomorrow && quickDate !== nextWeek
                ? formatFriendlyDate(quickDate, today)
                : 'Pick date'}
            </button>

            {showDatePicker && (
              <input
                type="date"
                className="input"
                style={{ padding: '3px 8px', fontSize: 12 }}
                value={quickDate}
                onChange={(e) => setQuickDate(e.target.value || today)}
              />
            )}

            {categories.length > 0 && (
              <select
                className="select"
                style={{ padding: '4px 8px', fontSize: 12 }}
                value={quickCategoryId}
                aria-label="Category"
                onChange={(e) => setQuickCategoryId(e.target.value)}
              >
                <option value="">No category</option>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            )}

            <select
              className="select"
              style={{ padding: '4px 8px', fontSize: 12, marginLeft: categories.length > 0 ? 0 : 'auto' }}
              value={quickPriority}
              aria-label="Priority"
              onChange={(e) => setQuickPriority(e.target.value as Priority)}
            >
              {PRIORITIES.map((p) => (
                <option key={p.value} value={p.value}>
                  {p.label}
                </option>
              ))}
            </select>
          </div>
        </form>
        )}

        {/* Category Filter Bar */}
        {tab !== 'routines' && categories.length > 0 && (
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginBottom: 14 }}>
            <button
              type="button"
              className={`chip-btn ${categoryFilter === null ? 'active' : ''}`}
              onClick={() => setCategoryFilter(null)}
            >
              All
            </button>
            {categories.map((c) => (
              <button
                key={c.id}
                type="button"
                className={`chip-btn ${categoryFilter === c.id ? 'active' : ''}`}
                onClick={() => setCategoryFilter((cur) => (cur === c.id ? null : c.id))}
              >
                <span
                  style={{
                    width: 7,
                    height: 7,
                    borderRadius: '50%',
                    background: categoryColorHex(c.color),
                    display: 'inline-block',
                  }}
                />
                {c.name}
              </button>
            ))}
          </div>
        )}

        {/* TODAY TAB */}
        {tab === 'today' && (
          <>
            <div className="section-block">
              <div className="section-header">
                <div className="section-title">
                  My Tasks <span className="badge">{buckets.todayOpen.length}</span>
                </div>
              </div>
              {buckets.todayOpen.length === 0 ? (
                <div className="empty-state">
                  No personal tasks for today. Add one above or pull a task from a project.
                </div>
              ) : (
                <div className="task-list">{buckets.todayOpen.map(renderPersonalRow)}</div>
              )}
            </div>

            <div className="section-block">
              <div className="section-header">
                <div className="section-title">
                  From Projects <span className="badge">{projectToday.open.length}</span>
                </div>
                <button
                  type="button"
                  className="btn btn-sm"
                  onClick={() => setShowProjectPicker(true)}
                >
                  <FolderPlus size={14} /> Add from projects
                </button>
              </div>
              {projectToday.open.length === 0 ? (
                <div className="empty-state">
                  No project tasks scheduled for today yet.
                </div>
              ) : (
                <div className="task-list">{projectToday.open.map(renderProjectRow)}</div>
              )}
            </div>

            {completedTotalCount > 0 && (
              <div className="section-block">
                <button
                  type="button"
                  className="btn btn-ghost btn-sm"
                  style={{ paddingLeft: 2, marginBottom: 8 }}
                  onClick={() => setCompletedOpen((v) => !v)}
                >
                  {completedOpen ? <ChevronDown size={15} /> : <ChevronRight size={15} />}
                  Completed today ({completedTotalCount})
                </button>
                {completedOpen && (
                  <div className="task-list">
                    {buckets.completedToday.map(renderPersonalRow)}
                    {projectToday.completedToday.map(renderProjectRow)}
                  </div>
                )}
              </div>
            )}
          </>
        )}

        {/* TOMORROW TAB */}
        {tab === 'tomorrow' && (
          <div className="section-block">
            <div className="section-header">
              <div className="section-title">
                Tomorrow · {formatFriendlyDate(tomorrow, today)}{' '}
                <span className="badge">{buckets.tomorrowOpen.length}</span>
              </div>
            </div>
            {buckets.tomorrowOpen.length === 0 ? (
              <div className="empty-state">
                Nothing scheduled for tomorrow. Tasks scheduled for tomorrow automatically surface in Today when the day arrives.
              </div>
            ) : (
              <div className="task-list">{buckets.tomorrowOpen.map(renderPersonalRow)}</div>
            )}
          </div>
        )}

        {/* UPCOMING TAB */}
        {tab === 'upcoming' && (
          <div className="section-block">
            {buckets.upcomingGroups.length === 0 ? (
              <div className="empty-state">
                No upcoming tasks beyond tomorrow. Use &ldquo;+1 wk&rdquo; or &ldquo;Pick date&rdquo; above to schedule ahead.
              </div>
            ) : (
              buckets.upcomingGroups.map((group) => (
                <div key={group.date} className="section-block">
                  <div className="section-header">
                    <div className="section-title">
                      {formatFriendlyDate(group.date, today)}{' '}
                      <span className="badge">{group.tasks.length}</span>
                    </div>
                  </div>
                  <div className="task-list">{group.tasks.map(renderPersonalRow)}</div>
                </div>
              ))
            )}
          </div>
        )}

        {/* ROUTINES TAB */}
        {tab === 'routines' && (
          <div className="section-block">
            <div className="section-header">
              <div className="section-title">
                Routines <span className="badge">{routines.length}</span>
              </div>
              <button
                type="button"
                className="btn btn-primary btn-sm"
                onClick={() => setEditingRoutine('new')}
              >
                <Plus size={14} /> New Routine
              </button>
            </div>
            {routines.length === 0 ? (
              <div className="empty-state">
                No routines yet. Create weekly, monthly, or yearly routines to automatically add Today tasks on their scheduled days.
              </div>
            ) : (
              <div className="task-list">
                {routines.map((r) => {
                  const cat = r.category_id ? categoryMap.get(r.category_id) : undefined;
                  const weekdayNames = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
                  const scheduleLabel =
                    r.frequency === 'weekly'
                      ? `Weekly · ${r.days_of_week.map((d) => weekdayNames[d - 1] ?? d).join(', ')}`
                      : r.frequency === 'monthly'
                        ? `Monthly · Day ${r.day_of_month ?? 1}`
                        : `Yearly · ${r.yearly_dates.join(', ')}`;
                  return (
                    <div key={r.id} className={`task-row ${r.enabled ? '' : 'done'}`}>
                      <input
                        type="checkbox"
                        checked={r.enabled}
                        aria-label={`Toggle ${r.title}`}
                        onChange={() => onUpdateRoutine(r.id, { enabled: !r.enabled })}
                      />
                      <div
                        className="task-row-body"
                        onClick={() => setEditingRoutine(r)}
                        role="button"
                        tabIndex={0}
                      >
                        <div className="task-row-title">{r.title}</div>
                        <div className="task-row-meta">
                          <span>{scheduleLabel}</span>
                          {cat && (
                            <span className="label-pill" style={{ borderColor: categoryColorHex(cat.color) }}>
                              <span
                                style={{
                                  width: 7,
                                  height: 7,
                                  borderRadius: '50%',
                                  background: categoryColorHex(cat.color),
                                  display: 'inline-block',
                                }}
                              />
                              {cat.name}
                            </span>
                          )}
                          {r.last_generated_date && (
                            <span>Last added {formatFriendlyDate(r.last_generated_date, today)}</span>
                          )}
                        </div>
                      </div>
                      <div className="task-row-actions">
                        <button
                          type="button"
                          className="icon-btn"
                          aria-label="Edit routine"
                          onClick={() => setEditingRoutine(r)}
                        >
                          <Pencil size={14} />
                        </button>
                        <button
                          type="button"
                          className="icon-btn"
                          aria-label="Delete routine"
                          onClick={() => onDeleteRoutine(r.id)}
                        >
                          <Trash2 size={14} />
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        )}
      </div>

      {/* Edit Personal Task Modal */}
      {editingPersonal && (
        <EditPersonalTaskModal
          task={editingPersonal}
          categories={categories}
          onClose={() => setEditingPersonal(null)}
          onSave={(patch) => {
            onUpdatePersonalTask(editingPersonal.id, patch);
            setEditingPersonal(null);
          }}
          onDelete={() => {
            onDeletePersonalTask(editingPersonal.id);
            setEditingPersonal(null);
          }}
        />
      )}

      {/* Categories Manager Modal */}
      {showCategoriesModal && (
        <CategoriesModal
          categories={categories}
          onClose={() => setShowCategoriesModal(false)}
          onAdd={onAddCategory}
          onUpdate={onUpdateCategory}
          onDelete={onDeleteCategory}
        />
      )}

      {/* Routine Editor Modal */}
      {editingRoutine && (
        <RoutineEditorModal
          routine={editingRoutine === 'new' ? null : editingRoutine}
          categories={categories}
          onClose={() => setEditingRoutine(null)}
          onSave={(input) => {
            if (editingRoutine === 'new') {
              onAddRoutine(input);
            } else {
              onUpdateRoutine(editingRoutine.id, input);
            }
            setEditingRoutine(null);
          }}
        />
      )}

      {/* Add From Projects Picker Modal */}
      {showProjectPicker && (
        <div className="modal-backdrop" onClick={() => setShowProjectPicker(false)}>
          <div className="modal-panel" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h2 className="modal-title">Add project task to Today</h2>
              <button type="button" className="icon-btn" onClick={() => setShowProjectPicker(false)}>
                <X size={16} />
              </button>
            </div>
            <div className="modal-body">
              {candidateProjectTasks.length === 0 ? (
                <div className="empty-state">
                  All open project tasks are already in Today (or create a project task first).
                </div>
              ) : (
                <div className="task-list">
                  {candidateProjectTasks.map((t) => {
                    const project = projectMap.get(t.project_id);
                    const code = project?.key ? `${project.key}-${t.number}` : `#${t.number}`;
                    return (
                      <div key={t.id} className="task-row">
                        <div className="task-row-body">
                          <div className="task-row-title">{t.title}</div>
                          <div className="task-row-meta">
                            <span className="label-pill">
                              {project?.icon || '📁'} {project?.name ?? 'Project'} · {code}
                            </span>
                            <span className="badge">{t.status}</span>
                          </div>
                        </div>
                        <button
                          type="button"
                          className="btn btn-primary btn-sm"
                          onClick={() => onSetProjectTaskToday(t.id, today)}
                        >
                          <Sun size={13} /> Add
                        </button>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function EditPersonalTaskModal({
  task,
  categories,
  onClose,
  onSave,
  onDelete,
}: {
  task: SyncPersonalTask;
  categories: SyncTodayCategory[];
  onClose: () => void;
  onSave: (patch: Pick<SyncPersonalTask, 'title' | 'notes' | 'scheduled_date' | 'priority' | 'category_id'>) => void;
  onDelete: () => void;
}) {
  const [title, setTitle] = useState(task.title);
  const [notes, setNotes] = useState(task.notes);
  const [scheduledDate, setScheduledDate] = useState(task.scheduled_date);
  const [priority, setPriority] = useState<Priority>(task.priority);
  const [categoryId, setCategoryId] = useState<string>(task.category_id ?? '');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    onSave({
      title: title.trim(),
      notes,
      scheduled_date: scheduledDate || todayISO(),
      priority,
      category_id: categoryId || null,
    });
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form className="modal-panel" onClick={(e) => e.stopPropagation()} onSubmit={handleSubmit}>
        <div className="modal-header">
          <h2 className="modal-title">Edit Personal Task</h2>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>
        <div className="modal-body">
          <div className="field-group">
            <label className="field-label">Title</label>
            <input
              type="text"
              className="input"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              autoFocus
            />
          </div>
          <div className="grid-2">
            <div className="field-group">
              <label className="field-label">Scheduled date</label>
              <input
                type="date"
                className="input"
                value={scheduledDate}
                onChange={(e) => setScheduledDate(e.target.value)}
              />
            </div>
            <div className="field-group">
              <label className="field-label">Priority</label>
              <select
                className="select"
                value={priority}
                onChange={(e) => setPriority(e.target.value as Priority)}
              >
                {PRIORITIES.map((p) => (
                  <option key={p.value} value={p.value}>
                    {p.label}
                  </option>
                ))}
              </select>
            </div>
          </div>
          {categories.length > 0 && (
            <div className="field-group">
              <label className="field-label">Category</label>
              <select
                className="select"
                value={categoryId}
                onChange={(e) => setCategoryId(e.target.value)}
              >
                <option value="">No category</option>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            </div>
          )}
          <div className="field-group">
            <label className="field-label">Notes</label>
            <textarea
              className="textarea"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Optional notes…"
            />
          </div>
        </div>
        <div className="modal-footer" style={{ justifyContent: 'space-between' }}>
          <button type="button" className="btn btn-danger" onClick={onDelete}>
            <Trash2 size={14} /> Delete
          </button>
          <div style={{ display: 'flex', gap: 8 }}>
            <button type="button" className="btn" onClick={onClose}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={!title.trim()}>
              Save Changes
            </button>
          </div>
        </div>
      </form>
    </div>
  );
}

function CategoriesModal({
  categories,
  onClose,
  onAdd,
  onUpdate,
  onDelete,
}: {
  categories: SyncTodayCategory[];
  onClose: () => void;
  onAdd: (name: string, color: string) => void;
  onUpdate: (id: string, patch: Partial<Pick<SyncTodayCategory, 'name' | 'color'>>) => void;
  onDelete: (id: string) => void;
}) {
  const [newName, setNewName] = useState('');
  const [newColor, setNewColor] = useState('blue');

  const handleAdd = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newName.trim()) return;
    onAdd(newName.trim(), newColor);
    setNewName('');
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-panel" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2 className="modal-title">Today Categories</h2>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>
        <div className="modal-body">
          <form onSubmit={handleAdd} style={{ display: 'flex', gap: 8, marginBottom: 14 }}>
            <input
              type="text"
              className="input"
              placeholder="New category name…"
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              style={{ flex: 1 }}
            />
            <select
              className="select"
              value={newColor}
              onChange={(e) => setNewColor(e.target.value)}
              aria-label="Category color"
            >
              {CATEGORY_COLORS.map((c) => (
                <option key={c.value} value={c.value}>
                  {c.value}
                </option>
              ))}
            </select>
            <button type="submit" className="btn btn-primary" disabled={!newName.trim()}>
              Add
            </button>
          </form>

          {categories.length === 0 ? (
            <div className="empty-state">
              No categories yet. Add categories like Work, Health, or Finance.
            </div>
          ) : (
            <div className="task-list">
              {categories.map((c) => (
                <div key={c.id} className="task-row">
                  <span
                    style={{
                      width: 10,
                      height: 10,
                      borderRadius: '50%',
                      background: categoryColorHex(c.color),
                      flexShrink: 0,
                    }}
                  />
                  <input
                    type="text"
                    className="input"
                    style={{ flex: 1, padding: '4px 8px' }}
                    defaultValue={c.name}
                    onBlur={(e) => {
                      const val = e.target.value.trim();
                      if (val && val !== c.name) onUpdate(c.id, { name: val });
                    }}
                  />
                  <select
                    className="select"
                    style={{ padding: '4px 8px', fontSize: 12 }}
                    value={c.color}
                    onChange={(e) => onUpdate(c.id, { color: e.target.value })}
                  >
                    {CATEGORY_COLORS.map((col) => (
                      <option key={col.value} value={col.value}>
                        {col.value}
                      </option>
                    ))}
                  </select>
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label={`Delete ${c.name}`}
                    onClick={() => onDelete(c.id)}
                  >
                    <Trash2 size={14} />
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
        <div className="modal-footer">
          <button type="button" className="btn btn-primary" onClick={onClose}>
            Done
          </button>
        </div>
      </div>
    </div>
  );
}

function RoutineEditorModal({
  routine,
  categories,
  onClose,
  onSave,
}: {
  routine: SyncRoutine | null;
  categories: SyncTodayCategory[];
  onClose: () => void;
  onSave: (input: {
    title: string;
    notes: string;
    priority: Priority;
    category_id: string | null;
    frequency: RoutineFrequency;
    days_of_week: number[];
    day_of_month: number | null;
    yearly_dates: string[];
    enabled: boolean;
  }) => void;
}) {
  const [title, setTitle] = useState(routine?.title ?? '');
  const [notes, setNotes] = useState(routine?.notes ?? '');
  const [priority, setPriority] = useState<Priority>(routine?.priority ?? 'none');
  const [categoryId, setCategoryId] = useState<string>(routine?.category_id ?? '');
  const [frequency, setFrequency] = useState<RoutineFrequency>(routine?.frequency ?? 'weekly');
  const [daysOfWeek, setDaysOfWeek] = useState<number[]>(routine?.days_of_week ?? [1]);
  const [dayOfMonth, setDayOfMonth] = useState<number>(routine?.day_of_month ?? 1);
  const [yearlyDates, setYearlyDates] = useState<string[]>(routine?.yearly_dates ?? []);
  const [newYearlyMonth, setNewYearlyMonth] = useState(1);
  const [newYearlyDay, setNewYearlyDay] = useState(1);
  const [enabled, setEnabled] = useState(routine?.enabled ?? true);

  const weekdayLabels = [
    { d: 1, label: 'Mon' },
    { d: 2, label: 'Tue' },
    { d: 3, label: 'Wed' },
    { d: 4, label: 'Thu' },
    { d: 5, label: 'Fri' },
    { d: 6, label: 'Sat' },
    { d: 7, label: 'Sun' },
  ];

  const isValid =
    Boolean(title.trim()) &&
    (frequency === 'weekly'
      ? daysOfWeek.length > 0
      : frequency === 'monthly'
        ? dayOfMonth >= 1 && dayOfMonth <= 31
        : yearlyDates.length > 0);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValid) return;
    onSave({
      title: title.trim(),
      notes,
      priority,
      category_id: categoryId || null,
      frequency,
      days_of_week: [...daysOfWeek].sort((a, b) => a - b),
      day_of_month: frequency === 'monthly' ? dayOfMonth : null,
      yearly_dates: [...yearlyDates].sort(),
      enabled,
    });
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form className="modal-panel" onClick={(e) => e.stopPropagation()} onSubmit={handleSubmit}>
        <div className="modal-header">
          <h2 className="modal-title">{routine ? 'Edit Routine' : 'New Routine'}</h2>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>
        <div className="modal-body">
          <div className="field-group">
            <label className="field-label">Title</label>
            <input
              type="text"
              className="input"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="e.g., Morning workout, Pay rent"
              autoFocus
            />
          </div>

          <div className="grid-2">
            <div className="field-group">
              <label className="field-label">Frequency</label>
              <select
                className="select"
                value={frequency}
                onChange={(e) => setFrequency(e.target.value as RoutineFrequency)}
              >
                <option value="weekly">Weekly</option>
                <option value="monthly">Monthly</option>
                <option value="yearly">Yearly</option>
              </select>
            </div>
            <div className="field-group">
              <label className="field-label">Priority</label>
              <select
                className="select"
                value={priority}
                onChange={(e) => setPriority(e.target.value as Priority)}
              >
                {PRIORITIES.map((p) => (
                  <option key={p.value} value={p.value}>
                    {p.label}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {categories.length > 0 && (
            <div className="field-group">
              <label className="field-label">Category</label>
              <select
                className="select"
                value={categoryId}
                onChange={(e) => setCategoryId(e.target.value)}
              >
                <option value="">No category</option>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            </div>
          )}

          {frequency === 'weekly' && (
            <div className="field-group">
              <label className="field-label">Days of the week</label>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                {weekdayLabels.map(({ d, label }) => {
                  const active = daysOfWeek.includes(d);
                  return (
                    <button
                      key={d}
                      type="button"
                      className={`chip-btn ${active ? 'active' : ''}`}
                      onClick={() =>
                        setDaysOfWeek((cur) => (cur.includes(d) ? cur.filter((x) => x !== d) : [...cur, d]))
                      }
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          {frequency === 'monthly' && (
            <div className="field-group">
              <label className="field-label">Day of month (1-31)</label>
              <input
                type="number"
                className="input"
                min={1}
                max={31}
                value={dayOfMonth}
                onChange={(e) => setDayOfMonth(Math.max(1, Math.min(31, Number(e.target.value) || 1)))}
              />
            </div>
          )}

          {frequency === 'yearly' && (
            <div className="field-group">
              <label className="field-label">Dates of the year (MM-DD)</label>
              <div style={{ display: 'flex', gap: 8, marginBottom: 8 }}>
                <select
                  className="select"
                  value={newYearlyMonth}
                  onChange={(e) => setNewYearlyMonth(Number(e.target.value))}
                >
                  {Array.from({ length: 12 }, (_, i) => i + 1).map((m) => (
                    <option key={m} value={m}>
                      {new Date(2024, m - 1, 1).toLocaleString(undefined, { month: 'short' })}
                    </option>
                  ))}
                </select>
                <select
                  className="select"
                  value={newYearlyDay}
                  onChange={(e) => setNewYearlyDay(Number(e.target.value))}
                >
                  {Array.from({ length: 31 }, (_, i) => i + 1).map((d) => (
                    <option key={d} value={d}>
                      {d}
                    </option>
                  ))}
                </select>
                <button
                  type="button"
                  className="btn btn-sm"
                  onClick={() => {
                    const mmdd = `${String(newYearlyMonth).padStart(2, '0')}-${String(newYearlyDay).padStart(2, '0')}`;
                    if (!yearlyDates.includes(mmdd)) {
                      setYearlyDates((cur) => [...cur, mmdd].sort());
                    }
                  }}
                >
                  Add Date
                </button>
              </div>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                {yearlyDates.map((mmdd) => (
                  <button
                    key={mmdd}
                    type="button"
                    className="chip-btn active"
                    onClick={() => setYearlyDates((cur) => cur.filter((x) => x !== mmdd))}
                  >
                    {mmdd} <X size={11} />
                  </button>
                ))}
              </div>
            </div>
          )}

          <div className="field-group">
            <label style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 13 }}>
              <input type="checkbox" checked={enabled} onChange={(e) => setEnabled(e.target.checked)} />
              Enabled
            </label>
          </div>

          <div className="field-group">
            <label className="field-label">Notes (optional)</label>
            <textarea
              className="textarea"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Optional notes…"
            />
          </div>
        </div>
        <div className="modal-footer">
          <button type="button" className="btn" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary" disabled={!isValid}>
            {routine ? 'Save Routine' : 'Create Routine'}
          </button>
        </div>
      </form>
    </div>
  );
}
