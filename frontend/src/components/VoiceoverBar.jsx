import { languageLabel } from '../lib/labels.js';
import { PauseIcon, PlayIcon, StopIcon } from './icons.jsx';

/**
 * Floating player shown while the voiceover is reading. Shows which postcard is being read,
 * a progress bar for the page summary, and pause/resume + stop controls.
 */
export default function VoiceoverBar({ vo, language }) {
  if (!vo.active) return null;

  const { paused, mode, index, total, voice, pause, resume, stop } = vo;
  const page = mode === 'page';
  const started = index >= 0;
  const progress = page && total > 0 && started ? Math.min(100, ((index + 1) / total) * 100) : 0;

  let title;
  if (paused) title = 'Voiceover paused';
  else if (mode === 'card') title = 'Reading this postcard';
  else if (!started) title = 'Starting voiceover…';
  else title = `Reading headline ${index + 1} of ${total}`;

  return (
    <div className={`voice-bar${paused ? ' is-paused' : ''}`} role="region" aria-label="Voiceover controls">
      <span className="voice-wave" aria-hidden="true">
        <i /><i /><i /><i />
      </span>

      <div className="voice-info">
        <div className="voice-title" aria-live="polite">{title}</div>
        <div className="voice-sub">
          {languageLabel(language)}
          {!vo.hasVoice && (
            <span className="voice-hint" title="Install a system voice for this language for better pronunciation">
              {' '}· no {language.toUpperCase()} voice installed
            </span>
          )}
        </div>
        {page && total > 0 && (
          <div className="voice-progress" aria-hidden="true">
            <span style={{ width: `${progress}%` }} />
          </div>
        )}
      </div>

      <div className="voice-actions">
        <button
          type="button"
          className="icon-btn"
          onClick={paused ? resume : pause}
          aria-label={paused ? 'Resume voiceover' : 'Pause voiceover'}
          title={paused ? 'Resume' : 'Pause'}
        >
          {paused ? <PlayIcon /> : <PauseIcon />}
        </button>
        <button
          type="button"
          className="icon-btn stop"
          onClick={stop}
          aria-label="Stop voiceover"
          title="Stop"
        >
          <StopIcon />
        </button>
      </div>
    </div>
  );
}
