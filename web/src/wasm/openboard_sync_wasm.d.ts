/* tslint:disable */
/* eslint-disable */

/**
 * Applies user conflict resolutions (`ConflictResolution[]`) to a tentative merged snapshot,
 * returning the resolved `SyncSnapshot` JSON string.
 */
export function apply_resolutions_json(merged_json: string, local_json: string, remote_json: string, conflicts_json: string, resolutions_json: string): string;

/**
 * Decrypts an `EncryptedEnvelope` JSON string back into a normalized `SyncSnapshot` JSON string.
 */
export function decrypt_snapshot_json(envelope_json: string, passphrase: string): string;

/**
 * Encrypts a `SyncSnapshot` JSON string into an `EncryptedEnvelope` JSON string (AES-256-GCM + PBKDF2-HMAC-SHA256).
 */
export function encrypt_snapshot_json(snapshot_json: string, passphrase: string): string;

/**
 * Performs a 3-way field-level merge of `local_json` and `remote_json` against an optional `base_json`,
 * returning a `MergeResult` JSON string (`{ "merged": SyncSnapshot, "conflicts": SyncConflict[] }`).
 */
export function merge_snapshots_json(base_json: string | null | undefined, local_json: string, remote_json: string): string;

export type InitInput = RequestInfo | URL | Response | BufferSource | WebAssembly.Module;

export interface InitOutput {
    readonly memory: WebAssembly.Memory;
    readonly apply_resolutions_json: (a: number, b: number, c: number, d: number, e: number, f: number, g: number, h: number, i: number, j: number) => [number, number, number, number];
    readonly decrypt_snapshot_json: (a: number, b: number, c: number, d: number) => [number, number, number, number];
    readonly encrypt_snapshot_json: (a: number, b: number, c: number, d: number) => [number, number, number, number];
    readonly merge_snapshots_json: (a: number, b: number, c: number, d: number, e: number, f: number) => [number, number, number, number];
    readonly __wbindgen_exn_store: (a: number) => void;
    readonly __externref_table_alloc: () => number;
    readonly __wbindgen_externrefs: WebAssembly.Table;
    readonly __wbindgen_malloc: (a: number, b: number) => number;
    readonly __wbindgen_realloc: (a: number, b: number, c: number, d: number) => number;
    readonly __wbindgen_free: (a: number, b: number, c: number) => void;
    readonly __externref_table_dealloc: (a: number) => void;
    readonly __wbindgen_start: () => void;
}

export type SyncInitInput = BufferSource | WebAssembly.Module;

/**
 * Instantiates the given `module`, which can either be bytes or
 * a precompiled `WebAssembly.Module`.
 *
 * @param {{ module: SyncInitInput }} module - Passing `SyncInitInput` directly is deprecated.
 *
 * @returns {InitOutput}
 */
export function initSync(module: { module: SyncInitInput } | SyncInitInput): InitOutput;

/**
 * If `module_or_path` is {RequestInfo} or {URL}, makes a request and
 * for everything else, calls `WebAssembly.instantiate` directly.
 *
 * @param {{ module_or_path: InitInput | Promise<InitInput> }} module_or_path - Passing `InitInput` directly is deprecated.
 *
 * @returns {Promise<InitOutput>}
 */
export default function __wbg_init (module_or_path?: { module_or_path: InitInput | Promise<InitInput> } | InitInput | Promise<InitInput>): Promise<InitOutput>;
