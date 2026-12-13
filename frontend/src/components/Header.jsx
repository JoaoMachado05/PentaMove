import { Link, NavLink, useLocation } from 'react-router'
import '../styles/Header.css'

const links = [
  { to: '/', label: 'Viagens', end: true },
  { to: '/linhas', label: 'Linhas' },
  { to: '/bilhetes', label: 'Bilhetes' },
  { to: '/perfil', label: 'Perfil' },
]

function Header() {
  const { pathname } = useLocation()
  const isCheckout = pathname.startsWith('/pagamento')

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
            className={({ isActive }) => (isActive ? 'nav-link active' : 'nav-link')}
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

        <Link className="user-link" to="/perfil">
          <div className="avatar">A</div>
          <span className="user-name">Ana</span>
        </Link>
      </div>
    </header>
  )
}

export default Header
