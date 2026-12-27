// Voiceover: reads the current page's headlines aloud with the browser's built-in
// SpeechSynthesis API (free, works offline when a voice is installed, no server round trip).
// Each article is spoken as its own utterance in the edition's language so the card being read
// can be highlighted, and so long pages don't hit browser limits on a single utterance.
import { useCallback, useEffect, useRef, useState } from 'react';

/** BCP 47 tags for the speech engine; matches the languages offered in lib/options.js. */
export const SPEECH_BCP47 = {
  en: 'en-US', hi: 'hi-IN', ta: 'ta-IN', te: 'te-IN', ml: 'ml-IN', mr: 'mr-IN',
  es: 'es-ES', fr: 'fr-FR', de: 'de-DE', it: 'it-IT', pt: 'pt-PT', nl: 'nl-NL',
  ru: 'ru-RU', ja: 'ja-JP', zh: 'zh-CN', ar: 'ar-SA',
};

// Spoken intro / outro in each supported language, so the voiceover is entirely in the
// chosen language (article titles and AI summaries already are). {country} is replaced by a
// locally spelled country name from Intl.DisplayNames.
const VOICE_TEXT = {
  en: {
    intro: "Here are today's top headlines from {country}.",
    outro: "That's all for now. Open any story for the full report.",
  },
  hi: {
    intro: 'ये रहे {country} की आज की मुख्य सुर्खियाँ।',
    outro: 'अभी के लिए इतना ही। पूरी खबर के लिए कोई भी पोस्टकार्ड खोलें।',
  },
  ta: {
    intro: '{country}வின் இன்றைய முக்கிய செய்திகள் இங்கே.',
    outro: 'இப்போதைக்கு இவ்வளவே. முழு செய்திக்கும் ஏதேனும் ஒரு அஞ்சலட்டையைத் திறக்கவும்.',
  },
  te: {
    intro: '{country} నుండి నేటి ముఖ్య హెడ్‌లైన్స్ ఇవి.',
    outro: 'ప్రస్తుతానికి ఇంతే. పూర్తి కథ కోసం ఏదైనా పోస్ట్‌కార్డ్‌ను తెరవండి.',
  },
  ml: {
    intro: '{country}യിൽ നിന്നുള്ള ഇന്നത്തെ പ്രധാന വാർത്തകൾ ഇതാണ്.',
    outro: 'ഇപ്പോൾ ഇത്രയും മാത്രം. പൂർണ്ണ വാർത്തയ്ക്കായി ഏതെങ്കിലും പോസ്റ്റ്കാർഡ് തുറക്കുക.',
  },
  mr: {
    intro: '{country} मधील आजच्या प्रमुख बातम्या.',
    outro: 'आत्तापुरते इतकेच. संपूर्ण बातमीसाठी कोणतेही पोस्टकार्ड उघडा.',
  },
  es: {
    intro: 'Estas son las principales noticias de hoy desde {country}.',
    outro: 'Esto es todo por ahora. Abre cualquier historia para leer el informe completo.',
  },
  fr: {
    intro: "Voici les principales informations du jour depuis {country}.",
    outro: "C'est tout pour le moment. Ouvrez un article pour lire le reportage complet.",
  },
  de: {
    intro: "Hier sind die wichtigsten Schlagzeilen von heute aus {country}.",
    outro: "Das war's für jetzt. Öffne eine Geschichte für den vollständigen Bericht.",
  },
  it: {
    intro: 'Ecco i principali titoli di oggi da {country}.',
    outro: 'Per ora è tutto. Apri una storia per leggere il resoconto completo.',
  },
  pt: {
    intro: 'Estas são as principais manchetes de hoje de {country}.',
    outro: 'É tudo por agora. Abra qualquer história para ler a notícia completa.',
  },
  nl: {
    intro: 'Dit zijn de belangrijkste koppen van vandaag uit {country}.',
    outro: 'Dat was het voor nu. Open een verhaal voor het volledige verslag.',
  },
  ru: {
    intro: 'Главные заголовки дня из {country}.',
    outro: 'На этом пока всё. Откройте любую историю, чтобы прочитать полный текст.',
  },
  ja: {
    intro: '本日の{country}の主なニュースです。',
    outro: '以上です。詳しくは各記事を開いてご覧ください。',
  },
  zh: {
    intro: '以下是来自{country}的今日头条新闻。',
    outro: '暂时就这些。打开任意卡片阅读完整报道。',
  },
  ar: {
    intro: 'إليكم أبرز العناوين الرئيسية اليوم من {country}.',
    outro: 'هذا كل شيء الآن. افتح أي بطاقة لقراءة القصة كاملة.',
  },
};

