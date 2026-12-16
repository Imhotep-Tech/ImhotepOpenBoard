use openboard_sync::{
    ConflictResolution, SyncConflict, SyncSnapshot, apply_resolutions, decrypt_snapshot, encrypt_snapshot,
    merge_snapshots,
};
use wasm_bindgen::prelude::*;

fn encrypt_snapshot_json_inner(snapshot_json: &str, passphrase: &str) -> Result<String, String> {
    let snapshot: SyncSnapshot =
        serde_json::from_str(snapshot_json).map_err(|e| format!("Invalid snapshot JSON: {e}"))?;
    encrypt_snapshot(&snapshot, passphrase).map_err(|e| e.to_string())
}

fn decrypt_snapshot_json_inner(envelope_json: &str, passphrase: &str) -> Result<String, String> {
    let snapshot = decrypt_snapshot(envelope_json, passphrase).map_err(|e| e.to_string())?;
    serde_json::to_string(&snapshot).map_err(|e| format!("Failed to serialize snapshot: {e}"))
}

fn merge_snapshots_json_inner(
    base_json: Option<String>,
    local_json: &str,
    remote_json: &str,
) -> Result<String, String> {
    let base: Option<SyncSnapshot> = match base_json {
        Some(raw) if !raw.trim().is_empty() => {
            Some(serde_json::from_str(&raw).map_err(|e| format!("Invalid base snapshot JSON: {e}"))?)
        }
        _ => None,
    };
    let local: SyncSnapshot =
        serde_json::from_str(local_json).map_err(|e| format!("Invalid local snapshot JSON: {e}"))?;
    let remote: SyncSnapshot =
        serde_json::from_str(remote_json).map_err(|e| format!("Invalid remote snapshot JSON: {e}"))?;

    let result = merge_snapshots(base.as_ref(), &local, &remote);
    serde_json::to_string(&result).map_err(|e| format!("Failed to serialize merge result: {e}"))
}

fn apply_resolutions_json_inner(
    merged_json: &str,
    local_json: &str,
    remote_json: &str,
    conflicts_json: &str,
    resolutions_json: &str,
) -> Result<String, String> {
    let merged: SyncSnapshot =
        serde_json::from_str(merged_json).map_err(|e| format!("Invalid merged snapshot JSON: {e}"))?;
    let local: SyncSnapshot =
        serde_json::from_str(local_json).map_err(|e| format!("Invalid local snapshot JSON: {e}"))?;
    let remote: SyncSnapshot =
        serde_json::from_str(remote_json).map_err(|e| format!("Invalid remote snapshot JSON: {e}"))?;
    let conflicts: Vec<SyncConflict> =
        serde_json::from_str(conflicts_json).map_err(|e| format!("Invalid conflicts JSON: {e}"))?;
    let resolutions: Vec<ConflictResolution> =
        serde_json::from_str(resolutions_json).map_err(|e| format!("Invalid resolutions JSON: {e}"))?;

    let resolved = apply_resolutions(&merged, &local, &remote, &conflicts, &resolutions).map_err(|e| e.to_string())?;
    serde_json::to_string(&resolved).map_err(|e| format!("Failed to serialize resolved snapshot: {e}"))
}

/// Encrypts a `SyncSnapshot` JSON string into an `EncryptedEnvelope` JSON string (AES-256-GCM + PBKDF2-HMAC-SHA256).
#[wasm_bindgen]
pub fn encrypt_snapshot_json(snapshot_json: &str, passphrase: &str) -> Result<String, JsValue> {
    encrypt_snapshot_json_inner(snapshot_json, passphrase).map_err(|e| JsValue::from_str(&e))
}

/// Decrypts an `EncryptedEnvelope` JSON string back into a normalized `SyncSnapshot` JSON string.
#[wasm_bindgen]
pub fn decrypt_snapshot_json(envelope_json: &str, passphrase: &str) -> Result<String, JsValue> {
    decrypt_snapshot_json_inner(envelope_json, passphrase).map_err(|e| JsValue::from_str(&e))
}

