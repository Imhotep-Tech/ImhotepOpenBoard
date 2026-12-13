import { defaultSyncMeta, emptySnapshot, type SyncMeta, type SyncSnapshot } from './types';

const DB_NAME = 'imhotep-openboard';
const DB_VERSION = 1;
const STORE_NAME = 'kv';

const KEY_SNAPSHOT = 'snapshot';
const KEY_SYNC_META = 'sync_meta';

function openDB(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error ?? new Error('Failed to open IndexedDB'));
  });
}

async function getKV<T>(key: string): Promise<T | null> {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readonly');
    const store = tx.objectStore(STORE_NAME);
    const req = store.get(key);
    req.onsuccess = () => resolve((req.result as T | undefined) ?? null);
    req.onerror = () => reject(req.error ?? new Error(`Failed to read key ${key}`));
    tx.oncomplete = () => db.close();
  });
}

async function setKV<T>(key: string, value: T): Promise<void> {
  const db = await openDB();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    const req = store.put(value, key);
    req.onerror = () => reject(req.error ?? new Error(`Failed to write key ${key}`));
    tx.oncomplete = () => {
      db.close();
      resolve();
    };
    tx.onerror = () => {
      db.close();
      reject(tx.error ?? new Error(`Transaction failed for key ${key}`));
    };
  });
}

export async function loadSnapshot(): Promise<SyncSnapshot> {
  const stored = await getKV<SyncSnapshot>(KEY_SNAPSHOT);
  if (!stored) {
    return emptySnapshot();
  }
  return {
    ...emptySnapshot(stored.exported_at),
    ...stored,
    projects: stored.projects ?? [],
    lanes: stored.lanes ?? [],
    labels: stored.labels ?? [],
    cycles: stored.cycles ?? [],
    modules: stored.modules ?? [],
    tasks: stored.tasks ?? [],
    personal_tasks: stored.personal_tasks ?? [],
    pins: stored.pins ?? [],
    history: stored.history ?? [],
    tombstones: stored.tombstones ?? {},
  };
}

export async function saveSnapshot(snapshot: SyncSnapshot): Promise<void> {
  await setKV(KEY_SNAPSHOT, snapshot);
}

export async function loadSyncMeta(): Promise<SyncMeta> {
  const stored = await getKV<SyncMeta>(KEY_SYNC_META);
  const def = defaultSyncMeta();
  if (!stored) return def;
  return {
    ...def,
    ...stored,
    pending_conflicts: stored.pending_conflicts ?? [],
    config: {
      ...def.config,
      ...(stored.config ?? {}),
    },
  };
}

export async function saveSyncMeta(meta: SyncMeta): Promise<void> {
  await setKV(KEY_SYNC_META, meta);
}

export async function clearAllData(): Promise<void> {
  await saveSnapshot(emptySnapshot());
  await saveSyncMeta(defaultSyncMeta());
}