export const speechLocale = (lang) => SPEECH_BCP47[lang] || lang || 'en-US';

function localizedCountryName(code, lang) {
  try {
    const name = new Intl.DisplayNames([speechLocale(lang)], { type: 'region' }).of(String(code).toUpperCase());
    return name || String(code).toUpperCase();
  } catch {
    return String(code || '').toUpperCase();
  }
}

const clean = (s) => String(s || '').replace(/\s+/g, ' ').trim();

/** What the voice reads for one postcard: headline title only (no summary) — page mode reads titles. */
export function articleTitleText(article) {
  return clean(article?.title) || '';
}

/** What the voice reads for one postcard: headline first, then its short summary. */
export function articleSpeechText(article) {
  const title = clean(article?.title);
  const summary = clean(article?.summary);
  if (!title) return summary;
  return summary ? `${title}. ${summary}` : `${title}.`;
}

/** Intro + per-article lines + outro for the page, all in the edition's language.
 *  Page mode reads the headline titles only — summaries stay silent until a card is opened. */
export function buildPageScript({ articles, language, country }) {
  const strings = VOICE_TEXT[language] || VOICE_TEXT.en;
  const countryName = localizedCountryName(country, language);
  const items = (articles || [])
    .map((a) => ({ id: a.id, text: articleTitleText(a) }))
    .filter((i) => i.text);

  if (!items.length) {
    return { intro: '', items: [], outro: '' };
  }
  return {
    intro: strings.intro.replace('{country}', countryName),
    items,
    outro: strings.outro,
  };
}

/** Pick the best installed voice for a language: exact locale, then any variant, preferring local. */
export function pickVoice(voices, language) {
  if (!voices || !voices.length) return null;
  const bcp = speechLocale(language).toLowerCase();
  const base = bcp.split('-')[0];
  const tag = (v) => String(v.lang || '').replace('_', '-').toLowerCase();

  const exact = voices.filter((v) => tag(v) === bcp);
  const sameLanguage = voices.filter((v) => tag(v).split('-')[0] === base);
  const pool = exact.length ? exact : sameLanguage;
  if (!pool.length) return null;
  return pool.find((v) => v.default) || pool.find((v) => v.localService) || pool[0];
}

function supportedNow() {
  return (
    typeof window !== 'undefined' &&
    'speechSynthesis' in window &&
    typeof window.SpeechSynthesisUtterance === 'function'
  );
}

/**
 * Voiceover controller for the current edition.
 * - page mode: speaks intro → each postcard's headline title → outro, highlighting whichever card is being read.
 * - card mode: speaks one postcard's headline + summary.
 */
