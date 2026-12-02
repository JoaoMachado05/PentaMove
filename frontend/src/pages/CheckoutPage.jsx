
import Header from '../components/Header'
import StepIndicator from '../components/StepIndicator'
import TripSummary from '../components/TripSummary'
import PaymentForm from '../components/PaymentForm'
import '../styles/CheckoutPage.css'

function CheckoutPage({ trip }) {
  // Percurso recebido da página de planeamento.
  // Se ainda não existir, mantém os dados de demonstração.
  const selectedTrip = trip ?? {
    origin: 'Braga',
    destination: 'Viana do Castelo',
    totalPrice: 4.85,
    passengerName: 'Ana',
    segments: [
      {
        operator: 'TUB',
        origin: 'Braga',
        destination: 'Braga',
        price: 1.75,
      },
      {
        operator: 'CP',
        origin: 'Braga',
        destination: 'Viana do Castelo',
        price: 3.10,
      },
    ],
  }

  return (
    <div className="app">
      <Header />

      <main className="main-content">
        <div className="breadcrumb">
          <span>Viagens</span>
          <span className="breadcrumb-separator">/</span>
          <strong>Pagamento</strong>
        </div>

        <section className="intro">
          <div className="intro-copy">
            <p className="eyebrow">A TUA PRÓXIMA VIAGEM</p>

            <h1>Está quase, {selectedTrip.passengerName ?? 'Ana'}.</h1>

            <p className="subtitle">
              Confirma os detalhes e finaliza a tua compra.
            </p>
          </div>

          <StepIndicator />
        </section>

        <div className="checkout-layout">
          <TripSummary trip={selectedTrip} />

          <PaymentForm trip={selectedTrip} />
        </div>

        <footer className="page-footer">
          <span>© 2026 PentaMove</span>
          <span>
            Uma viagem. Vários transportes. Uma só plataforma.
          </span>
        </footer>
      </main>
    </div>
  )
}

export default CheckoutPage
