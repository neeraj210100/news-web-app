// Display names come from the browser's Intl data, so only ISO codes are shipped.
import { OPTIONS } from './options.js';

function displayNames(locale, type) {
  try {
    return new Intl.DisplayNames([locale], { type });
  } catch {
    return null;
  }
}

const regionEn = displayNames('en', 'region');
const languageEn = displayNames('en', 'language');

export function flag(code) {
  return String.fromCodePoint(...[...code.toUpperCase()].map((c) => 127397 + c.charCodeAt(0)));
}

export function countryName(code) {
  return regionEn?.of(code.toUpperCase()) || code.toUpperCase();
}

export function countryLabel(code) {
  return `${flag(code)}  ${countryName(code)}`;
}

/** "हिन्दी · Hindi" — native name first so people can find their own language. */
export function languageLabel(code) {
  const english = languageEn?.of(code) || code;
  const native = displayNames(code, 'language')?.of(code) || english;
  return native.toLowerCase() === english.toLowerCase() ? english : `${native} · ${english}`;
}

export const categoryLabel = (c) => c.charAt(0).toUpperCase() + c.slice(1);

export const CATEGORY_STYLE = {
  general: { emoji: '🌍', stamp: 'NEWS' },
  business: { emoji: '💼', stamp: 'BIZ' },
  technology: { emoji: '💻', stamp: 'TECH' },
  science: { emoji: '🔬', stamp: 'SCI' },
  health: { emoji: '🩺', stamp: 'HEALTH' },
  sports: { emoji: '⚽', stamp: 'SPORT' },
  entertainment: { emoji: '🎬', stamp: 'SHOW' },
};

/** Sensible defaults from the browser locale, constrained to what the backend offers. */
export function detectDefaults() {
  const [lang, region] = (navigator.language || 'en-US').toLowerCase().split('-');
  return {
    country: OPTIONS.countries.includes(region) ? region : OPTIONS.defaultCountry,
    language: OPTIONS.languages.includes(lang) ? lang : OPTIONS.defaultLanguage,
  };
}

/** Countries sorted by display name (computed once). */
export const SORTED_COUNTRIES = [...OPTIONS.countries].sort((a, b) => countryName(a).localeCompare(countryName(b)));