/// Performs a 3-way field-level merge of `local_json` and `remote_json` against an optional `base_json`,
/// returning a `MergeResult` JSON string (`{ "merged": SyncSnapshot, "conflicts": SyncConflict[] }`).
#[wasm_bindgen]
pub fn merge_snapshots_json(base_json: Option<String>, local_json: &str, remote_json: &str) -> Result<String, JsValue> {
    merge_snapshots_json_inner(base_json, local_json, remote_json).map_err(|e| JsValue::from_str(&e))
}

/// Applies user conflict resolutions (`ConflictResolution[]`) to a tentative merged snapshot,
/// returning the resolved `SyncSnapshot` JSON string.
#[wasm_bindgen]
pub fn apply_resolutions_json(
    merged_json: &str,
    local_json: &str,
    remote_json: &str,
    conflicts_json: &str,
    resolutions_json: &str,
) -> Result<String, JsValue> {
    apply_resolutions_json_inner(merged_json, local_json, remote_json, conflicts_json, resolutions_json)
        .map_err(|e| JsValue::from_str(&e))
}

#[cfg(test)]
mod tests {
    use openboard_sync::{ConflictChoice, MergeResult, SyncPersonalTask, encrypt_snapshot_with_iterations};

    use super::*;

    fn sample_personal_task(id: &str, title: &str, date: &str) -> SyncPersonalTask {
        SyncPersonalTask {
            id: id.to_string(),
            title: title.to_string(),
            notes: String::new(),
            scheduled_date: date.to_string(),
            priority: "none".to_string(),
            category_id: None,
            routine_id: None,
            sort_order: 0,
            created_at: 1_700_000_000_000,
            completed_at: None,
        }
    }

    #[test]
    fn decrypt_json_roundtrip_matches_openboard_sync() {
        let mut snap = SyncSnapshot::empty(1_700_000_000_000);
        snap.personal_tasks.push(sample_personal_task("pt-1", "Buy coffee", "2026-12-13"));
        let envelope = encrypt_snapshot_with_iterations(&snap, "secret-pass", 1_000).unwrap();
        let decrypted_json = decrypt_snapshot_json_inner(&envelope, "secret-pass").unwrap();
        let decrypted: SyncSnapshot = serde_json::from_str(&decrypted_json).unwrap();
        assert_eq!(decrypted.personal_tasks.len(), 1);
        assert_eq!(decrypted.personal_tasks[0].title, "Buy coffee");
    }

    #[test]
    fn merge_and_resolve_json_roundtrip() {
        let mut base = SyncSnapshot::empty(100);
        base.personal_tasks.push(sample_personal_task("pt-1", "Draft", "2026-12-13"));

        let mut local = base.clone();
        local.exported_at = 200;
        local.personal_tasks[0].title = "Draft (local)".to_string();

        let mut remote = base.clone();
        remote.exported_at = 250;
        remote.personal_tasks[0].title = "Draft (remote)".to_string();

        let merge_json = merge_snapshots_json_inner(
            Some(serde_json::to_string(&base).unwrap()),
            &serde_json::to_string(&local).unwrap(),
            &serde_json::to_string(&remote).unwrap(),
        )
        .unwrap();
        let merged: MergeResult = serde_json::from_str(&merge_json).unwrap();
        assert_eq!(merged.conflicts.len(), 1);

        let resolutions = vec![ConflictResolution {
            conflict_id: merged.conflicts[0].id.clone(),
            choice: ConflictChoice::UseCustom("Draft (merged)".to_string()),
        }];

        let resolved_json = apply_resolutions_json_inner(
            &serde_json::to_string(&merged.merged).unwrap(),
            &serde_json::to_string(&local).unwrap(),
            &serde_json::to_string(&remote).unwrap(),
            &serde_json::to_string(&merged.conflicts).unwrap(),
            &serde_json::to_string(&resolutions).unwrap(),
        )
        .unwrap();
        let resolved: SyncSnapshot = serde_json::from_str(&resolved_json).unwrap();
        assert_eq!(resolved.personal_tasks[0].title, "Draft (merged)");
    }
}
