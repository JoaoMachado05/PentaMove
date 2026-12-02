
import '../styles/Header.css'

function Header() {
  return (
    <header className="topbar">
      <a className="brand" href="#" aria-label="PentaMove início">
        <span className="brand-icon">P</span>
        <span>
          Penta<span className="brand-light">Move</span>
        </span>
      </a>

      <div className="header-right">
        <span className="secure-label">
          <span aria-hidden="true">✓</span>
          Compra segura
        </span>

        <div className="avatar">A</div>
        <span className="user-name">Ana</span>
      </div>
    </header>
  )
}

export default Header
