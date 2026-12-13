import { useMemo, useState } from 'react';
import { marked } from 'marked';
import { Archive, ArchiveRestore, Sun, Trash2, X } from 'lucide-react';
import { todayISO } from '../dates';
import type {
  Priority,
  SyncLabel,
  SyncLane,
  SyncModule,
  SyncProject,
  SyncTask,
  TaskKind,
} from '../types';

interface TaskDetailModalProps {
  task: SyncTask;
  project: SyncProject | undefined;
  lanes: SyncLane[];
  labels: SyncLabel[];
  modules: SyncModule[];
  onClose: () => void;
  onSave: (
    taskId: string,
    patch: Partial<
      Pick<
        SyncTask,
        | 'title'
        | 'notes'
        | 'lane_id'
        | 'priority'
        | 'kind'
        | 'due_date'
        | 'today_date'
        | 'label_ids'
        | 'module_id'
        | 'archived_at'
      >
    >,
  ) => void;
  onDelete: (taskId: string) => void;
}

export function TaskDetailModal({
  task,
  project,
  lanes,
  labels,
  modules,
  onClose,
  onSave,
  onDelete,
}: TaskDetailModalProps) {
  const today = todayISO();
  const [title, setTitle] = useState(task.title);
  const [notes, setNotes] = useState(task.notes);
  const [notesTab, setNotesTab] = useState<'write' | 'preview'>('write');
  const [laneId, setLaneId] = useState(task.lane_id);
  const [priority, setPriority] = useState<Priority>(task.priority);
  const [kind, setKind] = useState<TaskKind>(task.kind);
  const [dueDate, setDueDate] = useState(task.due_date ?? '');
  const [todayDate, setTodayDate] = useState<string | null>(task.today_date);
  const [labelIds, setLabelIds] = useState<string[]>(task.label_ids);
  const [moduleId, setModuleId] = useState<string>(task.module_id ?? '');

  const previewHtml = useMemo(() => {
    if (!notes.trim()) return '<p style="color:var(--text-dim)">No notes yet.</p>';
    return marked.parse(notes, { async: false }) as string;
  }, [notes]);

  const toggleLabel = (id: string) => {
    setLabelIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    onSave(task.id, {
      title: title.trim(),
      notes,
      lane_id: laneId,
      priority,
      kind,
      due_date: dueDate || null,
      today_date: todayDate,
      label_ids: labelIds,
      module_id: moduleId || null,
    });
    onClose();
  };

  const code = project?.key ? `${project.key}-${task.number}` : `#${task.number}`;
  const isInToday = Boolean(todayDate && todayDate <= today);

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form className="modal-panel wide" onClick={(e) => e.stopPropagation()} onSubmit={handleSubmit}>
        <div className="modal-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <span className="badge badge-accent">{code}</span>
            <h2 className="modal-title">{project?.name ?? 'Task'}</h2>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <button
              type="button"
              className={`btn btn-sm ${isInToday ? 'btn-primary' : ''}`}
              onClick={() => setTodayDate(isInToday ? null : today)}
            >
              <Sun size={13} /> {isInToday ? 'In Today' : 'Add to Today'}
            </button>
            <button type="button" className="icon-btn" onClick={onClose}>
              <X size={16} />
            </button>
          </div>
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

          <div className="grid-3">
            <div className="field-group">
              <label className="field-label">Lane / Status</label>
              <select className="select" value={laneId} onChange={(e) => setLaneId(e.target.value)}>
                {lanes.map((l) => (
                  <option key={l.id} value={l.id}>
                    {l.name} ({l.status})
                  </option>
                ))}
              </select>
            </div>

            <div className="field-group">
              <label className="field-label">Priority</label>
              <select
                className="select"
                value={priority}
                onChange={(e) => setPriority(e.target.value as Priority)}
              >
                <option value="none">None</option>
                <option value="low">Low</option>
                <option value="medium">Medium</option>
                <option value="high">High</option>
                <option value="urgent">Urgent</option>
              </select>
            </div>

            <div className="field-group">
              <label className="field-label">Type</label>
              <select
                className="select"
                value={kind}
                onChange={(e) => setKind(e.target.value as TaskKind)}
              >
                <option value="task">Task</option>
                <option value="bug">Bug</option>
                <option value="feature">Feature</option>
                <option value="improvement">Improvement</option>
              </select>
            </div>
          </div>

          <div className="grid-2">
            <div className="field-group">
              <label className="field-label">Due date</label>
              <input
                type="date"
                className="input"
                value={dueDate}
                onChange={(e) => setDueDate(e.target.value)}
              />
            </div>

            <div className="field-group">
              <label className="field-label">Module</label>
              <select
                className="select"
                value={moduleId}
                onChange={(e) => setModuleId(e.target.value)}
              >
                <option value="">No module</option>
                {modules.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {labels.length > 0 && (
            <div className="field-group">
              <label className="field-label">Labels</label>
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                {labels.map((lbl) => {
                  const active = labelIds.includes(lbl.id);
                  return (
                    <button
                      key={lbl.id}
                      type="button"
                      className={`chip-btn ${active ? 'active' : ''}`}
                      onClick={() => toggleLabel(lbl.id)}
                    >
                      <span
                        className="priority-dot"
                        style={{ background: lbl.color || 'var(--accent)' }}
                      />
                      {lbl.name}
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          <div className="field-group">
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <label className="field-label">Notes (Markdown)</label>
              <div className="tabs" style={{ padding: 2 }}>
                <button
                  type="button"
                  className={`tab-btn ${notesTab === 'write' ? 'active' : ''}`}
                  style={{ padding: '3px 9px', fontSize: 12 }}
                  onClick={() => setNotesTab('write')}
                >
                  Write
                </button>
                <button
                  type="button"
                  className={`tab-btn ${notesTab === 'preview' ? 'active' : ''}`}
                  style={{ padding: '3px 9px', fontSize: 12 }}
                  onClick={() => setNotesTab('preview')}
                >
                  Preview
                </button>
              </div>
            </div>

            {notesTab === 'write' ? (
              <textarea
                className="textarea"
                style={{ minHeight: 160 }}
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                placeholder="Write Markdown notes, checklists, code blocks…"
              />
            ) : (
              <div
                className="markdown-preview"
                dangerouslySetInnerHTML={{ __html: previewHtml }}
              />
            )}
          </div>
        </div>

        <div className="modal-footer" style={{ justifyContent: 'space-between' }}>
          <div style={{ display: 'flex', gap: 8 }}>
            <button
              type="button"
              className="btn btn-sm"
              onClick={() => {
                onSave(task.id, { archived_at: task.archived_at ? null : Date.now() });
                onClose();
              }}
            >
              {task.archived_at ? (
                <>
                  <ArchiveRestore size={14} /> Restore
                </>
              ) : (
                <>
                  <Archive size={14} /> Archive
                </>
              )}
            </button>
            <button
              type="button"
              className="btn btn-danger btn-sm"
              onClick={() => {
                onDelete(task.id);
                onClose();
              }}
            >
              <Trash2 size={14} /> Delete
            </button>
          </div>
          <div style={{ display: 'flex', gap: 8 }}>
            <button type="button" className="btn" onClick={onClose}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={!title.trim()}>
              Save Task
            </button>
          </div>
        </div>
      </form>
    </div>
  );
}
