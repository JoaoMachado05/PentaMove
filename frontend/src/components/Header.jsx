import { useState } from 'react'
import { Link, NavLink, useLocation } from 'react-router'
import ProfilePage from '../pages/ProfilePage'
import { LANGUAGES, useI18n } from '../i18n/I18nProvider'
import '../styles/Header.css'

const links = [
  { to: '/', key: 'nav.trips', end: true },
  { to: '/linhas', key: 'nav.lines' },
  { to: '/bilhetes', key: 'nav.tickets' },
]

function Header() {
  const { pathname } = useLocation()
  const { t, lang, setLang } = useI18n()
  const isCheckout = pathname.startsWith('/pagamento')
  const [profileOpen, setProfileOpen] = useState(false)

  return (
    <header className="topbar">
      <Link className="brand" to="/" aria-label={t('nav.home')}>
        <span className="brand-icon">P</span>
        <span>
          Penta<span className="brand-light">Move</span>
        </span>
      </Link>

      <nav className="main-nav" aria-label={t('nav.main')}>
        {links.map((link) => (
          <NavLink
            key={link.to}
            to={link.to}
            end={link.end}
            className={({ isActive }) => (isActive ? 'nav-link active' : 'nav-link')}
          >
            {t(link.key)}
          </NavLink>
        ))}
      </nav>

      <div className="header-right">
        {isCheckout && (
          <span className="secure-label">
            <span aria-hidden="true">✓</span>
            {t('nav.secure')}
          </span>
        )}

        <div className="lang-switch" role="group" aria-label={t('nav.language')}>
          {LANGUAGES.map((l) => (
            <button
              key={l.code}
              type="button"
              className={l.code === lang ? 'lang-option active' : 'lang-option'}
              aria-pressed={l.code === lang}
              title={l.name}
              lang={l.locale}
              onClick={() => setLang(l.code)}
            >
              {l.label}
            </button>
          ))}
        </div>

        <button
          className="user-link"
          type="button"
          aria-label={t('nav.openProfile')}
          aria-expanded={profileOpen}
          onClick={() => setProfileOpen((open) => !open)}
        >
          <span className="avatar">A</span>
          <span className="user-name">Ana</span>
        </button>
      </div>

      {profileOpen && <ProfilePage onClose={() => setProfileOpen(false)} />}
    </header>
  )
}

export default Header
