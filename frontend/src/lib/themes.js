// Theme ids must match the [data-theme] blocks in styles.css.
// `accent` and `bg` are used to pre-fill the colour pickers and draw the swatches.
export const THEMES = [
  { id: 'vintage', name: 'Vintage', accent: '#c0392b', accent2: '#1f4e9c', bg: '#e8dbc0' },
  { id: 'ocean', name: 'Ocean', accent: '#0e7c86', accent2: '#e08a1e', bg: '#cfe8ee' },
  { id: 'sunset', name: 'Sunset', accent: '#c8401a', accent2: '#7d3b86', bg: '#f6d6c2' },
  { id: 'forest', name: 'Forest', accent: '#2f7d4f', accent2: '#b7791f', bg: '#d4e2cf' },
  { id: 'lavender', name: 'Lavender', accent: '#7a4fd0', accent2: '#d6538b', bg: '#e3dcf3' },
  { id: 'midnight', name: 'Midnight', accent: '#ff8a5b', accent2: '#5ea3ff', bg: '#14161f' },
];

export const DEFAULT_THEME = 'vintage';

// ---- colour helpers (for custom colours) ----
function channel(v) {
  const s = v / 255;
  return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
}

export function luminance(hex) {
  const m = /^#?([0-9a-f]{6})$/i.exec(hex);
  if (!m) return 0;
  const n = parseInt(m[1], 16);
  return 0.2126 * channel((n >> 16) & 255) + 0.7152 * channel((n >> 8) & 255) + 0.0722 * channel(n & 255);
}

/** Text colour (dark or white) with the best contrast on the given background. */
export function readableOn(hex) {
  return luminance(hex) > 0.18 ? '#1a1410' : '#ffffff';
}