export function useVoiceover({ language, country, articles, editionKey }) {
  const supported = supportedNow();
  const [voices, setVoices] = useState([]);
  const [status, setStatus] = useState('idle'); // idle | playing | paused
  const [mode, setMode] = useState(null); // 'page' | 'card'
  const [activeId, setActiveId] = useState(null);
  const [index, setIndex] = useState(-1);
  const [total, setTotal] = useState(0);

  const sessionRef = useRef(0);
  const timerRef = useRef(null);
  const keepRef = useRef([]); // keep utterances referenced: Chrome can GC queued ones mid-speech
  const latest = useRef({ language, articles });
  latest.current = { language, articles };

  useEffect(() => {
    if (!supported) return undefined;
    const synth = window.speechSynthesis;
    const refresh = () => setVoices(synth.getVoices());
    refresh();
    synth.addEventListener?.('voiceschanged', refresh);
    return () => synth.removeEventListener?.('voiceschanged', refresh);
  }, [supported]);

  const silence = useCallback(() => {
    sessionRef.current += 1;
    if (timerRef.current) clearTimeout(timerRef.current);
    try {
      window.speechSynthesis?.cancel();
    } catch {
      /* ignore */
    }
    keepRef.current = [];
  }, []);

  const reset = useCallback(() => {
    setStatus('idle');
    setMode(null);
    setActiveId(null);
    setIndex(-1);
    setTotal(0);
  }, []);

  const stop = useCallback(() => {
    silence();
    reset();
  }, [silence, reset]);

  // Stop speaking when the edition changes (category / country / language) or on unmount.
  useEffect(() => {
    stop();
  }, [editionKey, stop]);
  useEffect(() => () => silence(), [silence]);

  const speakChunks = useCallback(
    (chunks, modeName, totalCount) => {
      if (!supported || !chunks.length) return;
      const synth = window.speechSynthesis;
      silence();
      const session = sessionRef.current;
      setMode(modeName);
      setStatus('playing');
      setActiveId(null);
      setIndex(-1);
      setTotal(totalCount);

      // Small pause after cancel(): some browsers drop an utterance queued in the same tick.
      timerRef.current = setTimeout(() => {
        if (session !== sessionRef.current) return;
        const lang = latest.current.language;
        const voice = pickVoice(synth.getVoices(), lang);
        const bcp = speechLocale(lang);

        const utterances = chunks.map((chunk, i) => {
          const u = new window.SpeechSynthesisUtterance(chunk.text);
          u.lang = voice?.lang || bcp;
          if (voice) u.voice = voice;
          u.rate = 1;
          u.onstart = () => {
            if (session !== sessionRef.current) return;
            if (chunk.id) setActiveId(chunk.id);
            else if (chunk.clearActive) setActiveId(null);
            if (typeof chunk.index === 'number') setIndex(chunk.index);
          };
          u.onend = () => {
            if (session !== sessionRef.current) return;
            if (i === chunks.length - 1) {
              keepRef.current = [];
              reset();
            }
          };
          u.onerror = (e) => {
            if (session !== sessionRef.current) return;
            if (e.error === 'interrupted' || e.error === 'canceled') return;
            keepRef.current = [];
            reset();
          };
          return u;
        });

        keepRef.current = utterances;
        utterances.forEach((u) => synth.speak(u));
      }, 60);
    },
    [supported, silence, reset]
  );

  const startPage = useCallback(() => {
    const { articles: arts, language: lang } = latest.current;
    if (!arts?.length) return;
    const script = buildPageScript({ articles: arts, language: lang, country });
    if (!script.items.length) return;

    const chunks = [
      { text: script.intro, index: -1, clearActive: true },
      ...script.items.map((item, i) => ({ text: item.text, id: item.id, index: i })),
      { text: script.outro, index: script.items.length - 1, clearActive: true },
    ];
    speakChunks(chunks, 'page', script.items.length);
  }, [country, speakChunks]);

  const pause = useCallback(() => {
    if (!supported) return;
    try {
      window.speechSynthesis.pause();
      setStatus('paused');
    } catch {
      /* ignore */
    }
  }, [supported]);

  const resume = useCallback(() => {
    if (!supported) return;
    try {
      window.speechSynthesis.resume();
      setStatus('playing');
    } catch {
      /* ignore */
    }
  }, [supported]);

  const togglePage = useCallback(() => {
    if (mode === 'page' && status === 'paused') resume();
    else if (mode === 'page' && status === 'playing') stop();
    else startPage();
  }, [mode, status, startPage, stop, resume]);

  const toggleArticle = useCallback(
    (article) => {
      if (activeId === article?.id && status !== 'idle') {
        stop();
        return;
      }
      const text = articleSpeechText(article);
      if (!text) return;
      speakChunks([{ text, id: article.id, index: -1 }], 'card', 1);
    },
    [activeId, status, stop, speakChunks]
  );

  const active = status !== 'idle';
  const voice = pickVoice(voices, language);

  return {
    supported,
    active,
    status,
    paused: status === 'paused',
    mode,
    activeId,
    index,
    total,
    voice,
    hasVoice: Boolean(voice),
    pageActive: active && mode === 'page',
    togglePage,
    toggleArticle,
    pause,
    resume,
    stop,
  };
}
