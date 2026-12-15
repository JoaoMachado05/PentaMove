
import { modeKey, useI18n } from '../i18n/I18nProvider'
import '../styles/TripSummary.css'
import { getOperatorLogo } from '../utils/operatorLogos'

function OperatorLogo({ segment }) {
  const operator = String(segment.operator).trim()
  const logo = getOperatorLogo(segment)

  if (logo) {
    return (
      <div className="operator-logo">
        <img src={logo} alt={operator} />
      </div>
    )
  }

  const normalized = operator.toLowerCase()
  const style = normalized.includes('tub') ? 'tub' : normalized.includes('cp') ? 'cp' : 'other'
  return <div className={`operator-logo ${style}`}>{segment.operator}</div>
}

function TripSummary({ trip }) {
  const { t, money } = useI18n()
  const selectedTrip = trip ?? {
    origin: 'Braga',
    destination: 'Viana do Castelo',
    totalPrice: 4.85,
    segments: [
      {
        operator: 'TUB',
        origin: 'Braga',
        destination: 'Braga',
        price: 1.75,
        name: 'Autocarro TUB',
        description: 'Primeiro percurso',
      },
      {
        operator: 'CP',
        origin: 'Braga',
        destination: 'Viana do Castelo',
        price: 3.10,
        name: 'Comboio CP',
        description: 'Segundo percurso',
      },
    ],
  }

  const segments = selectedTrip.segments ?? []

  const hasValidPrices =
  segments.every(
    (segment) =>
      segment.mode === 'A pé' ||
      (segment.price != null &&
        Number.isFinite(Number(segment.price)) &&
        Number(segment.price) >= 0),
  )

const totalPrice =
  selectedTrip.totalPrice != null
    ? Number(selectedTrip.totalPrice)
    : hasValidPrices
      ? segments.reduce(
          (total, segment) =>
            total + (segment.mode === 'A pé' ? 0 : Number(segment.price)),
          0,
        )
      : null

  const operators = [...new Set(segments.map((segment) => segment.operator))]

  const formatPrice = (price) => money(price)

  return (
    <div className="trip-column">
      <section className="trip-card">
        <div className="trip-heading">
          <div>
            <p className="eyebrow">{t('summary.kicker')}</p>

            <h2>
              {selectedTrip.origin}
              {' '}
              <span>→</span>
              {' '}
              {selectedTrip.destination}
            </h2>

            <p className="trip-subtitle">
              {segments.length === 1 ? t('summary.legs1') : t('summary.legsN', { n: segments.length })}
              {' · '}
              {operators.length === 1 ? t('summary.operators1') : t('summary.operatorsN', { n: operators.length })}
            </p>
          </div>

          <span className="trip-badge">
            ↗ {operators.length > 1 ? t('summary.multimodal') : t('summary.direct')}
          </span>
        </div>

        <div className="route-panel">
          <div className="route-track">
            <div className="route-point">
              <span className="route-dot start-dot" />
              <span>{t('summary.departure')}</span>
            </div>

            {segments.map((segment, index) => (
              <span
                className="route-line"
                key={`line-${index}`}
              />
            ))}

            {segments.length > 1 && (
              <div className="route-point connection-point">
                <span className="route-dot connection-dot" />
                <span>{t('summary.connection')}</span>
              </div>
            )}

            <span className="route-line" />

            <div className="route-point destination-point">
              <span className="route-dot end-dot" />
              <span>{t('summary.destination')}</span>
            </div>
          </div>

          <div className="route-locations">
            <div>
              <strong>{selectedTrip.origin}</strong>
              <span>{t('summary.origin')}</span>
            </div>

            {segments.length > 1 && (
              <div className="route-middle">
                <strong>
                  {selectedTrip.connection ?? t('summary.transfer')}
                </strong>
                <span>{t('summary.connection')}</span>
              </div>
            )}

            <div className="route-destination">
              <strong>{selectedTrip.destination}</strong>
              <span>{t('summary.finalDestination')}</span>
            </div>
          </div>
        </div>

        <div className="trip-section">
          <h3>{t('summary.breakdown')}</h3>

          <div className="legs-list">
            {segments.map((segment, index) => (
              <div
                className="leg"
                key={segment.id ?? `${segment.operator}-${index}`}
              >
                <OperatorLogo segment={segment} />

                <div className="leg-info">
                  <strong>
                    {segment.mode ? `${t(modeKey(segment.mode))} ${segment.operator}` : (segment.name ?? segment.operator)}
                  </strong>

                  <span>
                    {segment.description ??
                      `${segment.origin ?? ''} → ${segment.destination ?? ''}`}
                  </span>
                </div>

                <strong className="leg-price">
                  {segment.mode === 'A pé'
                    ? t('summary.free')
                    : segment.price == null
                      ? t('home.priceTbc')
                      : formatPrice(Number(segment.price))}
                </strong>
              </div>
            ))}
          </div>
        </div>

        <div className="trip-total">
          <div>
            <strong>{t('summary.total')}</strong>
            <span>
              {segments.length === 1 ? t('summary.includes1') : t('summary.includesN', { n: segments.length })}
            </span>
          </div>

          <strong className="total-price">
            {totalPrice == null
              ? t('home.priceTbc')
              : formatPrice(totalPrice)}
          </strong>
        </div>
      </section>

      <section className="ticket-info-card">
        <div className="ticket-info-icon" aria-hidden="true">
          ▤
        </div>

        <div>
          <h3>{t('summary.ticketsTitle')}</h3>

          <p>{t('summary.ticketsText')}</p>

          <p className="ticket-info-secondary">{t('summary.ticketsText2')}</p>
        </div>
      </section>
    </div>
  )
}

export default TripSummary
