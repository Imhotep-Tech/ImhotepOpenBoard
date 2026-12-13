import { useMemo, useState } from 'react';
import {
  Check,
  Columns3,
  List,
  Plus,
  Sun,
  Tag,
  Layers,
  Calendar,
} from 'lucide-react';
import { formatFriendlyDate, todayISO } from '../dates';
import type {
  SyncLabel,
  SyncLane,
  SyncModule,
  SyncProject,
  SyncSnapshot,
  SyncTask,
} from '../types';

type ViewMode = 'board' | 'list';

interface ProjectViewProps {
  project: SyncProject;
  snapshot: SyncSnapshot;
  onCreateTask: (input: { project_id: string; title: string; lane_id?: string }) => void;
  onMoveTaskLane: (taskId: string, laneId: string) => void;
  onToggleTaskToday: (taskId: string, todayDate: string | null) => void;
  onToggleTaskDone: (taskId: string) => void;
  onOpenTask: (task: SyncTask) => void;
  onAddLabel: (projectId: string, name: string, color: string) => void;
  onAddModule: (projectId: string, name: string) => void;
}

const LABEL_COLORS = ['#EAB308', '#38BDF8', '#4ADE80', '#F97316', '#A78BFA', '#F43F5E'];

export function ProjectView({
  project,
  snapshot,
  onCreateTask,
  onMoveTaskLane,
  onToggleTaskToday,
  onToggleTaskDone,
  onOpenTask,
  onAddLabel,
  onAddModule,
}: ProjectViewProps) {
  const today = todayISO();
  const [mode, setMode] = useState<ViewMode>('board');
  const [filterLabelId, setFilterLabelId] = useState<string>('all');
  const [filterModuleId, setFilterModuleId] = useState<string>('all');
  const [showArchived, setShowArchived] = useState(false);

  const [newTaskTitle, setNewTaskTitle] = useState('');
  const [newTaskLaneId, setNewTaskLaneId] = useState<string>('');
  const [dragTaskId, setDragTaskId] = useState<string | null>(null);
  const [dragOverLaneId, setDragOverLaneId] = useState<string | null>(null);

  const [addingLabel, setAddingLabel] = useState(false);
  const [labelName, setLabelName] = useState('');
  const [addingModule, setAddingModule] = useState(false);
  const [moduleName, setModuleName] = useState('');

  const lanes = useMemo<SyncLane[]>(
    () =>
      snapshot.lanes
        .filter((l) => l.project_id === project.id)
        .sort((a, b) => a.sort_order - b.sort_order),
    [snapshot.lanes, project.id],
  );

  const labels = useMemo<SyncLabel[]>(
    () =>
      snapshot.labels
        .filter((l) => l.project_id === project.id)
        .sort((a, b) => a.sort_order - b.sort_order),
    [snapshot.labels, project.id],
  );

  const modules = useMemo<SyncModule[]>(
    () =>
      snapshot.modules
        .filter((m) => m.project_id === project.id)
        .sort((a, b) => a.sort_order - b.sort_order),
    [snapshot.modules, project.id],
  );

  const labelById = useMemo(() => new Map(labels.map((l) => [l.id, l])), [labels]);
  const moduleById = useMemo(() => new Map(modules.map((m) => [m.id, m])), [modules]);

  const tasks = useMemo(() => {
    return snapshot.tasks
      .filter((t) => {
        if (t.project_id !== project.id) return false;
        if (!showArchived && t.archived_at !== null) return false;
        if (filterLabelId !== 'all' && !t.label_ids.includes(filterLabelId)) return false;
        if (filterModuleId !== 'all' && t.module_id !== filterModuleId) return false;
        return true;
      })
      .sort((a, b) => a.sort_order - b.sort_order || a.created_at - b.created_at);
  }, [snapshot.tasks, project.id, showArchived, filterLabelId, filterModuleId]);

  const handleQuickAddTask = (e: React.FormEvent) => {
    e.preventDefault();
    const title = newTaskTitle.trim();
    if (!title) return;
    onCreateTask({
      project_id: project.id,
      title,
      lane_id: newTaskLaneId || lanes.find((l) => l.status === 'todo')?.id || lanes[0]?.id,
    });
    setNewTaskTitle('');
  };

  const handleCreateLabel = (e: React.FormEvent) => {
    e.preventDefault();
    if (!labelName.trim()) return;
    const color = LABEL_COLORS[labels.length % LABEL_COLORS.length];
    onAddLabel(project.id, labelName.trim(), color);
    setLabelName('');
    setAddingLabel(false);
  };

  const handleCreateModule = (e: React.FormEvent) => {
    e.preventDefault();
    if (!moduleName.trim()) return;
    onAddModule(project.id, moduleName.trim());
    setModuleName('');
    setAddingModule(false);
  };

  return (
    <div className="page-container-wide">
      {/* Header */}
      <div style={{ padding: '20px 24px 12px' }}>
        <div className="page-header" style={{ marginBottom: 14 }}>
          <div className="page-title-group">
            <span style={{ fontSize: 24 }}>{project.icon || '📁'}</span>
            <div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <h1 className="page-title">{project.name}</h1>
                {project.key && <span className="badge badge-accent">{project.key}</span>}
              </div>
              {project.notes && <p className="page-sub">{project.notes}</p>}
            </div>
          </div>

          <div className="tabs">
            <button
              type="button"
              className={`tab-btn ${mode === 'board' ? 'active' : ''}`}
              onClick={() => setMode('board')}
            >
              <Columns3 size={14} /> Board
            </button>
            <button
              type="button"
              className={`tab-btn ${mode === 'list' ? 'active' : ''}`}
              onClick={() => setMode('list')}
            >
              <List size={14} /> List
            </button>
          </div>
        </div>

        {/* Quick-Add Project Task */}
        <form className="quick-add-row" onSubmit={handleQuickAddTask}>
          <input
            type="text"
            className="quick-add-input"
            placeholder={`Add task to ${project.name}…`}
            value={newTaskTitle}
            onChange={(e) => setNewTaskTitle(e.target.value)}
          />
          <select
            className="select"
            value={newTaskLaneId || lanes.find((l) => l.status === 'todo')?.id || lanes[0]?.id || ''}
            onChange={(e) => setNewTaskLaneId(e.target.value)}
            aria-label="Target lane"
          >
            {lanes.map((lane) => (
              <option key={lane.id} value={lane.id}>
                {lane.name}
              </option>
            ))}
          </select>
          <button type="submit" className="btn btn-primary" disabled={!newTaskTitle.trim()}>
            <Plus size={15} /> Add Task
          </button>
        </form>
      </div>

      {/* Filters Toolbar */}
      <div className="project-toolbar">
        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          <Tag size={13} color="var(--text-dim)" />
          <select
            className="select"
            style={{ padding: '4px 8px', fontSize: 12 }}
            value={filterLabelId}
            onChange={(e) => setFilterLabelId(e.target.value)}
            aria-label="Filter by label"
          >
            <option value="all">All Labels ({labels.length})</option>
            {labels.map((l) => (
              <option key={l.id} value={l.id}>
                {l.name}
              </option>
            ))}
          </select>
          {addingLabel ? (
            <form onSubmit={handleCreateLabel} style={{ display: 'flex', gap: 4 }}>
              <input
                type="text"
                className="input"
                style={{ padding: '3px 8px', fontSize: 12, width: 110 }}
                placeholder="Label name"
                value={labelName}
                onChange={(e) => setLabelName(e.target.value)}
                autoFocus
              />
              <button type="submit" className="btn btn-primary btn-sm">
                Save
              </button>
              <button type="button" className="btn btn-sm" onClick={() => setAddingLabel(false)}>
                ×
              </button>
            </form>
          ) : (
            <button type="button" className="chip-btn" onClick={() => setAddingLabel(true)}>
              + Label
            </button>
          )}
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          <Layers size={13} color="var(--text-dim)" />
          <select
            className="select"
            style={{ padding: '4px 8px', fontSize: 12 }}
            value={filterModuleId}
            onChange={(e) => setFilterModuleId(e.target.value)}
            aria-label="Filter by module"
          >
            <option value="all">All Modules ({modules.length})</option>
            {modules.map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
          {addingModule ? (
            <form onSubmit={handleCreateModule} style={{ display: 'flex', gap: 4 }}>
              <input
                type="text"
                className="input"
                style={{ padding: '3px 8px', fontSize: 12, width: 110 }}
                placeholder="Module name"
                value={moduleName}
                onChange={(e) => setModuleName(e.target.value)}
                autoFocus
              />
              <button type="submit" className="btn btn-primary btn-sm">
                Save
              </button>
              <button type="button" className="btn btn-sm" onClick={() => setAddingModule(false)}>
                ×
              </button>
            </form>
          ) : (
            <button type="button" className="chip-btn" onClick={() => setAddingModule(true)}>
              + Module
            </button>
          )}
        </div>

        <button
          type="button"
          className={`chip-btn ${showArchived ? 'active' : ''}`}
          style={{ marginLeft: 'auto' }}
          onClick={() => setShowArchived((v) => !v)}
        >
          {showArchived ? 'Showing Archived' : 'Show Archived'}
        </button>
      </div>

      {/* KANBAN BOARD */}
      {mode === 'board' ? (
        <div className="kanban-board">
          {lanes.map((lane) => {
            const laneTasks = tasks.filter((t) =>
              t.lane_id ? t.lane_id === lane.id : t.status === lane.status,
            );
            const isOver = dragOverLaneId === lane.id;

            return (
              <div
                key={lane.id}
                className={`kanban-column ${isOver ? 'drag-over' : ''}`}
                onDragOver={(e) => {
                  e.preventDefault();
                  setDragOverLaneId(lane.id);
                }}
                onDragLeave={() => {
                  if (dragOverLaneId === lane.id) setDragOverLaneId(null);
                }}
                onDrop={(e) => {
                  e.preventDefault();
                  const droppedId = e.dataTransfer.getData('text/plain') || dragTaskId;
                  if (droppedId) {
                    onMoveTaskLane(droppedId, lane.id);
                  }
                  setDragTaskId(null);
                  setDragOverLaneId(null);
                }}
              >
                <div className="kanban-column-header">
                  <span>{lane.name}</span>
                  <span className="badge">{laneTasks.length}</span>
                </div>

                <div className="kanban-column-cards">
                  {laneTasks.map((task) => {
                    const isToday = Boolean(task.today_date && task.today_date <= today);
                    const mod = task.module_id ? moduleById.get(task.module_id) : null;
                    const code = project.key ? `${project.key}-${task.number}` : `#${task.number}`;

                    return (
                      <div
                        key={task.id}
                        className="kanban-card"
                        draggable
                        onDragStart={(e) => {
                          setDragTaskId(task.id);
                          e.dataTransfer.setData('text/plain', task.id);
                        }}
                        onDragEnd={() => {
                          setDragTaskId(null);
                          setDragOverLaneId(null);
                        }}
                        onClick={() => onOpenTask(task)}
                      >
                        <div className="kanban-card-top">
                          <span>
                            {code} · {task.kind}
                          </span>
                          <button
                            type="button"
                            className="icon-btn"
                            style={{
                              width: 24,
                              height: 24,
                              color: isToday ? 'var(--accent)' : 'var(--text-dim)',
                            }}
                            title={isToday ? 'In Today (click to remove)' : 'Add to Today'}
                            onClick={(e) => {
                              e.stopPropagation();
                              onToggleTaskToday(task.id, isToday ? null : today);
                            }}
                          >
                            <Sun size={14} />
                          </button>
                        </div>

                        <div className="kanban-card-title">{task.title}</div>

                        <div className="task-row-meta" style={{ marginTop: 0 }}>
                          {task.priority !== 'none' && (
                            <span className="label-pill">
                              <span className={`priority-dot priority-${task.priority}`} />
                              {task.priority}
                            </span>
                          )}
                          {mod && <span className="label-pill">{mod.name}</span>}
                          {task.due_date && (
                            <span className="label-pill">
                              <Calendar size={10} /> {formatFriendlyDate(task.due_date, today)}
                            </span>
                          )}
                          {task.label_ids.map((lid) => {
                            const lbl = labelById.get(lid);
                            if (!lbl) return null;
                            return (
                              <span key={lid} className="label-pill">
                                <span
                                  className="priority-dot"
                                  style={{ background: lbl.color || 'var(--accent)' }}
                                />
                                {lbl.name}
                              </span>
                            );
                          })}
                        </div>

                        <div
                          className="kanban-card-footer"
                          onClick={(e) => e.stopPropagation()}
                        >
                          <select
                            className="select"
                            style={{ padding: '2px 6px', fontSize: 11, width: '100%' }}
                            value={task.lane_id || lane.id}
                            aria-label="Move lane"
                            onChange={(e) => onMoveTaskLane(task.id, e.target.value)}
                          >
                            {lanes.map((l) => (
                              <option key={l.id} value={l.id}>
                                {l.name}
                              </option>
                            ))}
                          </select>
                        </div>
                      </div>
                    );
                  })}
                  {laneTasks.length === 0 && (
                    <div
                      style={{
                        textAlign: 'center',
                        padding: '18px 8px',
                        fontSize: 12,
                        color: 'var(--text-dim)',
                      }}
                    >
                      Drop tasks here
                    </div>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      ) : (
        /* LIST VIEW */
        <div className="page-scroll">
          <div className="page-container">
            {lanes.map((lane) => {
              const laneTasks = tasks.filter((t) =>
                t.lane_id ? t.lane_id === lane.id : t.status === lane.status,
              );
              return (
                <div key={lane.id} className="section-block">
                  <div className="section-header">
                    <div className="section-title">
                      {lane.name} <span className="badge">{laneTasks.length}</span>
                    </div>
                  </div>
                  {laneTasks.length === 0 ? (
                    <div className="empty-state" style={{ padding: 14 }}>
                      No tasks in {lane.name}
                    </div>
                  ) : (
                    <div className="task-list">
                      {laneTasks.map((task) => {
                        const isDone = task.status === 'done';
                        const isToday = Boolean(task.today_date && task.today_date <= today);
                        const code = project.key ? `${project.key}-${task.number}` : `#${task.number}`;
                        return (
                          <div key={task.id} className={`task-row ${isDone ? 'done' : ''}`}>
                            <button
                              type="button"
                              className={`check-circle ${isDone ? 'checked' : ''}`}
                              onClick={() => onToggleTaskDone(task.id)}
                            >
                              {isDone && <Check size={12} strokeWidth={3} />}
                            </button>
                            <div className="task-row-body" onClick={() => onOpenTask(task)}>
                              <div className="task-row-title">{task.title}</div>
                              <div className="task-row-meta">
                                <span>{code}</span>
                                {task.priority !== 'none' && (
                                  <span className="label-pill">
                                    <span className={`priority-dot priority-${task.priority}`} />
                                    {task.priority}
                                  </span>
                                )}
                                {task.due_date && (
                                  <span className="label-pill">
                                    Due {formatFriendlyDate(task.due_date, today)}
                                  </span>
                                )}
                              </div>
                            </div>
                            <div className="task-row-actions">
                              <button
                                type="button"
                                className="icon-btn"
                                style={{ color: isToday ? 'var(--accent)' : 'var(--text-dim)' }}
                                title={isToday ? 'Remove from Today' : 'Add to Today'}
                                onClick={() => onToggleTaskToday(task.id, isToday ? null : today)}
                              >
                                <Sun size={15} />
                              </button>
                              <select
                                className="select"
                                style={{ padding: '3px 6px', fontSize: 12 }}
                                value={task.lane_id || lane.id}
                                onChange={(e) => onMoveTaskLane(task.id, e.target.value)}
                              >
                                {lanes.map((l) => (
                                  <option key={l.id} value={l.id}>
                                    {l.name}
                                  </option>
                                ))}
                              </select>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
