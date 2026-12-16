import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Menu,
  Moon,
  Plus,
  RefreshCw,
  Search,
  Settings,
  Sun,
  X,
} from 'lucide-react';
import { ConflictModal } from './components/ConflictModal';
import { NewProjectModal } from './components/NewProjectModal';
import { ProjectView } from './components/ProjectView';
import { SearchModal } from './components/SearchModal';
import { SettingsView } from './components/SettingsView';
import { TaskDetailModal } from './components/TaskDetailModal';
import { TodayView } from './components/TodayView';
import { formatRelativeTime, todayISO, tomorrowISO } from './dates';
import { loadSnapshot, loadSyncMeta, saveSnapshot, saveSyncMeta } from './db';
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
  deleteRoutine,
  deleteTodayCategory,
  getTodayProjectTasks,
  partitionPersonalTasks,
  setProjectTaskToday,
  snapshotsEqualIgnoringTimestamp,
  togglePersonalTaskCompleted,
  toggleProjectTaskDone,
  updatePersonalTask,
  updateProjectTask,
  updateRoutine,
  updateTodayCategory,
} from './store';
import {
  isSyncConfigured,
  reconcileConcurrentSnapshot,
  resetSyncMetadata,
  resolveSyncConflicts,
  runSyncNow,
} from './sync';
import {
  defaultSyncMeta,
  emptySnapshot,
  type ConflictResolution,
  type GitHubSyncConfig,
  type SyncMeta,
  type SyncSnapshot,
  type SyncTask,
  type ThemePreference,
} from './types';

type Route =
  | { kind: 'today' }
  | { kind: 'project'; projectId: string }
  | { kind: 'settings' };

const THEME_KEY = 'imhotep-openboard-theme';

