import { defineConfig } from 'vite';
import preact from '@preact/preset-vite';

// The source is written React-style; @preact/preset-vite aliases react / react-dom to preact/compat
// (about 4 KB instead of about 45 KB gzipped), which is the single biggest saving in the bundle.
export default defineConfig({
  plugins: [preact()],
  build: {
    target: 'es2020',
    assetsInlineLimit: 0, // keep fonts as separate cacheable files
  },
  server: {
    // Local dev: the app calls same-origin /api, forwarded to the Spring Boot backend.
    proxy: { '/api': 'http://localhost:8080' },
  },
});
