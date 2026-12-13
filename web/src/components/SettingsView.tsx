import { useRef, useState } from 'react';
import {
  CheckCircle2,
  Download,
  Eye,
  EyeOff,
  Moon,
  RefreshCw,
  RotateCcw,
  ShieldCheck,
  Sun,
  Upload,
} from 'lucide-react';
import { formatRelativeTime } from '../dates';
import { testGitHubConnection } from '../sync';
import type { GitHubSyncConfig, SyncMeta, SyncSnapshot, ThemePreference } from '../types';

interface SettingsViewProps {
  meta: SyncMeta;
  snapshot: SyncSnapshot;
  theme: ThemePreference;
  isSyncing: boolean;
  onSaveConfig: (config: GitHubSyncConfig) => void;
  onSyncNow: () => void;
  onResetSyncState: () => void;
  onOpenConflicts: () => void;
  onChangeTheme: (theme: ThemePreference) => void;
  onImportSnapshot: (snap: SyncSnapshot) => void;
}

export function SettingsView({
  meta,
  snapshot,
  theme,
  isSyncing,
  onSaveConfig,
  onSyncNow,
  onResetSyncState,
  onOpenConflicts,
  onChangeTheme,
  onImportSnapshot,
}: SettingsViewProps) {
  const [owner, setOwner] = useState(meta.config.owner);
  const [repo, setRepo] = useState(meta.config.repo);
  const [pat, setPat] = useState(meta.config.pat);
  const [passphrase, setPassphrase] = useState(meta.config.passphrase);
  const [autoSync, setAutoSync] = useState(meta.config.autoSync);

  const [showPat, setShowPat] = useState(false);
  const [showPass, setShowPass] = useState(false);
  const [testResult, setTestResult] = useState<{ ok: boolean; text: string } | null>(null);
  const [testing, setTesting] = useState(false);

  const fileInputRef = useRef<HTMLInputElement>(null);

  const currentConfig: GitHubSyncConfig = {
    owner: owner.trim(),
    repo: repo.trim(),
    pat: pat.trim(),
    passphrase,
    autoSync,
  };

  const handleSave = (e: React.FormEvent) => {
    e.preventDefault();
    onSaveConfig(currentConfig);
    setTestResult({ ok: true, text: 'Sync settings saved locally.' });
  };

  const handleTest = async () => {
    setTesting(true);
    setTestResult(null);
    try {
      onSaveConfig(currentConfig);
      const msg = await testGitHubConnection(currentConfig);
      setTestResult({ ok: true, text: msg });
    } catch (err) {
      setTestResult({ ok: false, text: err instanceof Error ? err.message : String(err) });
    } finally {
      setTesting(false);
    }
  };

  const handleExportJSON = () => {
    const blob = new Blob([JSON.stringify(snapshot, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `imhotep-openboard-backup-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const handleImportFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      const parsed = JSON.parse(text) as SyncSnapshot;
      if (!parsed || typeof parsed !== 'object' || !Array.isArray(parsed.projects)) {
        throw new Error('File is not a valid ImhotepOpenBoard snapshot JSON.');
      }
      onImportSnapshot(parsed);
      setTestResult({ ok: true, text: `Imported ${parsed.projects.length} projects and ${parsed.personal_tasks?.length ?? 0} personal tasks.` });
    } catch (err) {
      setTestResult({ ok: false, text: err instanceof Error ? err.message : String(err) });
    } finally {
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  };

  return (
    <div className="page-scroll">
      <div className="page-container" style={{ maxWidth: 740 }}>
        <div className="page-header">
          <div>
            <h1 className="page-title">Settings &amp; Encrypted Sync</h1>
            <p className="page-sub">
              Zero-backend sync via your private GitHub repository. Encrypted client-side with PBKDF2-SHA256 + AES-256-GCM (Rust WASM).
            </p>
          </div>
        </div>

        {/* GitHub Sync Config */}
        <form className="settings-card" onSubmit={handleSave}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <ShieldCheck size={18} color="var(--accent)" />
              <h3>GitHub Encrypted Sync</h3>
            </div>
            <span className="badge">
              Last synced: {formatRelativeTime(meta.last_synced_at)}
            </span>
          </div>

          <div className="grid-2">
            <div className="field-group">
              <label className="field-label">GitHub Owner / Org</label>
              <input
                type="text"
                className="input"
                placeholder="e.g. karimbassem"
                value={owner}
                onChange={(e) => setOwner(e.target.value)}
              />
            </div>
            <div className="field-group">
              <label className="field-label">Repository Name</label>
              <input
                type="text"
                className="input"
                placeholder="e.g. openboard-sync-data"
                value={repo}
                onChange={(e) => setRepo(e.target.value)}
              />
            </div>
          </div>

          <div className="field-group">
            <label className="field-label">Personal Access Token (Contents: Read &amp; Write)</label>
            <div style={{ display: 'flex', gap: 6 }}>
              <input
                type={showPat ? 'text' : 'password'}
                className="input"
                style={{ flex: 1 }}
                placeholder="github_pat_…"
                value={pat}
                onChange={(e) => setPat(e.target.value)}
              />
              <button
                type="button"
                className="btn"
                onClick={() => setShowPat((v) => !v)}
                aria-label="Toggle token visibility"
              >
                {showPat ? <EyeOff size={15} /> : <Eye size={15} />}
              </button>
            </div>
          </div>

          <div className="field-group">
            <label className="field-label">Sync Encryption Passphrase</label>
            <div style={{ display: 'flex', gap: 6 }}>
              <input
                type={showPass ? 'text' : 'password'}
                className="input"
                style={{ flex: 1 }}
                placeholder="Shared passphrase across macOS, Web, and Android"
                value={passphrase}
                onChange={(e) => setPassphrase(e.target.value)}
              />
              <button
                type="button"
                className="btn"
                onClick={() => setShowPass((v) => !v)}
                aria-label="Toggle passphrase visibility"
              >
                {showPass ? <EyeOff size={15} /> : <Eye size={15} />}
              </button>
            </div>
          </div>

          <label style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 13.5, cursor: 'pointer' }}>
            <input
              type="checkbox"
              checked={autoSync}
              onChange={(e) => {
                setAutoSync(e.target.checked);
                onSaveConfig({ ...currentConfig, autoSync: e.target.checked });
              }}
            />
            Auto-sync on focus, reconnect, and ~8s after local edits
          </label>

          {testResult && (
            <div
              className="conflict-box"
              style={{
                borderColor: testResult.ok ? 'var(--success)' : 'var(--danger)',
                color: testResult.ok ? 'var(--success)' : 'var(--danger)',
              }}
            >
              {testResult.text}
            </div>
          )}

          {meta.pending_conflicts.length > 0 && (
            <div
              className="conflict-box"
              style={{
                borderColor: 'var(--warning)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: 10,
              }}
            >
              <span>
                {meta.pending_conflicts.length} unresolved sync conflict
                {meta.pending_conflicts.length === 1 ? '' : 's'} waiting for review.
              </span>
              <button type="button" className="btn btn-primary btn-sm" onClick={onOpenConflicts}>
                Resolve Conflicts
              </button>
            </div>
          )}

          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <button type="submit" className="btn btn-primary">
              <CheckCircle2 size={14} /> Save Settings
            </button>
            <button type="button" className="btn" onClick={handleTest} disabled={testing}>
              {testing ? 'Testing…' : 'Test Connection'}
            </button>
            <button
              type="button"
              className="btn"
              onClick={() => {
                onSaveConfig(currentConfig);
                onSyncNow();
              }}
              disabled={isSyncing}
            >
              <RefreshCw size={14} className={isSyncing ? 'spin' : ''} />{' '}
              {isSyncing ? 'Syncing…' : 'Sync Now'}
            </button>
            <button
              type="button"
              className="btn btn-danger"
              style={{ marginLeft: 'auto' }}
              onClick={onResetSyncState}
            >
              <RotateCcw size={14} /> Reset Sync State
            </button>
          </div>
        </form>

        {/* Appearance */}
        <div className="settings-card">
          <h3>Appearance</h3>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
            <div>
              <div style={{ fontSize: 13.5, fontWeight: 500 }}>Theme</div>
              <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                ImhotepOpenBoard Black &amp; Yellow accent in Dark or Light mode.
              </div>
            </div>
            <div className="tabs">
              <button
                type="button"
                className={`tab-btn ${theme === 'dark' ? 'active' : ''}`}
                onClick={() => onChangeTheme('dark')}
              >
                <Moon size={14} /> Dark
              </button>
              <button
                type="button"
                className={`tab-btn ${theme === 'light' ? 'active' : ''}`}
                onClick={() => onChangeTheme('light')}
              >
                <Sun size={14} /> Light
              </button>
            </div>
          </div>
        </div>

        {/* Local Backup */}
        <div className="settings-card">
          <h3>Local JSON Backup</h3>
          <p style={{ margin: 0, fontSize: 13, color: 'var(--text-muted)' }}>
            Export your entire IndexedDB snapshot as JSON or import a backup file.
          </p>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <button type="button" className="btn" onClick={handleExportJSON}>
              <Download size={14} /> Export JSON Backup
            </button>
            <button
              type="button"
              className="btn"
              onClick={() => fileInputRef.current?.click()}
            >
              <Upload size={14} /> Import JSON Backup
            </button>
            <input
              ref={fileInputRef}
              type="file"
              accept="application/json,.json"
              style={{ display: 'none' }}
              onChange={handleImportFile}
            />
          </div>
        </div>
      </div>
    </div>
  );
}
