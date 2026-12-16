pub mod crypto;
pub mod merge;
pub mod types;

pub use crypto::{
    CIPHER_ALGORITHM, DEFAULT_PBKDF2_ITERATIONS, ENVELOPE_FORMAT, ENVELOPE_VERSION, EncryptedEnvelope, KDF_ALGORITHM,
    KdfParams, decrypt_snapshot, encrypt_snapshot, encrypt_snapshot_with_iterations,
};
pub use merge::{apply_resolutions, merge_snapshots};
pub use types::{
    ConflictChoice, ConflictEntityKind, ConflictKind, ConflictResolution, MergeResult, SNAPSHOT_FORMAT,
    SNAPSHOT_VERSION, SyncConflict, SyncCycle, SyncLabel, SyncLane, SyncModule, SyncPersonalTask, SyncPin, SyncProject,
    SyncRoutine, SyncSnapshot, SyncTask, SyncTaskChange, SyncTodayCategory, tombstone_key,
};

#[derive(Debug, thiserror::Error)]
pub enum SyncError {
    #[error("Sync passphrase cannot be empty.")]
    InvalidPassphrase,
    #[error("Could not decrypt remote sync data. Check your sync passphrase.")]
    DecryptionFailed,
    #[error("Invalid sync envelope: {0}")]
    InvalidEnvelope(String),
    #[error("Encryption error: {0}")]
    Crypto(String),
    #[error("Serialization error: {0}")]
    Serialization(String),
    #[error("Invalid conflict resolution: {0}")]
    InvalidResolution(String),
}
