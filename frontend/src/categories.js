export const CATEGORY_EMOJI = {
  general: '📰',
  business: '💼',
  technology: '💻',
  science: '🔬',
  health: '🩺',
  sports: '⚽',
  entertainment: '🎬',
};

export const emojiFor = (c) => CATEGORY_EMOJI[c] || '✉️';
export const labelFor = (c) => c.charAt(0).toUpperCase() + c.slice(1);
