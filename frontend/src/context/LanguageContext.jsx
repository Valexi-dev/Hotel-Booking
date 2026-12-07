import React, { createContext, useContext, useState, useEffect, useCallback } from 'react';
import { translations, dataTranslations, notificationPatterns } from '../i18n/translations';

const LanguageContext = createContext(null);

const interpolate = (text, vars) =>
  text.replace(/\{(\w+)\}/g, (match, key) =>
    vars[key] !== undefined && vars[key] !== null ? vars[key] : match
  );

export const LanguageProvider = ({ children }) => {
  const [lang, setLangState] = useState(() => {
    // 默认语言调整为中文：首次加载时重置旧的语言偏好，之后仍遵循用户的手动选择
    if (localStorage.getItem('langDefaultVersion') !== 'zh-v1') {
      localStorage.setItem('langDefaultVersion', 'zh-v1');
      return 'zh';
    }
    const stored = localStorage.getItem('lang');
    return stored === 'zh' || stored === 'en' ? stored : 'zh';
  });

  useEffect(() => {
    localStorage.setItem('lang', lang);
    document.documentElement.lang = lang === 'zh' ? 'zh-CN' : 'en';
  }, [lang]);

  const setLang = (nextLang) => {
    if (nextLang === 'zh' || nextLang === 'en') {
      setLangState(nextLang);
    }
  };

  const toggleLang = () => setLangState((prev) => (prev === 'zh' ? 'en' : 'zh'));

  // Translate static UI strings by key, with optional {variable} interpolation.
  const t = useCallback(
    (key, vars) => {
      const active = translations[lang] || translations.en;
      let text = active[key] ?? translations.en[key] ?? key;
      if (vars) {
        text = interpolate(text, vars);
      }
      return text;
    },
    [lang]
  );

  // Translate dynamic values that come from the API (statuses, categories, seeded content...).
  const tData = useCallback(
    (value) => {
      if (value === null || value === undefined) return value;
      if (lang !== 'zh') return value;
      const map = dataTranslations.zh;
      return map[value] || value;
    },
    [lang]
  );

  // Translate server-generated notification titles and messages.
  const translateNotification = useCallback(
    (title, message) => {
      if (lang !== 'zh') return { title, message };

      const translatedTitle = tData(title);
      let translatedMessage = message;

      for (const { pattern, replace } of notificationPatterns) {
        const match = message.match(pattern);
        if (match) {
          const args = match.slice(1).map((arg) => tData(arg));
          translatedMessage = replace(...args);
          break;
        }
      }

      return { title: translatedTitle, message: translatedMessage };
    },
    [lang, tData]
  );

  // Resolve a bilingual hotel field (e.g. hotelName -> hotelNameZh).
  // Chinese mode prefers the stored Chinese value, then falls back to the seeded translation map.
  const hotelField = useCallback(
    (hotel, field) => {
      if (!hotel) return '';
      if (lang === 'zh') {
        return hotel[`${field}Zh`] || tData(hotel[field]) || hotel[field] || '';
      }
      return hotel[field] || '';
    },
    [lang, tData]
  );

  // Format a person's name according to the active language.
  // Chinese: family name first; English: given name first.
  const formatName = useCallback(
    (firstName, lastName) => {
      const given = (firstName || '').trim();
      const family = (lastName || '').trim();
      if (!given) return family;
      if (!family) return given;
      return lang === 'zh' ? `${family} ${given}` : `${given} ${family}`;
    },
    [lang]
  );

  const dateLocale = lang === 'zh' ? 'zh-CN' : 'en-US';

  return (
    <LanguageContext.Provider
      value={{ lang, setLang, toggleLang, t, tData, hotelField, formatName, translateNotification, dateLocale }}
    >
      {children}
    </LanguageContext.Provider>
  );
};

export const useLanguage = () => useContext(LanguageContext);
export default LanguageContext;
