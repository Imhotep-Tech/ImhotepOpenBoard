import initWasm, {
  apply_resolutions_json,
  decrypt_snapshot_json,
  encrypt_snapshot_json,
  merge_snapshots_json,
} from './wasm/openboard_sync_wasm';
import { normalizeSnapshot, snapshotsEqualIgnoringTimestamp } from './store';
import type {
  ConflictResolution,
  GitHubSyncConfig,
  MergeResult,
  SyncConflict,
  SyncMeta,
  SyncSnapshot,
} from './types';

const REMOTE_FILE_PATH = 'openboard.enc.json';

let wasmReady: Promise<void> | null = null;

export function ensureWasm(): Promise<void> {
  if (!wasmReady) {
    wasmReady = initWasm().then(() => undefined);
  }
  return wasmReady;
}

export class GitHubSyncError extends Error {
  readonly code: 'invalid_config' | 'unauthorized' | 'forbidden' | 'not_found' | 'conflict' | 'offline' | 'api';
  readonly status?: number;

  constructor(
    code: GitHubSyncError['code'],
    message: string,
    status?: number,
  ) {
    super(message);
    this.name = 'GitHubSyncError';
    this.code = code;
    this.status = status;
  }
}

export function utf8ToBase64(text: string): string {
  const bytes = new TextEncoder().encode(text);
  let binary = '';
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    const chunk = bytes.subarray(i, i + chunkSize);
    binary += String.fromCharCode(...chunk);
  }
  return btoa(binary);
}

export function base64ToUtf8(b64: string): string {
  const cleaned = b64.replace(/[\r\n\s]/g, '');
  const binary = atob(cleaned);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return new TextDecoder('utf-8').decode(bytes);
}

function validateConfig(config: GitHubSyncConfig, requirePassphrase = true): { owner: string; repo: string; pat: string } {
  const owner = config.owner.trim();
  const repo = config.repo.trim();
  const pat = config.pat.trim();
  if (!owner || !repo) {
    throw new GitHubSyncError('invalid_config', 'Enter both GitHub owner and repository name.');
  }
  if (!pat) {
    throw new GitHubSyncError('invalid_config', 'Enter a GitHub Personal Access Token (PAT).');
  }
  if (requirePassphrase && !config.passphrase) {
    throw new GitHubSyncError('invalid_config', 'Enter a sync encryption passphrase.');
  }
  return { owner, repo, pat };
}

function githubHeaders(pat: string, hasBody = false): HeadersInit {
  const headers: Record<string, string> = {
    Authorization: `Bearer ${pat}`,
    Accept: 'application/vnd.github+json',
    'X-GitHub-Api-Version': '2022-11-28',
  };
  if (hasBody) {
    headers['Content-Type'] = 'application/json';
  }
  return headers;
}

async function parseErrorMessage(res: Response): Promise<string> {
  try {
    const body = (await res.json()) as { message?: string };
    return body.message ?? '';
  } catch {
    return '';
  }
}

async function checkResponse(res: Response, missingMeansRepoNotFound: boolean): Promise<void> {
  if (res.ok) return;
  const msg = await parseErrorMessage(res);
  if (res.status === 401) {
    throw new GitHubSyncError(
      'unauthorized',
      'GitHub rejected the Personal Access Token. Check that it is valid and has Contents read/write access.',
      401,
    );
  }
  if (res.status === 403) {
    throw new GitHubSyncError(
      'forbidden',
      msg ? `GitHub denied access: ${msg}` : 'GitHub denied access. Ensure the token has Contents read/write permission.',
      403,
    );
  }
  if (res.status === 404 && missingMeansRepoNotFound) {
    throw new GitHubSyncError(
      'not_found',
      'Repository not found, or the token does not have access to it.',
      404,
    );
  }
  if (res.status === 409) {
    throw new GitHubSyncError('conflict', 'Remote file changed while syncing. Retrying merge…', 409);
  }
  throw new GitHubSyncError(
    'api',
    msg ? `GitHub API error (${res.status}): ${msg}` : `GitHub API returned HTTP ${res.status}.`,
    res.status,
  );
}

async function safeFetch(url: string, init: RequestInit): Promise<Response> {
  try {
    return await fetch(url, { ...init, cache: 'no-store' });
  } catch {
    throw new GitHubSyncError(
      'offline',
      'You appear to be offline. Changes are saved locally and will sync when you reconnect.',
    );
  }
}

export async function testGitHubConnection(config: GitHubSyncConfig): Promise<string> {
  const { owner, repo, pat } = validateConfig(config, false);
  const res = await safeFetch(
    `https://api.github.com/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}`,
    { method: 'GET', headers: githubHeaders(pat) },
  );
  await checkResponse(res, true);
  try {
    const info = (await res.json()) as { full_name?: string; private?: boolean };
    const vis = info.private ? 'private' : 'public';
    return `Connected to ${info.full_name ?? `${owner}/${repo}`} (${vis}).`;
  } catch {
    return `Connected to ${owner}/${repo}.`;
  }
}

