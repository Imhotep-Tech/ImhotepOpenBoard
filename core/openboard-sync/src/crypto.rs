use aes_gcm::aead::Aead;
use aes_gcm::{Aes256Gcm, KeyInit, Nonce};
use base64::Engine as _;
use base64::engine::general_purpose::STANDARD as BASE64;
use pbkdf2::pbkdf2_hmac;
use serde::{Deserialize, Serialize};
use sha2::Sha256;

use crate::SyncError;
use crate::types::{SNAPSHOT_FORMAT, SyncSnapshot};

pub const ENVELOPE_FORMAT: &str = "openboard-sync";
pub const ENVELOPE_VERSION: u32 = 1;
pub const KDF_ALGORITHM: &str = "pbkdf2-sha256";
pub const CIPHER_ALGORITHM: &str = "aes-256-gcm";
/// OWASP-recommended PBKDF2-HMAC-SHA256 iteration count.
pub const DEFAULT_PBKDF2_ITERATIONS: u32 = 600_000;
const SALT_LEN: usize = 16;
const NONCE_LEN: usize = 12;
const KEY_LEN: usize = 32;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct KdfParams {
    pub algorithm: String,
    pub iterations: u32,
    pub salt: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct EncryptedEnvelope {
    pub format: String,
    pub version: u32,
    pub kdf: KdfParams,
    pub cipher: String,
    pub nonce: String,
    pub ciphertext: String,
}

/// Encrypts `snapshot` with AES-256-GCM using a key derived from `passphrase` via PBKDF2-HMAC-SHA256.
pub fn encrypt_snapshot(snapshot: &SyncSnapshot, passphrase: &str) -> Result<String, SyncError> {
    encrypt_snapshot_with_iterations(snapshot, passphrase, DEFAULT_PBKDF2_ITERATIONS)
}

/// Same as `encrypt_snapshot` with a caller-chosen iteration count (useful for fast tests).
pub fn encrypt_snapshot_with_iterations(
    snapshot: &SyncSnapshot,
    passphrase: &str,
    iterations: u32,
) -> Result<String, SyncError> {
    if passphrase.is_empty() {
        return Err(SyncError::InvalidPassphrase);
    }
    if iterations == 0 {
        return Err(SyncError::InvalidEnvelope("KDF iterations must be positive.".into()));
    }

    let mut normalized = snapshot.clone();
    normalized.normalize();
    let plaintext = serde_json::to_vec(&normalized).map_err(|e| SyncError::Serialization(e.to_string()))?;

    let mut salt = [0u8; SALT_LEN];
    let mut nonce_bytes = [0u8; NONCE_LEN];
    getrandom::getrandom(&mut salt).map_err(|e| SyncError::Crypto(format!("random salt failed: {e}")))?;
    getrandom::getrandom(&mut nonce_bytes).map_err(|e| SyncError::Crypto(format!("random nonce failed: {e}")))?;

    let mut key = [0u8; KEY_LEN];
    pbkdf2_hmac::<Sha256>(passphrase.as_bytes(), &salt, iterations, &mut key);

    let cipher = Aes256Gcm::new_from_slice(&key).map_err(|e| SyncError::Crypto(e.to_string()))?;
    let nonce = Nonce::from_slice(&nonce_bytes);
    let ciphertext =
        cipher.encrypt(nonce, plaintext.as_ref()).map_err(|_| SyncError::Crypto("encryption failed".into()))?;

    let envelope = EncryptedEnvelope {
        format: ENVELOPE_FORMAT.to_string(),
        version: ENVELOPE_VERSION,
        kdf: KdfParams { algorithm: KDF_ALGORITHM.to_string(), iterations, salt: BASE64.encode(salt) },
        cipher: CIPHER_ALGORITHM.to_string(),
        nonce: BASE64.encode(nonce_bytes),
        ciphertext: BASE64.encode(ciphertext),
    };

    serde_json::to_string_pretty(&envelope).map_err(|e| SyncError::Serialization(e.to_string()))
}

/// Decrypts an `EncryptedEnvelope` JSON string using `passphrase` and returns the normalized `SyncSnapshot`.
pub fn decrypt_snapshot(envelope_json: &str, passphrase: &str) -> Result<SyncSnapshot, SyncError> {
    if passphrase.is_empty() {
        return Err(SyncError::InvalidPassphrase);
    }

    let envelope: EncryptedEnvelope =
        serde_json::from_str(envelope_json).map_err(|e| SyncError::InvalidEnvelope(e.to_string()))?;
    if envelope.format != ENVELOPE_FORMAT {
        return Err(SyncError::InvalidEnvelope(format!("unsupported format '{}'", envelope.format)));
    }
    if envelope.version != ENVELOPE_VERSION {
        return Err(SyncError::InvalidEnvelope(format!("unsupported envelope version {}", envelope.version)));
    }
    if envelope.kdf.algorithm != KDF_ALGORITHM {
        return Err(SyncError::InvalidEnvelope(format!("unsupported KDF '{}'", envelope.kdf.algorithm)));
    }
    if envelope.kdf.iterations == 0 {
        return Err(SyncError::InvalidEnvelope("KDF iterations must be positive.".into()));
    }
    if envelope.cipher != CIPHER_ALGORITHM {
        return Err(SyncError::InvalidEnvelope(format!("unsupported cipher '{}'", envelope.cipher)));
    }

    let salt = BASE64.decode(&envelope.kdf.salt).map_err(|e| SyncError::InvalidEnvelope(format!("bad salt: {e}")))?;
    let nonce_bytes =
        BASE64.decode(&envelope.nonce).map_err(|e| SyncError::InvalidEnvelope(format!("bad nonce: {e}")))?;
    if nonce_bytes.len() != NONCE_LEN {
        return Err(SyncError::InvalidEnvelope(format!("expected {NONCE_LEN}-byte nonce, got {}", nonce_bytes.len())));
    }
    let ciphertext =
        BASE64.decode(&envelope.ciphertext).map_err(|e| SyncError::InvalidEnvelope(format!("bad ciphertext: {e}")))?;

    let mut key = [0u8; KEY_LEN];
    pbkdf2_hmac::<Sha256>(passphrase.as_bytes(), &salt, envelope.kdf.iterations, &mut key);

    let cipher = Aes256Gcm::new_from_slice(&key).map_err(|e| SyncError::Crypto(e.to_string()))?;
    let nonce = Nonce::from_slice(&nonce_bytes);
    let plaintext = cipher.decrypt(nonce, ciphertext.as_ref()).map_err(|_| SyncError::DecryptionFailed)?;

    let mut snapshot: SyncSnapshot = serde_json::from_slice(&plaintext)
        .map_err(|e| SyncError::InvalidEnvelope(format!("bad snapshot JSON: {e}")))?;
    if snapshot.format != SNAPSHOT_FORMAT {
        return Err(SyncError::InvalidEnvelope(format!("unexpected snapshot format '{}'", snapshot.format)));
    }
    snapshot.normalize();
    Ok(snapshot)
}