export function App() {
  const [hydrated, setHydrated] = useState(false);
  const [snapshot, setSnapshot] = useState<SyncSnapshot>(() => emptySnapshot());
  const [meta, setMeta] = useState<SyncMeta>(() => defaultSyncMeta());
  const [route, setRoute] = useState<Route>({ kind: 'today' });
  const [theme, setTheme] = useState<ThemePreference>(() => {
    const saved = typeof localStorage !== 'undefined' ? localStorage.getItem(THEME_KEY) : null;
    return saved === 'light' ? 'light' : 'dark';
  });

  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [showSearch, setShowSearch] = useState(false);
  const [showNewProject, setShowNewProject] = useState(false);
  const [showConflicts, setShowConflicts] = useState(false);
  const [selectedTaskId, setSelectedTaskId] = useState<string | null>(null);

  const [isSyncing, setIsSyncing] = useState(false);
  const [syncError, setSyncError] = useState<string | null>(null);
  const [toast, setToast] = useState<{ text: string; kind: 'info' | 'success' | 'error' } | null>(null);

  const snapshotRef = useRef(snapshot);
  const metaRef = useRef(meta);
  const syncingRef = useRef(false);
  const pendingSyncRef = useRef(false);
  const debounceTimerRef = useRef<number | null>(null);

  snapshotRef.current = snapshot;
  metaRef.current = meta;

  const showToast = useCallback((text: string, kind: 'info' | 'success' | 'error' = 'info') => {
    setToast({ text, kind });
  }, []);

  useEffect(() => {
    if (!toast) return;
    const t = window.setTimeout(() => setToast(null), 3800);
    return () => window.clearTimeout(t);
  }, [toast]);

  // Apply theme to document
  useEffect(() => {
    document.documentElement.setAttribute('data-theme', theme);
    try {
      localStorage.setItem(THEME_KEY, theme);
    } catch {
      // ignore storage errors
    }
  }, [theme]);

  // Hydrate from IndexedDB on mount
  useEffect(() => {
    let active = true;
    Promise.all([loadSnapshot(), loadSyncMeta()])
      .then(([loadedSnap, loadedMeta]) => {
        if (!active) return;
        setSnapshot(loadedSnap);
        setMeta(loadedMeta);
        setHydrated(true);
      })
      .catch((err) => {
        console.error('Failed to load IndexedDB state', err);
        if (active) setHydrated(true);
      });
    return () => {
      active = false;
    };
  }, []);

  const triggerSync = useCallback(
    async (silent = false) => {
      if (syncingRef.current) {
        pendingSyncRef.current = true;
        return;
      }
      const curMeta = metaRef.current;
      if (!isSyncConfigured(curMeta.config)) {
        if (!silent) {
          showToast('Configure GitHub owner, repo, PAT, and passphrase in Settings first.', 'error');
        }
        return;
      }
      if (curMeta.pending_conflicts.length > 0) {
        if (!silent) setShowConflicts(true);
        return;
      }

      syncingRef.current = true;
      setIsSyncing(true);
      setSyncError(null);
      const localAtStart = snapshotRef.current;

      try {
        const outcome = await runSyncNow(localAtStart, curMeta);
        let finalSnapshot = outcome.snapshot;
        if (!snapshotsEqualIgnoringTimestamp(localAtStart, snapshotRef.current)) {
          pendingSyncRef.current = true;
          if (outcome.status === 'synced') {
            const reconciled = await reconcileConcurrentSnapshot(
              localAtStart,
              snapshotRef.current,
              outcome.snapshot,
            );
            finalSnapshot = reconciled.snapshot;
          } else {
            finalSnapshot = snapshotRef.current;
          }
        }
        setSnapshot(finalSnapshot);
        setMeta(outcome.meta);
        await Promise.all([saveSnapshot(finalSnapshot), saveSyncMeta(outcome.meta)]);

        if (outcome.status === 'conflicts') {
          setShowConflicts(true);
          showToast(
            `${outcome.conflicts.length} sync conflict${outcome.conflicts.length === 1 ? '' : 's'} need your review.`,
            'error',
          );
        } else if (!silent) {
          showToast(outcome.pushed ? 'Synced and pushed to GitHub.' : 'Up to date with GitHub.', 'success');
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        setSyncError(msg);
        if (!silent) showToast(msg, 'error');
      } finally {
        syncingRef.current = false;
        setIsSyncing(false);
        // Apply due routines AFTER pull/sync completes so synced last_generated_date prevents duplicates.
        if (metaRef.current.pending_conflicts.length === 0) {
          const { snapshot: withRoutines, created } = applyDueRoutines(snapshotRef.current, todayISO());
          if (created.length > 0) {
            setSnapshot(withRoutines);
            void saveSnapshot(withRoutines).catch((err) => console.error('Failed to save snapshot', err));
            pendingSyncRef.current = true;
          }
        }
        if (pendingSyncRef.current) {
          pendingSyncRef.current = false;
          window.setTimeout(() => {
            const m = metaRef.current;
            if (m.config.autoSync && isSyncConfigured(m.config) && m.pending_conflicts.length === 0) {
              void triggerSync(true);
            }
          }, 350);
        }
      }
    },
    [showToast],
  );

  const scheduleAutoSync = useCallback(() => {
    const curMeta = metaRef.current;
    if (!curMeta.config.autoSync || !isSyncConfigured(curMeta.config) || curMeta.pending_conflicts.length > 0) {
      return;
    }
    if (debounceTimerRef.current) {
      window.clearTimeout(debounceTimerRef.current);
    }
    debounceTimerRef.current = window.setTimeout(() => {
      void triggerSync(true);
    }, 8000);
  }, [triggerSync]);

  // Persist snapshot edits & trigger debounced auto-sync
  const commitSnapshot = useCallback(
    (updater: (prev: SyncSnapshot) => SyncSnapshot) => {
      setSnapshot((prev) => {
        const next = updater(prev);
        void saveSnapshot(next).catch((err) => console.error('Failed to save snapshot', err));
        return next;
      });
      scheduleAutoSync();
    },
    [scheduleAutoSync],
  );

  // Auto-sync on mount/focus/online; if not configured, apply due routines locally.
  useEffect(() => {
    if (!hydrated) return;
    const curMeta = metaRef.current;
    if (curMeta.config.autoSync && isSyncConfigured(curMeta.config) && curMeta.pending_conflicts.length === 0) {
      void triggerSync(true);
    } else {
      const { snapshot: withRoutines, created } = applyDueRoutines(snapshotRef.current, todayISO());
      if (created.length > 0) {
        setSnapshot(withRoutines);
        void saveSnapshot(withRoutines).catch((err) => console.error('Failed to save snapshot', err));
      }
    }
    const onFocusOrOnline = () => {
      const m = metaRef.current;
      if (m.config.autoSync && isSyncConfigured(m.config) && m.pending_conflicts.length === 0) {
        void triggerSync(true);
      } else {
        const { snapshot: withRoutines, created } = applyDueRoutines(snapshotRef.current, todayISO());
        if (created.length > 0) {
          setSnapshot(withRoutines);
          void saveSnapshot(withRoutines).catch((err) => console.error('Failed to save snapshot', err));
        }
      }
    };
    window.addEventListener('focus', onFocusOrOnline);
    window.addEventListener('online', onFocusOrOnline);
    return () => {
      window.removeEventListener('focus', onFocusOrOnline);
      window.removeEventListener('online', onFocusOrOnline);
    };
  }, [hydrated, triggerSync]);

  // Global Cmd+K / Ctrl+K shortcut for Search
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setShowSearch((v) => !v);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  const handleSaveConfig = useCallback((config: GitHubSyncConfig) => {
    setMeta((prev) => {
      const next: SyncMeta = { ...prev, config };
      void saveSyncMeta(next);
      return next;
    });
  }, []);

  const handleResetSyncState = useCallback(() => {
    setMeta((prev) => {
      const next = resetSyncMetadata(prev);
      void saveSyncMeta(next);
      return next;
    });
    setSyncError(null);
    showToast('Sync state reset. Next sync will perform a fresh merge.', 'info');
  }, [showToast]);

  const handleResolveConflicts = useCallback(
    async (resolutions: ConflictResolution[]) => {
      syncingRef.current = true;
      setIsSyncing(true);
      setSyncError(null);
      try {
        const outcome = await resolveSyncConflicts(snapshotRef.current, metaRef.current, resolutions);
        setSnapshot(outcome.snapshot);
        setMeta(outcome.meta);
        await Promise.all([saveSnapshot(outcome.snapshot), saveSyncMeta(outcome.meta)]);
        if (outcome.status === 'conflicts') {
          showToast('Remote changed again while resolving. Please review the remaining conflicts.', 'error');
        } else {
          setShowConflicts(false);
          showToast('Conflicts resolved and pushed to GitHub.', 'success');
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        setSyncError(msg);
        showToast(msg, 'error');
      } finally {
        syncingRef.current = false;
        setIsSyncing(false);
        // Apply due routines AFTER pull/sync completes so synced last_generated_date prevents duplicates.
        if (metaRef.current.pending_conflicts.length === 0) {
          const { snapshot: withRoutines, created } = applyDueRoutines(snapshotRef.current, todayISO());
          if (created.length > 0) {
            setSnapshot(withRoutines);
            void saveSnapshot(withRoutines).catch((err) => console.error('Failed to save snapshot', err));
            pendingSyncRef.current = true;
          }
        }
        if (pendingSyncRef.current) {
          pendingSyncRef.current = false;
          window.setTimeout(() => {
            const m = metaRef.current;
            if (m.config.autoSync && isSyncConfigured(m.config) && m.pending_conflicts.length === 0) {
              void triggerSync(true);
            }
          }, 350);
        }
      }
    },
    [showToast],
  );

  const activeProjects = useMemo(
    () =>
      snapshot.projects
        .filter((p) => !p.archived)
        .sort((a, b) => a.sort_order - b.sort_order || a.created_at - b.created_at),
    [snapshot.projects],
  );

  const today = todayISO();
  const tomorrow = tomorrowISO();
  const todayBadgeCount = useMemo(() => {
    const personal = partitionPersonalTasks(snapshot.personal_tasks, today, tomorrow);
    const proj = getTodayProjectTasks(snapshot, today);
    return personal.todayOpen.length + proj.open.length;
  }, [snapshot, today, tomorrow]);

  const selectedTask: SyncTask | undefined = useMemo(
    () => (selectedTaskId ? snapshot.tasks.find((t) => t.id === selectedTaskId) : undefined),
    [selectedTaskId, snapshot.tasks],
  );

  const activeProject =
    route.kind === 'project'
      ? snapshot.projects.find((p) => p.id === route.projectId)
      : undefined;

  // Sync status pill state
  const syncDotClass = isSyncing
    ? 'syncing'
    : meta.pending_conflicts.length > 0
      ? 'conflict'
      : syncError
        ? 'error'
        : isSyncConfigured(meta.config) && meta.last_synced_at
          ? 'ok'
          : '';

  const syncPillText = isSyncing
    ? 'Syncing…'
    : meta.pending_conflicts.length > 0
      ? `${meta.pending_conflicts.length} conflict${meta.pending_conflicts.length === 1 ? '' : 's'}`
      : syncError
        ? 'Sync error'
        : !isSyncConfigured(meta.config)
          ? 'Sync not configured'
          : `Synced ${formatRelativeTime(meta.last_synced_at)}`;

  if (!hydrated) {
    return (
      <div
        style={{
          height: '100%',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          color: 'var(--text-muted)',
        }}
      >
        Loading ImhotepOpenBoard…
      </div>
    );
  }

  return (
    <div className="app-shell">
      {/* Mobile Drawer Backdrop */}
      <div
        className={`sidebar-backdrop ${sidebarOpen ? 'open' : ''}`}
        onClick={() => setSidebarOpen(false)}
      />

      {/* Sidebar */}
      <aside className={`sidebar ${sidebarOpen ? 'open' : ''}`}>
        <div className="sidebar-brand">
          <img src="/logo.png" alt="ImhotepOpenBoard" className="sidebar-logo" />
          <div style={{ minWidth: 0, flex: 1 }}>
            <div className="sidebar-title">ImhotepOpenBoard</div>
            <div className="sidebar-subtitle">Offline-First PWA</div>
          </div>
          <button
            type="button"
            className="icon-btn"
            title={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}
            onClick={() => setTheme((t) => (t === 'dark' ? 'light' : 'dark'))}
          >
            {theme === 'dark' ? <Sun size={15} /> : <Moon size={15} />}
          </button>
        </div>

        <button
          type="button"
          className="sidebar-search-btn"
          onClick={() => {
            setShowSearch(true);
            setSidebarOpen(false);
          }}
        >
          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
            <Search size={14} /> Search…
          </span>
          <span className="kbd">⌘K</span>
        </button>

        <div className="nav-scroll">
          <div className="nav-section">
            <button
              type="button"
              className={`nav-item ${route.kind === 'today' ? 'active' : ''}`}
              onClick={() => {
                setRoute({ kind: 'today' });
                setSidebarOpen(false);
              }}
            >
              <Sun size={16} />
              <span className="nav-item-label">Today &amp; My Tasks</span>
              {todayBadgeCount > 0 && <span className="badge badge-accent">{todayBadgeCount}</span>}
            </button>
          </div>

          <div className="nav-section">
            <div className="nav-section-header">
              <span>Projects</span>
              <button
                type="button"
                className="icon-btn"
                style={{ width: 22, height: 22 }}
                title="New Project"
                onClick={() => setShowNewProject(true)}
              >
                <Plus size={14} />
              </button>
            </div>

            {activeProjects.length === 0 ? (
              <button
                type="button"
                className="nav-item"
                style={{ color: 'var(--text-dim)', fontSize: 12.5 }}
                onClick={() => setShowNewProject(true)}
              >
                <Plus size={14} /> Create your first project
              </button>
            ) : (
              activeProjects.map((proj) => {
                const openCount = snapshot.tasks.filter(
                  (t) => t.project_id === proj.id && t.archived_at === null && t.status !== 'done',
                ).length;
                const isActive = route.kind === 'project' && route.projectId === proj.id;
                return (
                  <button
                    key={proj.id}
                    type="button"
                    className={`nav-item ${isActive ? 'active' : ''}`}
                    onClick={() => {
                      setRoute({ kind: 'project', projectId: proj.id });
                      setSidebarOpen(false);
                    }}
                  >
                    <span>{proj.icon || '📁'}</span>
                    <span className="nav-item-label">{proj.name}</span>
                    {openCount > 0 && <span className="badge">{openCount}</span>}
                  </button>
                );
              })
            )}
          </div>
        </div>

        <div className="sidebar-footer">
          <button
            type="button"
            className="sync-pill"
            disabled={isSyncing}
            onClick={() => {
              if (meta.pending_conflicts.length > 0) {
                setShowConflicts(true);
              } else if (!isSyncConfigured(meta.config)) {
                setRoute({ kind: 'settings' });
                setSidebarOpen(false);
              } else {
                void triggerSync(false);
              }
            }}
            title={syncError ?? 'Click to sync now'}
          >
            <span className={`sync-dot ${syncDotClass}`} />
            <span style={{ flex: 1, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
              {syncPillText}
            </span>
            <RefreshCw
              size={13}
              style={{
                flexShrink: 0,
                opacity: 0.85,
                animation: isSyncing ? 'spin 1s linear infinite' : undefined,
              }}
            />
          </button>

          <button
            type="button"
            className={`nav-item ${route.kind === 'settings' ? 'active' : ''}`}
            onClick={() => {
              setRoute({ kind: 'settings' });
              setSidebarOpen(false);
            }}
          >
            <Settings size={16} />
            <span className="nav-item-label">Settings &amp; Sync</span>
          </button>
        </div>
      </aside>

      {/* Main Content Area */}
      <main className="main-area">
        {/* Mobile Top Bar */}
        <div className="mobile-topbar">
          <button
            type="button"
            className="icon-btn"
            aria-label="Open menu"
            onClick={() => setSidebarOpen((v) => !v)}
          >
            {sidebarOpen ? <X size={18} /> : <Menu size={18} />}
          </button>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontWeight: 600, fontSize: 14 }}>
            <img src="/logo.png" alt="" style={{ width: 22, height: 22, borderRadius: 5 }} />
            <span>
              {route.kind === 'today'
                ? 'Today & My Tasks'
                : route.kind === 'settings'
                  ? 'Settings & Sync'
                  : activeProject?.name ?? 'Project'}
            </span>
          </div>
          <button
            type="button"
            className="icon-btn"
            aria-label="Search"
            onClick={() => setShowSearch(true)}
          >
            <Search size={17} />
          </button>
        </div>

        {/* Active View */}
        {route.kind === 'today' && (
          <TodayView
            snapshot={snapshot}
            onAddPersonalTask={(input) =>
              commitSnapshot((prev) => addPersonalTask(prev, input).snapshot)
            }
            onUpdatePersonalTask={(id, patch) =>
              commitSnapshot((prev) => updatePersonalTask(prev, id, patch))
            }
            onTogglePersonalTask={(id) =>
              commitSnapshot((prev) => togglePersonalTaskCompleted(prev, id))
            }
            onDeletePersonalTask={(id) =>
              commitSnapshot((prev) => deletePersonalTask(prev, id))
            }
            onToggleProjectTaskDone={(taskId) =>
              commitSnapshot((prev) => toggleProjectTaskDone(prev, taskId))
            }
            onSetProjectTaskToday={(taskId, todayDate) =>
              commitSnapshot((prev) => setProjectTaskToday(prev, taskId, todayDate))
            }
            onOpenProjectTask={(task) => setSelectedTaskId(task.id)}
            onAddCategory={(name, color) =>
              commitSnapshot((prev) => addTodayCategory(prev, { name, color }).snapshot)
            }
            onUpdateCategory={(id, patch) =>
              commitSnapshot((prev) => updateTodayCategory(prev, id, patch))
            }
            onDeleteCategory={(id) =>
              commitSnapshot((prev) => deleteTodayCategory(prev, id))
            }
            onAddRoutine={(input) =>
              commitSnapshot((prev) => applyDueRoutines(addRoutine(prev, input).snapshot, todayISO()).snapshot)
            }
            onUpdateRoutine={(id, patch) =>
              commitSnapshot((prev) => applyDueRoutines(updateRoutine(prev, id, patch), todayISO()).snapshot)
            }
            onDeleteRoutine={(id) =>
              commitSnapshot((prev) => deleteRoutine(prev, id))
            }
          />
        )}

        {route.kind === 'project' && activeProject && (
          <ProjectView
            project={activeProject}
            snapshot={snapshot}
            onCreateTask={(input) =>
              commitSnapshot((prev) => createProjectTask(prev, input).snapshot)
            }
            onMoveTaskLane={(taskId, laneId) =>
              commitSnapshot((prev) => updateProjectTask(prev, taskId, { lane_id: laneId }))
            }
            onToggleTaskToday={(taskId, todayDate) =>
              commitSnapshot((prev) => setProjectTaskToday(prev, taskId, todayDate))
            }
            onToggleTaskDone={(taskId) =>
              commitSnapshot((prev) => toggleProjectTaskDone(prev, taskId))
            }
            onOpenTask={(task) => setSelectedTaskId(task.id)}
            onAddLabel={(projectId, name, color) =>
              commitSnapshot((prev) => addLabel(prev, projectId, name, color).snapshot)
            }
            onAddModule={(projectId, name) =>
              commitSnapshot((prev) => addModule(prev, projectId, name).snapshot)
            }
          />
        )}

        {route.kind === 'settings' && (
          <SettingsView
            meta={meta}
            snapshot={snapshot}
            theme={theme}
            isSyncing={isSyncing}
            onSaveConfig={handleSaveConfig}
            onSyncNow={() => void triggerSync(false)}
            onResetSyncState={handleResetSyncState}
            onOpenConflicts={() => setShowConflicts(true)}
            onChangeTheme={setTheme}
            onImportSnapshot={(imported) => {
              commitSnapshot(() => ({ ...imported, exported_at: Date.now() }));
              showToast('Backup imported successfully.', 'success');
            }}
          />
        )}
      </main>

      {/* Modals */}
      {selectedTask && (
        <TaskDetailModal
          task={selectedTask}
          project={snapshot.projects.find((p) => p.id === selectedTask.project_id)}
          lanes={snapshot.lanes
            .filter((l) => l.project_id === selectedTask.project_id)
            .sort((a, b) => a.sort_order - b.sort_order)}
          labels={snapshot.labels
            .filter((l) => l.project_id === selectedTask.project_id)
            .sort((a, b) => a.sort_order - b.sort_order)}
          modules={snapshot.modules
            .filter((m) => m.project_id === selectedTask.project_id)
            .sort((a, b) => a.sort_order - b.sort_order)}
          onClose={() => setSelectedTaskId(null)}
          onSave={(taskId, patch) =>
            commitSnapshot((prev) => updateProjectTask(prev, taskId, patch))
          }
          onDelete={(taskId) =>
            commitSnapshot((prev) => deleteProjectTask(prev, taskId))
          }
        />
      )}

      {showSearch && (
        <SearchModal
          snapshot={snapshot}
          onClose={() => setShowSearch(false)}
          onSelectProject={(projectId) => setRoute({ kind: 'project', projectId })}
          onSelectTask={(task) => {
            setRoute({ kind: 'project', projectId: task.project_id });
            setSelectedTaskId(task.id);
          }}
          onSelectPersonalTask={() => setRoute({ kind: 'today' })}
        />
      )}

      {showNewProject && (
        <NewProjectModal
          onClose={() => setShowNewProject(false)}
          onCreate={(input) => {
            const res = createProject(snapshotRef.current, input);
            commitSnapshot(() => res.snapshot);
            setRoute({ kind: 'project', projectId: res.project.id });
          }}
        />
      )}

      {showConflicts && meta.pending_conflicts.length > 0 && (
        <ConflictModal
          conflicts={meta.pending_conflicts}
          isResolving={isSyncing}
          onClose={() => setShowConflicts(false)}
          onResolve={(resolutions) => void handleResolveConflicts(resolutions)}
        />
      )}

      {toast && (
        <div className={`toast ${toast.kind}`} role="status">
          <span>{toast.text}</span>
        </div>
      )}
    </div>
  );
}
export default App;
