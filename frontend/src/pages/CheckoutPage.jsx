import { Link, useLocation } from 'react-router'
import StepIndicator from '../components/StepIndicator'
import TripSummary from '../components/TripSummary'
import PaymentForm from '../components/PaymentForm'
import '../styles/CheckoutPage.css'

function CheckoutPage() {
  const location = useLocation()
  const selectedTrip = location.state?.trip

  console.log('Viagem recebida no checkout:', selectedTrip)

  if (!selectedTrip) {
    return (
      <div className="main-content">
        <h1>Nenhuma viagem selecionada</h1>
        <p>Volta à página de viagens e escolhe um percurso.</p>
        <Link to="/">Ver viagens</Link>
      </div>
    )
  }

  return (
    <div className="main-content">
      <div className="breadcrumb">
        <Link to="/">Viagens</Link>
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
    </div>
  )
}

export default CheckoutPage