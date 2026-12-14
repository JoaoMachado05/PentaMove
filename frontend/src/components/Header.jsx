
import { useState } from 'react'
import { Link, NavLink, useLocation } from 'react-router'
import ProfilePage from '../pages/ProfilePage'
import '../styles/Header.css'

const links = [
  { to: '/', label: 'Viagens', end: true },
  { to: '/linhas', label: 'Linhas' },
  { to: '/bilhetes', label: 'Bilhetes' },
]

function Header() {
  const { pathname } = useLocation()
  const isCheckout = pathname.startsWith('/pagamento')
  const [profileOpen, setProfileOpen] = useState(false)

  return (
    <header className="topbar">
      <Link className="brand" to="/" aria-label="PentaMove início">
        <span className="brand-icon">P</span>
        <span>
          Penta<span className="brand-light">Move</span>
        </span>
      </Link>

      <nav className="main-nav" aria-label="Navegação principal">
        {links.map((link) => (
          <NavLink
            key={link.to}
            to={link.to}
            end={link.end}
            className={({ isActive }) =>
              isActive ? 'nav-link active' : 'nav-link'
            }
          >
            {link.label}
          </NavLink>
        ))}
      </nav>

      <div className="header-right">
        {isCheckout && (
          <span className="secure-label">
            <span aria-hidden="true">✓</span>
            Compra segura
          </span>
        )}

        <button
          className="user-link"
          type="button"
          aria-label="Abrir perfil"
          aria-expanded={profileOpen}
          onClick={() => setProfileOpen((open) => !open)}
        >
          <span className="avatar">A</span>
          <span className="user-name">Ana</span>
        </button>
      </div>

      {profileOpen && (
        <ProfilePage onClose={() => setProfileOpen(false)} />
      )}
    </header>
  )
}

export default Header
