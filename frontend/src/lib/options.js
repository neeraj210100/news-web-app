// Static copies of what the backend allows (NewsService.java: CATEGORIES / COUNTRIES / LANGUAGES).
// Keeping them here means the first news request can fire immediately instead of waiting for a
// /api/meta round trip, which matters when the free backend is cold. Keep both lists in sync.
export const OPTIONS = {
  categories: ['general', 'business', 'technology', 'science', 'health', 'sports', 'entertainment'],
  countries: ['us', 'gb', 'in', 'au', 'ca', 'ie', 'sg', 'nz', 'za', 'de', 'fr', 'it', 'es', 'nl',
    'se', 'no', 'ch', 'pt', 'jp', 'br', 'mx', 'ae'],
  languages: ['en', 'hi', 'ta', 'te', 'ml', 'mr', 'es', 'fr', 'de', 'it', 'pt', 'nl', 'ru', 'ja', 'zh', 'ar'],
  defaultCountry: 'us',
  defaultLanguage: 'en',
};