interface RemoteSyncFile {
  content: string;
  sha: string;
}

async function fetchRemoteFile(config: GitHubSyncConfig): Promise<RemoteSyncFile | null> {
  const { owner, repo, pat } = validateConfig(config, false);
  const res = await safeFetch(
    `https://api.github.com/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/contents/${REMOTE_FILE_PATH}`,
    { method: 'GET', headers: githubHeaders(pat) },
  );
  if (res.status === 404) {
    return null;
  }
  await checkResponse(res, false);
  const data = (await res.json()) as { content?: string; sha?: string };
  if (!data.content || !data.sha) {
    throw new GitHubSyncError('api', 'GitHub response was missing file content or SHA.');
  }
  return { content: base64ToUtf8(data.content), sha: data.sha };
}

async function putRemoteFile(
  config: GitHubSyncConfig,
  content: string,
  sha: string | null,
  message = 'Sync encrypted OpenBoard snapshot',
): Promise<string> {
  const { owner, repo, pat } = validateConfig(config, false);
  const body: { message: string; content: string; sha?: string } = {
    message,
    content: utf8ToBase64(content),
  };
  if (sha) {
    body.sha = sha;
  }
  const res = await safeFetch(
    `https://api.github.com/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}/contents/${REMOTE_FILE_PATH}`,
    {
      method: 'PUT',
      headers: githubHeaders(pat, true),
      body: JSON.stringify(body),
    },
  );
  await checkResponse(res, true);
  const parsed = (await res.json()) as { content?: { sha?: string } };
  if (!parsed.content?.sha) {
    throw new GitHubSyncError('api', 'GitHub PUT response was missing the new blob SHA.');
  }
  return parsed.content.sha;
}

export function isSyncConfigured(config: GitHubSyncConfig): boolean {
  return Boolean(config.owner.trim() && config.repo.trim() && config.pat.trim() && config.passphrase);
}

export interface SyncOutcome {
  status: 'synced' | 'conflicts';
  snapshot: SyncSnapshot;
  meta: SyncMeta;
  conflicts: SyncConflict[];
  pushed: boolean;
}

export async function runSyncNow(localSnapshot: SyncSnapshot, meta: SyncMeta): Promise<SyncOutcome> {
  const { config } = meta;
  validateConfig(config, true);
  await ensureWasm();

  const maxAttempts = 3;
  let currentLocal = normalizeSnapshot(localSnapshot);
  let currentMeta = { ...meta };

  for (let attempt = 0; attempt < maxAttempts; attempt++) {
    const remoteFile = await fetchRemoteFile(config);

    if (!remoteFile) {
      // First push to a fresh repo.
      const encrypted = encrypt_snapshot_json(JSON.stringify(currentLocal), config.passphrase);
      try {
        const newSha = await putRemoteFile(config, encrypted, null);
        const now = Date.now();
        const nextMeta: SyncMeta = {
          ...currentMeta,
          base_snapshot: currentLocal,
          last_remote_sha: newSha,
          last_synced_at: now,
          pending_remote_snapshot: null,
          pending_remote_sha: null,
          pending_conflicts: [],
        };
        return { status: 'synced', snapshot: currentLocal, meta: nextMeta, conflicts: [], pushed: true };
      } catch (err) {
        if (err instanceof GitHubSyncError && err.code === 'conflict' && attempt < maxAttempts - 1) {
          continue;
        }
        throw err;
      }
    }

    // Remote file exists -> decrypt and 3-way merge via Rust WASM.
    const remoteSnapshot = JSON.parse(
      decrypt_snapshot_json(remoteFile.content, config.passphrase),
    ) as SyncSnapshot;

    const baseJson = currentMeta.base_snapshot ? JSON.stringify(currentMeta.base_snapshot) : null;
    const mergeResult = JSON.parse(
      merge_snapshots_json(baseJson, JSON.stringify(currentLocal), JSON.stringify(remoteSnapshot)),
    ) as MergeResult;

    if (mergeResult.conflicts.length > 0) {
      const nextMeta: SyncMeta = {
        ...currentMeta,
        pending_remote_snapshot: remoteSnapshot,
        pending_remote_sha: remoteFile.sha,
        pending_conflicts: mergeResult.conflicts,
      };
      return {
        status: 'conflicts',
        snapshot: currentLocal,
        meta: nextMeta,
        conflicts: mergeResult.conflicts,
        pushed: false,
      };
    }

    const merged = normalizeSnapshot(mergeResult.merged);
    const needsPush = !snapshotsEqualIgnoringTimestamp(remoteSnapshot, merged);

    if (!needsPush) {
      const now = Date.now();
      const nextMeta: SyncMeta = {
        ...currentMeta,
        base_snapshot: merged,
        last_remote_sha: remoteFile.sha,
        last_synced_at: now,
        pending_remote_snapshot: null,
        pending_remote_sha: null,
        pending_conflicts: [],
      };
      return { status: 'synced', snapshot: merged, meta: nextMeta, conflicts: [], pushed: false };
    }

    const encrypted = encrypt_snapshot_json(JSON.stringify(merged), config.passphrase);
    try {
      const newSha = await putRemoteFile(config, encrypted, remoteFile.sha);
      const now = Date.now();
      const nextMeta: SyncMeta = {
        ...currentMeta,
        base_snapshot: merged,
        last_remote_sha: newSha,
        last_synced_at: now,
        pending_remote_snapshot: null,
        pending_remote_sha: null,
        pending_conflicts: [],
      };
      return { status: 'synced', snapshot: merged, meta: nextMeta, conflicts: [], pushed: true };
    } catch (err) {
      if (err instanceof GitHubSyncError && err.code === 'conflict' && attempt < maxAttempts - 1) {
        currentLocal = merged;
        continue;
      }
      throw err;
    }
  }

  throw new GitHubSyncError('conflict', 'Sync could not finish after multiple concurrent updates. Try again.');
}

