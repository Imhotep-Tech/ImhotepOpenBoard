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
  Sun,
  Trash2,
  X,
} from 'lucide-react';
import { formatFriendlyDate, nextWeekISO, todayISO, tomorrowISO } from '../dates';
import { getTodayProjectTasks, partitionPersonalTasks } from '../store';
import type { Priority, SyncPersonalTask, SyncProject, SyncSnapshot, SyncTask } from '../types';

type TodayTab = 'today' | 'tomorrow' | 'upcoming';

interface TodayViewProps {
  snapshot: SyncSnapshot;
  onAddPersonalTask: (input: { title: string; scheduled_date: string; priority: Priority }) => void;
  onUpdatePersonalTask: (
    id: string,
    patch: Partial<Pick<SyncPersonalTask, 'title' | 'notes' | 'scheduled_date' | 'priority'>>,
  ) => void;
  onTogglePersonalTask: (id: string) => void;
  onDeletePersonalTask: (id: string) => void;
  onToggleProjectTaskDone: (taskId: string) => void;
  onSetProjectTaskToday: (taskId: string, todayDate: string | null) => void;
  onOpenProjectTask: (task: SyncTask) => void;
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
}: TodayViewProps) {
  const today = todayISO();
  const tomorrow = tomorrowISO();
  const nextWeek = nextWeekISO();

  const [tab, setTab] = useState<TodayTab>('today');
  const [quickTitle, setQuickTitle] = useState('');
  const [quickDate, setQuickDate] = useState<string>(today);
  const [quickPriority, setQuickPriority] = useState<Priority>('none');
  const [showDatePicker, setShowDatePicker] = useState(false);

  const [openMenuId, setOpenMenuId] = useState<string | null>(null);
  const [editingPersonal, setEditingPersonal] = useState<SyncPersonalTask | null>(null);
  const [showProjectPicker, setShowProjectPicker] = useState(false);
  const [completedOpen, setCompletedOpen] = useState(false);

  const buckets = useMemo(
    () => partitionPersonalTasks(snapshot.personal_tasks, today, tomorrow),
    [snapshot.personal_tasks, today, tomorrow],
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
          </div>
        </div>

        {/* Inline Quick-Add Bar */}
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

            <select
              className="select"
              style={{ padding: '4px 8px', fontSize: 12, marginLeft: 'auto' }}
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
      </div>

      {/* Edit Personal Task Modal */}
      {editingPersonal && (
        <EditPersonalTaskModal
          task={editingPersonal}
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
  onClose,
  onSave,
  onDelete,
}: {
  task: SyncPersonalTask;
  onClose: () => void;
  onSave: (patch: Pick<SyncPersonalTask, 'title' | 'notes' | 'scheduled_date' | 'priority'>) => void;
  onDelete: () => void;
}) {
  const [title, setTitle] = useState(task.title);
  const [notes, setNotes] = useState(task.notes);
  const [scheduledDate, setScheduledDate] = useState(task.scheduled_date);
  const [priority, setPriority] = useState<Priority>(task.priority);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    onSave({
      title: title.trim(),
      notes,
      scheduled_date: scheduledDate || todayISO(),
      priority,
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
