import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { translations } from './translations'

/**
 * Idiomas do site (PT, EN, ES, FR), sem bibliotecas externas.
 *   const { t, lang, setLang, money, locale } = useI18n()
 *   t('home.search')                     -> texto no idioma escolhido
 *   t('tickets.count', { n: 2 })         -> substitui {n}
 * Se faltar uma tradução, mostra o texto em português (e a chave, se também faltar).
 * O idioma escolhido fica guardado no browser; à primeira visita usa o idioma do browser.
 */

// eslint-disable-next-line react-refresh/only-export-components
export const LANGUAGES = [
  { code: 'pt', label: 'PT', name: 'Português', locale: 'pt-PT' },
  { code: 'en', label: 'EN', name: 'English', locale: 'en-GB' },
  { code: 'es', label: 'ES', name: 'Español', locale: 'es-ES' },
  { code: 'fr', label: 'FR', name: 'Français', locale: 'fr-FR' },
]

const STORAGE_KEY = 'pentamove.lang'

function initialLanguage() {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved && translations[saved]) return saved
  } catch {
    // sem acesso ao armazenamento: segue para o idioma do browser
  }
  const browser = (navigator.language || 'pt').slice(0, 2).toLowerCase()
  return translations[browser] ? browser : 'pt'
}

const I18nContext = createContext(null)

export function I18nProvider({ children }) {
  const [lang, setLangState] = useState(initialLanguage)

  const setLang = useCallback((code) => {
    if (!translations[code]) return
    setLangState(code)
    try {
      localStorage.setItem(STORAGE_KEY, code)
    } catch {
      // não guarda, mas muda na mesma
    }
  }, [])

  useEffect(() => {
    document.documentElement.lang = LANGUAGES.find((l) => l.code === lang)?.locale ?? 'pt-PT'
  }, [lang])

  const value = useMemo(() => {
    const locale = LANGUAGES.find((l) => l.code === lang)?.locale ?? 'pt-PT'
    const t = (key, vars) => {
      let text = translations[lang]?.[key] ?? translations.pt[key] ?? key
      if (vars) {
        for (const [name, v] of Object.entries(vars)) text = text.replaceAll(`{${name}}`, String(v))
      }
      return text
    }
    const money = (value) => Number(value).toLocaleString(locale, { style: 'currency', currency: 'EUR' })
    return { lang, setLang, locale, t, money }
  }, [lang, setLang])

  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useI18n() {
  const context = useContext(I18nContext)
  if (!context) throw new Error('useI18n tem de estar dentro de <I18nProvider>')
  return context
}

/** O motor de rotas devolve o modo em português ('A pé', 'Autocarro', 'Comboio'): traduz só para mostrar. */
// eslint-disable-next-line react-refresh/only-export-components
export function modeKey(mode) {
  if (mode === 'A pé') return 'mode.walk'
  if (mode === 'Comboio') return 'mode.train'
  if (mode === 'Autocarro') return 'mode.bus'
  return 'mode.other'
}
