import React, { createContext, useContext, useEffect, useMemo, useState } from 'react';
import { defaultLanguage, isLanguage, languageKey, formatDate, formatNumber, translateStatus } from '../i18n/formatting';
import { translateData } from '../i18n/catalog';
import { translateError } from '../i18n/errors';

const LanguageContext = createContext(null);

function readLanguage() {
  try {
    const saved = window.localStorage.getItem(languageKey);
    return isLanguage(saved) ? saved : defaultLanguage;
  } catch {
    return defaultLanguage;
  }
}

export function LanguageProvider({ children }) {
  const [language, setLanguage] = useState(readLanguage);

  useEffect(() => {
    document.documentElement.lang = language;
    document.title = language === 'zh-CN'
      ? '翡翠度假村 | 酒店预订与度假村管理'
      : 'The Grand Emerald Resort | Luxury Hotel & Resort Management';
    try {
      window.localStorage.setItem(languageKey, language);
    } catch {
      // Language can still be changed for the current visit.
    }
  }, [language]);

  const value = useMemo(() => ({
    language,
    setLanguage,
    t: (english, chinese) => language === 'zh-CN' ? chinese : english,
    formatDate: (date, options) => formatDate(language, date, options),
    formatNumber: (number, options) => formatNumber(language, number, options),
    formatCurrency: (amount, currency = 'USD', options) =>
      formatNumber(language, amount, { ...options, style: 'currency', currency }),
    status: (code) => translateStatus(language, code),
    data: (text) => translateData(language, text),
    error: (error, english, chinese) => translateError(language, error, english, chinese),
  }), [language]);

  return <LanguageContext.Provider value={value}>{children}</LanguageContext.Provider>;
}

export function useLanguage() {
  return useContext(LanguageContext);
}
