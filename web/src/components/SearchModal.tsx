import { useEffect, useMemo, useState } from 'react';
import { Folder, Search, Sun, CheckSquare, X } from 'lucide-react';
import { formatFriendlyDate } from '../dates';
import type { SyncPersonalTask, SyncProject, SyncSnapshot, SyncTask } from '../types';

interface SearchModalProps {
  snapshot: SyncSnapshot;
  onClose: () => void;
  onSelectProject: (projectId: string) => void;
  onSelectTask: (task: SyncTask) => void;
  onSelectPersonalTask: (task: SyncPersonalTask) => void;
}

type SearchHit =
  | { kind: 'project'; project: SyncProject }
  | { kind: 'task'; task: SyncTask; project?: SyncProject }
  | { kind: 'personal'; task: SyncPersonalTask };

export function SearchModal({
  snapshot,
  onClose,
  onSelectProject,
  onSelectTask,
  onSelectPersonalTask,
}: SearchModalProps) {
  const [query, setQuery] = useState('');
  const [activeIndex, setActiveIndex] = useState(0);

  const projectMap = useMemo(
    () => new Map(snapshot.projects.map((p) => [p.id, p])),
    [snapshot.projects],
  );

  const hits = useMemo<SearchHit[]>(() => {
    const words = query
      .trim()
      .toLowerCase()
      .split(/\s+/)
      .filter(Boolean);

    const matches = (haystack: string) => {
      if (words.length === 0) return true;
      const lower = haystack.toLowerCase();
      return words.every((w) => lower.includes(w));
    };

    const results: SearchHit[] = [];

    for (const p of snapshot.projects) {
      if (p.archived) continue;
      if (matches(`${p.name} ${p.key} ${p.notes}`)) {
        results.push({ kind: 'project', project: p });
      }
    }

    for (const pt of snapshot.personal_tasks) {
      if (matches(`${pt.title} ${pt.notes} ${pt.scheduled_date} ${pt.priority}`)) {
        results.push({ kind: 'personal', task: pt });
      }
    }

    for (const t of snapshot.tasks) {
      if (t.archived_at !== null) continue;
      const project = projectMap.get(t.project_id);
      const code = project?.key ? `${project.key}-${t.number}` : `#${t.number}`;
      if (matches(`${code} ${t.title} ${t.notes} ${project?.name ?? ''} ${t.status} ${t.priority}`)) {
        results.push({ kind: 'task', task: t, project });
      }
    }

    return results.slice(0, 40);
  }, [query, snapshot, projectMap]);

  useEffect(() => {
    setActiveIndex(0);
  }, [query]);

  const choose = (hit: SearchHit) => {
    if (hit.kind === 'project') {
      onSelectProject(hit.project.id);
    } else if (hit.kind === 'task') {
      onSelectTask(hit.task);
    } else {
      onSelectPersonalTask(hit.task);
    }
    onClose();
  };

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'Escape') {
      onClose();
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveIndex((i) => Math.min(hits.length - 1, i + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveIndex((i) => Math.max(0, i - 1));
    } else if (e.key === 'Enter' && hits[activeIndex]) {
      e.preventDefault();
      choose(hits[activeIndex]);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal-panel"
        style={{ maxWidth: 600 }}
        onClick={(e) => e.stopPropagation()}
        onKeyDown={handleKeyDown}
      >
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 10,
            padding: '12px 16px',
            borderBottom: '1px solid var(--border)',
          }}
        >
          <Search size={17} color="var(--text-dim)" />
          <input
            type="text"
            style={{
              flex: 1,
              border: 'none',
              background: 'transparent',
              outline: 'none',
              fontSize: 15,
            }}
            placeholder="Search projects, tasks, and personal tasks…"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            autoFocus
          />
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>

        <div className="modal-body" style={{ padding: 10, maxHeight: '62vh' }}>
          {hits.length === 0 ? (
            <div className="empty-state">No matches for &ldquo;{query}&rdquo;</div>
          ) : (
            <div className="task-list">
              {hits.map((hit, idx) => {
                const active = idx === activeIndex;
                if (hit.kind === 'project') {
                  return (
                    <button
                      key={`p-${hit.project.id}`}
                      type="button"
                      className="task-row"
                      style={{
                        textAlign: 'left',
                        borderColor: active ? 'var(--accent)' : undefined,
                        background: active ? 'var(--accent-soft)' : undefined,
                      }}
                      onClick={() => choose(hit)}
                    >
                      <Folder size={16} color="var(--accent)" style={{ marginTop: 2 }} />
                      <div className="task-row-body">
                        <div className="task-row-title">
                          {hit.project.icon} {hit.project.name}
                        </div>
                        <div className="task-row-meta">
                          <span>Project</span>
                          {hit.project.key && <span className="badge">{hit.project.key}</span>}
                        </div>
                      </div>
                    </button>
                  );
                }

                if (hit.kind === 'personal') {
                  return (
                    <button
                      key={`pt-${hit.task.id}`}
                      type="button"
                      className="task-row"
                      style={{
                        textAlign: 'left',
                        borderColor: active ? 'var(--accent)' : undefined,
                        background: active ? 'var(--accent-soft)' : undefined,
                      }}
                      onClick={() => choose(hit)}
                    >
                      <Sun size={16} color="var(--accent)" style={{ marginTop: 2 }} />
                      <div className="task-row-body">
                        <div className="task-row-title">{hit.task.title}</div>
                        <div className="task-row-meta">
                          <span>Personal task</span>
                          <span>· {formatFriendlyDate(hit.task.scheduled_date)}</span>
                          {hit.task.completed_at && <span className="badge">Completed</span>}
                        </div>
                      </div>
                    </button>
                  );
                }

                const code = hit.project?.key
                  ? `${hit.project.key}-${hit.task.number}`
                  : `#${hit.task.number}`;
                return (
                  <button
                    key={`t-${hit.task.id}`}
                    type="button"
                    className="task-row"
                    style={{
                      textAlign: 'left',
                      borderColor: active ? 'var(--accent)' : undefined,
                      background: active ? 'var(--accent-soft)' : undefined,
                    }}
                    onClick={() => choose(hit)}
                  >
                    <CheckSquare size={16} color="var(--text-muted)" style={{ marginTop: 2 }} />
                    <div className="task-row-body">
                      <div className="task-row-title">{hit.task.title}</div>
                      <div className="task-row-meta">
                        <span className="badge">{code}</span>
                        <span>{hit.project?.name ?? 'Project'}</span>
                        <span>· {hit.task.status}</span>
                      </div>
                    </div>
                  </button>
                );
              })}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
