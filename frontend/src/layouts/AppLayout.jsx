import { Outlet } from 'react-router'
import Header from '../components/Header'
import '../styles/Layout.css'

/**
 * Estrutura comum a todas as páginas: Header no topo, a página atual no meio
 * (<Outlet />) e o rodapé em baixo. As páginas NÃO devem incluir o Header.
 */
function AppLayout() {
  return (
    <div className="app">
      <Header />

      <main className="app-main">
        <Outlet />
      </main>

      <footer className="page-footer">
        <span>© 2026 PentaMove</span>
        <span>Uma viagem. Vários transportes. Uma só plataforma.</span>
      </footer>
    </div>
  )
}

export default AppLayout
