// Single source of truth for colour themes. Every theme sets the same CSS variables on <html>.
export const PRESETS = [
  {
    id: 'classic', name: 'Classic', dark: false,
    vars: { '--bg': '#efe6d6', '--paper': '#fffaf0', '--ink': '#2b2118', '--muted': '#6b5d4d', '--line': '#d9ccb6',
            '--accent': '#c0392b', '--accent2': '#1f4e9c', '--on-accent': '#ffffff', '--shadow': 'rgba(60,40,20,0.18)' },
  },
  {
    id: 'ocean', name: 'Ocean', dark: false,
    vars: { '--bg': '#dcecf2', '--paper': '#fbfeff', '--ink': '#12303d', '--muted': '#4a6672', '--line': '#c3dae3',
            '--accent': '#0e7490', '--accent2': '#f59e0b', '--on-accent': '#ffffff', '--shadow': 'rgba(10,50,70,0.18)' },
  },
  {
    id: 'sunset', name: 'Sunset', dark: false,
    vars: { '--bg': '#f7e1d3', '--paper': '#fff8f3', '--ink': '#3a2018', '--muted': '#7a5a4e', '--line': '#ecd0c0',
            '--accent': '#d9480f', '--accent2': '#7c3aed', '--on-accent': '#ffffff', '--shadow': 'rgba(90,40,20,0.18)' },
  },
  {
    id: 'forest', name: 'Forest', dark: false,
    vars: { '--bg': '#dfe8d8', '--paper': '#fbfdf8', '--ink': '#1f2e1c', '--muted': '#55674f', '--line': '#c8d8bf',
            '--accent': '#2f7d32', '--accent2': '#b45309', '--on-accent': '#ffffff', '--shadow': 'rgba(20,50,20,0.18)' },
  },
  {
    id: 'midnight', name: 'Midnight', dark: true,
    vars: { '--bg': '#14161f', '--paper': '#1f2331', '--ink': '#ecebf2', '--muted': '#a3a7ba', '--line': '#343a4e',
            '--accent': '#ff7a59', '--accent2': '#6ea8ff', '--on-accent': '#1a0f0a', '--shadow': 'rgba(0,0,0,0.5)' },
  },
];

const KEY = 'briefly-theme-v1';

export const presetById = (id) => PRESETS.find((p) => p.id === id) || PRESETS[0];

function defaultTheme() {
  const dark = typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches;
  return { preset: dark ? 'midnight' : 'classic' };
}

export function loadTheme() {
  try {
    const t = JSON.parse(localStorage.getItem(KEY));
    if (t && PRESETS.some((p) => p.id === t.preset)) return t;
  } catch {
    /* storage unavailable or corrupt: fall through */
  }
  return defaultTheme();
}

export function saveTheme(theme) {
  try {
    localStorage.setItem(KEY, JSON.stringify(theme));
  } catch {
    /* ignore */
  }
}

// Pick readable text colour for a custom accent.
function onColor(hex) {
  const m = /^#?([0-9a-f]{6})$/i.exec(hex);
  if (!m) return '#ffffff';
  const [r, g, b] = [0, 2, 4].map((i) => {
    const c = parseInt(m[1].slice(i, i + 2), 16) / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.4 ? '#1a1a1a' : '#ffffff';
}

/** Preset variables with any custom colours layered on top. */
export function resolveTheme(theme) {
  const p = presetById(theme.preset);
  const vars = { ...p.vars };
  if (theme.accent) {
    vars['--accent'] = theme.accent;
    vars['--on-accent'] = onColor(theme.accent);
  }
  if (theme.accent2) vars['--accent2'] = theme.accent2;
  return { vars, dark: p.dark };
}

export function applyTheme(theme) {
  const root = document.documentElement;
  const { vars, dark } = resolveTheme(theme);
  Object.entries(vars).forEach(([k, v]) => root.style.setProperty(k, v));
  root.style.colorScheme = dark ? 'dark' : 'light';
}
