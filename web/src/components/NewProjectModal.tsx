import { useState } from 'react';
import { X } from 'lucide-react';

interface NewProjectModalProps {
  onClose: () => void;
  onCreate: (input: { name: string; key: string; icon: string; notes: string }) => void;
}

const ICONS = ['📁', '🚀', '⚡', '🛠️', '📱', '🌐', '🧠', '🎯', '📦', '🔥'];

export function NewProjectModal({ onClose, onCreate }: NewProjectModalProps) {
  const [name, setName] = useState('');
  const [key, setKey] = useState('');
  const [icon, setIcon] = useState('🚀');
  const [notes, setNotes] = useState('');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) return;
    onCreate({ name: name.trim(), key: key.trim().toUpperCase(), icon, notes: notes.trim() });
    onClose();
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form className="modal-panel" onClick={(e) => e.stopPropagation()} onSubmit={handleSubmit}>
        <div className="modal-header">
          <h2 className="modal-title">New Project</h2>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>
        <div className="modal-body">
          <div className="field-group">
            <label className="field-label">Icon</label>
            <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
              {ICONS.map((emoji) => (
                <button
                  key={emoji}
                  type="button"
                  className={`chip-btn ${icon === emoji ? 'active' : ''}`}
                  style={{ fontSize: 16, padding: '4px 10px' }}
                  onClick={() => setIcon(emoji)}
                >
                  {emoji}
                </button>
              ))}
            </div>
          </div>

          <div className="grid-2">
            <div className="field-group">
              <label className="field-label">Project Name</label>
              <input
                type="text"
                className="input"
                placeholder="e.g. Web Platform"
                value={name}
                onChange={(e) => setName(e.target.value)}
                autoFocus
              />
            </div>
            <div className="field-group">
              <label className="field-label">Key (optional)</label>
              <input
                type="text"
                className="input"
                placeholder="e.g. WEB"
                maxLength={8}
                value={key}
                onChange={(e) => setKey(e.target.value.toUpperCase())}
              />
            </div>
          </div>

          <div className="field-group">
            <label className="field-label">Description (optional)</label>
            <textarea
              className="textarea"
              style={{ minHeight: 80 }}
              placeholder="What is this project about?"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
            />
          </div>
        </div>
        <div className="modal-footer">
          <button type="button" className="btn" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary" disabled={!name.trim()}>
            Create Project
          </button>
        </div>
      </form>
    </div>
  );
}
