import { createRoot } from 'react-dom/client';
// Fonts are bundled (no external requests) and limited to the Latin subset, 2 files in total:
// handwriting for summaries, serif for headlines. Everything else uses system fonts.
import '@fontsource/caveat/latin-500.css';
import '@fontsource/playfair-display/latin-700.css';
import App from './App.jsx';
import './styles.css';

createRoot(document.getElementById('root')).render(<App />);
