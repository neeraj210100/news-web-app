import { useEffect, useId, useRef, useState } from 'react';
import { THEMES } from '../lib/themes.js';

/**
 * Palette button + popover: pick a ready-made theme, or fine-tune the accent and
 * background colours. Choices are applied by App and persisted in localStorage.
 */
export default function ThemePicker({ prefs, onChange }) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef(null);
  const panelId = useId();
  const theme = THEMES.find((t) => t.id === prefs.theme) || THEMES[0];

  useEffect(() => {
    if (!open) return undefined;
    const onDown = (e) => rootRef.current && !rootRef.current.contains(e.target) && setOpen(false);
    const onKey = (e) => e.key === 'Escape' && setOpen(false);
    document.addEventListener('mousedown', onDown);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onDown);
      document.removeEventListener('keydown', onKey);
    };
  }, [open]);

  const customised = Boolean(prefs.accent || prefs.bg);

  return (
    <div className="theme-picker" ref={rootRef}>
      <button
        type="button"
        className="btn"
        aria-expanded={open}
        aria-controls={panelId}
        onClick={() => setOpen((o) => !o)}
      >
        <span aria-hidden="true">🎨</span> Colours
      </button>

      {open && (
        <div className="popover" id={panelId} role="dialog" aria-label="Colour settings">
          <p className="popover-title">Theme</p>
          <div className="swatches" role="radiogroup" aria-label="Theme">
            {THEMES.map((t) => (
              <button
                key={t.id}
                type="button"
                role="radio"
                aria-checked={t.id === theme.id && !customised}
                className={t.id === theme.id && !customised ? 'swatch selected' : 'swatch'}
                // Choosing a theme clears any custom colours so what you see is what you picked.
                onClick={() => onChange({ theme: t.id, accent: null, bg: null })}
                title={t.name}
              >
                <span className="swatch-dots" aria-hidden="true" style={{ background: t.bg }}>
                  <i style={{ background: t.accent }} />
                  <i style={{ background: t.accent2 }} />
                </span>
                <span className="swatch-name">{t.name}</span>
              </button>
            ))}
          </div>

          <p className="popover-title">Custom colours</p>
          <div className="pickers">
            <label>
              <span>Accent</span>
              <input
                type="color"
                value={prefs.accent || theme.accent}
                onChange={(e) => onChange({ accent: e.target.value })}
              />
            </label>
            <label>
              <span>Background</span>
              <input
                type="color"
                value={prefs.bg || theme.bg}
                onChange={(e) => onChange({ bg: e.target.value })}
              />
            </label>
            <button
              type="button"
              className="btn small"
              disabled={!customised}
              onClick={() => onChange({ accent: null, bg: null })}
            >
              Reset
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
