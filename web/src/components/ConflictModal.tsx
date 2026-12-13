import { useState } from 'react';
import { AlertTriangle, X } from 'lucide-react';
import type { ConflictChoice, ConflictResolution, SyncConflict } from '../types';

interface ConflictModalProps {
  conflicts: SyncConflict[];
  isResolving: boolean;
  onClose: () => void;
  onResolve: (resolutions: ConflictResolution[]) => void;
}

const CUSTOM_ALLOWED_FIELDS = new Set([
  'title',
  'notes',
  'name',
  'description',
  'due_date',
  'today_date',
  'scheduled_date',
  'key',
  'icon',
  'color',
]);

export function ConflictModal({
  conflicts,
  isResolving,
  onClose,
  onResolve,
}: ConflictModalProps) {
  const [choices, setChoices] = useState<Record<string, 'local' | 'remote' | 'custom'>>(() => {
    const init: Record<string, 'local' | 'remote' | 'custom'> = {};
    for (const c of conflicts) init[c.id] = 'local';
    return init;
  });

  const [customValues, setCustomValues] = useState<Record<string, string>>(() => {
    const init: Record<string, string> = {};
    for (const c of conflicts) init[c.id] = c.local_value ?? c.remote_value ?? '';
    return init;
  });

  const handleApply = () => {
    const resolutions: ConflictResolution[] = conflicts.map((c) => {
      const pick = choices[c.id] ?? 'local';
      let choice: ConflictChoice;
      if (pick === 'remote') {
        choice = { choice: 'use_remote' };
      } else if (pick === 'custom') {
        choice = { choice: 'use_custom', value: customValues[c.id] ?? '' };
      } else {
        choice = { choice: 'use_local' };
      }
      return { conflict_id: c.id, choice };
    });
    onResolve(resolutions);
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-panel wide" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <AlertTriangle size={18} color="var(--warning)" />
            <h2 className="modal-title">
              Resolve Sync Conflicts ({conflicts.length})
            </h2>
          </div>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>

        <div className="modal-body">
          <p style={{ margin: 0, fontSize: 13, color: 'var(--text-muted)' }}>
            Both this device and another device modified the same field since your last sync. Choose which value to keep for each conflict, then push the merged snapshot to GitHub.
          </p>

          {conflicts.map((conflict) => {
            const pick = choices[conflict.id] ?? 'local';
            const canCustom =
              conflict.kind === 'field_conflict' && CUSTOM_ALLOWED_FIELDS.has(conflict.field);

            return (
              <div key={conflict.id} className="conflict-card">
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                  <div>
                    <strong>{conflict.entity_label}</strong>{' '}
                    <span className="badge">{conflict.entity_kind}</span>{' '}
                    <span className="badge badge-warn">{conflict.field}</span>
                  </div>
                  <span style={{ fontSize: 11.5, color: 'var(--text-dim)' }}>
                    {conflict.kind === 'delete_vs_edit' ? 'Delete vs Edit' : 'Field Conflict'}
                  </span>
                </div>

                {conflict.base_value !== null && (
                  <div style={{ fontSize: 12, color: 'var(--text-dim)' }}>
                    <strong>Last synced (Base):</strong> {conflict.base_value || '(empty)'}
                  </div>
                )}

                <div className="grid-2">
                  <div
                    className={`conflict-box ${pick === 'local' ? 'selected' : ''}`}
                    style={{ cursor: 'pointer' }}
                    onClick={() => setChoices((prev) => ({ ...prev, [conflict.id]: 'local' }))}
                  >
                    <div style={{ fontWeight: 600, marginBottom: 4 }}>Local (This Device)</div>
                    <div>{conflict.local_value ?? '(deleted / empty)'}</div>
                  </div>

                  <div
                    className={`conflict-box ${pick === 'remote' ? 'selected' : ''}`}
                    style={{ cursor: 'pointer' }}
                    onClick={() => setChoices((prev) => ({ ...prev, [conflict.id]: 'remote' }))}
                  >
                    <div style={{ fontWeight: 600, marginBottom: 4 }}>Remote (GitHub)</div>
                    <div>{conflict.remote_value ?? '(deleted / empty)'}</div>
                  </div>
                </div>

                <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                  <button
                    type="button"
                    className={`chip-btn ${pick === 'local' ? 'active' : ''}`}
                    onClick={() => setChoices((prev) => ({ ...prev, [conflict.id]: 'local' }))}
                  >
                    Keep Local
                  </button>
                  <button
                    type="button"
                    className={`chip-btn ${pick === 'remote' ? 'active' : ''}`}
                    onClick={() => setChoices((prev) => ({ ...prev, [conflict.id]: 'remote' }))}
                  >
                    Keep Remote
                  </button>
                  {canCustom && (
                    <button
                      type="button"
                      className={`chip-btn ${pick === 'custom' ? 'active' : ''}`}
                      onClick={() => setChoices((prev) => ({ ...prev, [conflict.id]: 'custom' }))}
                    >
                      Custom
                    </button>
                  )}
                </div>

                {canCustom && pick === 'custom' && (
                  <textarea
                    className="textarea"
                    style={{ minHeight: 70 }}
                    value={customValues[conflict.id] ?? ''}
                    onChange={(e) =>
                      setCustomValues((prev) => ({ ...prev, [conflict.id]: e.target.value }))
                    }
                    placeholder="Enter custom merged value…"
                  />
                )}
              </div>
            );
          })}
        </div>

        <div className="modal-footer">
          <button type="button" className="btn" onClick={onClose} disabled={isResolving}>
            Cancel
          </button>
          <button
            type="button"
            className="btn btn-primary"
            onClick={handleApply}
            disabled={isResolving}
          >
            {isResolving ? 'Applying & Pushing…' : 'Apply Resolutions & Push'}
          </button>
        </div>
      </div>
    </div>
  );
}
