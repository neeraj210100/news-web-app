import { useEffect, useState } from 'react';

const KEY = 'briefly.prefs.v1';

function load() {
  try {
    const raw = JSON.parse(localStorage.getItem(KEY));
    return raw && typeof raw === 'object' ? raw : {};
  } catch {
    return {};
  }
}

/** Small persisted preferences store: { country, language, theme, accent, bg }. */
export function usePrefs() {
  const [prefs, setPrefs] = useState(load);

  useEffect(() => {
    try {
      localStorage.setItem(KEY, JSON.stringify(prefs));
    } catch {
      /* storage unavailable (private mode etc.) — preferences just won't persist */
    }
  }, [prefs]);

  const update = (patch) => setPrefs((p) => ({ ...p, ...patch }));
  return [prefs, update];
}