export async function resolveSyncConflicts(
  localSnapshot: SyncSnapshot,
  meta: SyncMeta,
  resolutions: ConflictResolution[],
): Promise<SyncOutcome> {
  validateConfig(meta.config, true);
  if (!meta.pending_remote_snapshot) {
    throw new Error('There are no pending sync conflicts to resolve.');
  }
  await ensureWasm();

  const localNorm = normalizeSnapshot(localSnapshot);
  const remoteNorm = normalizeSnapshot(meta.pending_remote_snapshot);
  const baseJson = meta.base_snapshot ? JSON.stringify(meta.base_snapshot) : null;

  const mergeResult = JSON.parse(
    merge_snapshots_json(baseJson, JSON.stringify(localNorm), JSON.stringify(remoteNorm)),
  ) as MergeResult;

  const resolved = normalizeSnapshot(
    JSON.parse(
      apply_resolutions_json(
        JSON.stringify(mergeResult.merged),
        JSON.stringify(localNorm),
        JSON.stringify(remoteNorm),
        JSON.stringify(mergeResult.conflicts),
        JSON.stringify(resolutions),
      ),
    ) as SyncSnapshot,
  );

  const encrypted = encrypt_snapshot_json(JSON.stringify(resolved), meta.config.passphrase);

  try {
    const newSha = await putRemoteFile(meta.config, encrypted, meta.pending_remote_sha);
    const now = Date.now();
    const nextMeta: SyncMeta = {
      ...meta,
      base_snapshot: resolved,
      last_remote_sha: newSha,
      last_synced_at: now,
      pending_remote_snapshot: null,
      pending_remote_sha: null,
      pending_conflicts: [],
    };
    return { status: 'synced', snapshot: resolved, meta: nextMeta, conflicts: [], pushed: true };
  } catch (err) {
    if (err instanceof GitHubSyncError && err.code === 'conflict') {
      // Remote moved again while the user was resolving; run a fresh sync with the resolved local state.
      const clearedMeta: SyncMeta = {
        ...meta,
        pending_remote_snapshot: null,
        pending_remote_sha: null,
        pending_conflicts: [],
      };
      return runSyncNow(resolved, clearedMeta);
    }
    throw err;
  }
}

export async function reconcileConcurrentSnapshot(
  baseAtSyncStart: SyncSnapshot,
  currentLocal: SyncSnapshot,
  syncedSnapshot: SyncSnapshot,
): Promise<{ snapshot: SyncSnapshot; hasConflicts: boolean }> {
  await ensureWasm();
  const mergeResult = JSON.parse(
    merge_snapshots_json(
      JSON.stringify(normalizeSnapshot(baseAtSyncStart)),
      JSON.stringify(normalizeSnapshot(currentLocal)),
      JSON.stringify(normalizeSnapshot(syncedSnapshot)),
    ),
  ) as MergeResult;
  if (mergeResult.conflicts.length > 0) {
    return { snapshot: currentLocal, hasConflicts: true };
  }
  return { snapshot: normalizeSnapshot(mergeResult.merged), hasConflicts: false };
}

export function resetSyncMetadata(meta: SyncMeta): SyncMeta {
  return {
    ...meta,
    base_snapshot: null,
    last_remote_sha: null,
    last_synced_at: null,
    pending_remote_snapshot: null,
    pending_remote_sha: null,
    pending_conflicts: [],
  };
}
