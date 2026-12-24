// Small inline SVG icons (no icon library in the bundle).
const base = {
  width: 18,
  height: 18,
  viewBox: '0 0 24 24',
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 2,
  strokeLinecap: 'round',
  strokeLinejoin: 'round',
  'aria-hidden': true,
};

export function SpeakerIcon({ size = 18 }) {
  return (
    <svg {...base} width={size} height={size}>
      <path d="M11 5 6 9H3v6h3l5 4V5Z" />
      <path d="M15.5 8.5a5 5 0 0 1 0 7" />
      <path d="M18.5 5.5a9 9 0 0 1 0 13" />
    </svg>
  );
}

export function PauseIcon({ size = 18 }) {
  return (
    <svg {...base} width={size} height={size}>
      <path d="M9 5v14M15 5v14" strokeWidth="2.6" />
    </svg>
  );
}

export function PlayIcon({ size = 18 }) {
  return (
    <svg {...base} width={size} height={size} fill="currentColor" stroke="none">
      <path d="M8 5.5v13l10-6.5-10-6.5Z" />
    </svg>
  );
}

export function StopIcon({ size = 18 }) {
  return (
    <svg {...base} width={size} height={size} fill="currentColor" stroke="none">
      <rect x="6.5" y="6.5" width="11" height="11" rx="2" />
    </svg>
  );
}

export function WaveIcon({ size = 18 }) {
  return (
    <svg {...base} width={size} height={size}>
      <path d="M4 10v4M8 7v10M12 4v16M16 8v8M20 11v2" />
    </svg>
  );
}
