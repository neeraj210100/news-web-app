import React from 'react';
import { createRoot } from 'react-dom/client';
// Fonts are bundled (no external requests): handwriting, typewriter, serif headline.
import '@fontsource/caveat/500.css';
import '@fontsource/caveat/700.css';
import '@fontsource/special-elite/400.css';
import '@fontsource/playfair-display/700.css';
import App from './App.jsx';
import './styles.css';

createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
