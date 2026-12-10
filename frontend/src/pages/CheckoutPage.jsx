import { Link, useLocation } from 'react-router'
import StepIndicator from '../components/StepIndicator'
import TripSummary from '../components/TripSummary'
import PaymentForm from '../components/PaymentForm'
import { useI18n } from '../i18n/I18nProvider'
import '../styles/CheckoutPage.css'

function CheckoutPage() {
  const location = useLocation()
  const selectedTrip = location.state?.trip
  const { t } = useI18n()

  if (!selectedTrip) {
    return (
      <div className="main-content">
        <h1>{t('checkout.none')}</h1>
        <p>{t('checkout.noneText')}</p>
        <Link to="/">{t('checkout.seeTrips')}</Link>
      </div>
    )
  }

  return (
    <div className="main-content">
      <div className="breadcrumb">
        <Link to="/">{t('nav.trips')}</Link>
        <span className="breadcrumb-separator">/</span>
        <strong>{t('checkout.payment')}</strong>
      </div>

      <section className="intro">
        <div className="intro-copy">
          <p className="eyebrow">{t('checkout.kicker')}</p>

          <h1>{t('checkout.almost', { name: selectedTrip.passengerName ?? 'Ana' })}</h1>

          <p className="subtitle">{t('checkout.subtitle')}</p>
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