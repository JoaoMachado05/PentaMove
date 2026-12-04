import { Link } from 'react-router'

function NotFoundPage() {
  return (
    <div className="main-content">
      <section className="placeholder-card">
        <p className="eyebrow">ERRO 404</p>
        <h1>Página não encontrada</h1>
        <p>O endereço que abriste não existe.</p>
        <Link className="placeholder-link" to="/">
          Voltar ao início
        </Link>
      </section>
    </div>
  )
}

export default NotFoundPage
