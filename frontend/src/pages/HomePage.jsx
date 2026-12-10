import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import '../styles/HomePage.css'
import { searchRoutes } from '../services/routeService'
import { createReservation } from '../services/reservationService'
import { modeKey, useI18n } from '../i18n/I18nProvider'

/**
 * Página inicial – pesquisa de viagens (UC 3.1 Planear Viagem de A para B).
 *
 * O formulário e o aspeto estão feitos. Os percursos ainda são dados de demonstração
 * (DEMO_ROUTES): quando o motor de rotas estiver pronto, basta trocar a função
 * searchRoutes() por uma chamada à API, que devolva percursos com o mesmo formato.
 */

const CITIES = ['Braga', 'Barcelos', 'Guimarães', 'Vila Nova de Famalicão', 'Viana do Castelo']

const OPERATORS = [
  { code: 'TUB', name: 'Transportes Urbanos de Braga', type: 'Autocarro' },
  { code: 'GUIMABUS', name: 'Guimabus', type: 'Autocarro' },
  { code: 'TRANSDEV', name: 'Transdev', type: 'Autocarro' },
  { code: 'CP', name: 'CP – Comboios de Portugal', type: 'Comboio' },
]

const STEPS = ['1', '2', '3']

function today() {
  return new Date().toISOString().slice(0, 10)
}

// Em vez de uma hora exata, o passageiro escolhe um período e vê todas as viagens que partem nele.
const PERIODS = [
  { id: 'manha', start: '06:00', end: '12:00' },
  { id: 'tarde', start: '12:00', end: '18:00' },
  { id: 'noite', start: '18:00', end: '23:59' },
]

function currentPeriod() {
  const hour = new Date().getHours()
  return hour < 12 ? 'manha' : hour < 18 ? 'tarde' : 'noite'
}

function minutesOf(time) {
  const [h, m] = time.split(':').map(Number)
  return h * 60 + m
}

/** Início e fim da pesquisa. Se for hoje e o período já começou, começa agora. */
function searchInterval(date, periodId) {
  const period = PERIODS.find((p) => p.id === periodId) ?? PERIODS[0]
  let start = period.start
  if (date === today()) {
    const now = new Date().toTimeString().slice(0, 5)
    if (now > start) start = now
  }
  return { period, start, end: period.end, minutes: minutesOf(period.end) - minutesOf(start) }
}

function HomePage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { t, money: formatPrice } = useI18n()
  // Vindo do assistente ("Comprar o regresso"): a pesquisa já vem preenchida com a volta.
  const returnTrip = location.state?.returnTrip
  const [form, setForm] = useState(() => ({
    origin: returnTrip?.origin ?? 'Braga',
    destination: returnTrip?.destination ?? 'Viana do Castelo',
    date: returnTrip?.date && returnTrip.date >= today() ? returnTrip.date : today(),
    period: returnTrip?.period ?? currentPeriod(),
  }))
  const [routes, setRoutes] = useState(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [choosing, setChoosing] = useState({ routeId: null, error: '', duplicate: false })

  function update(field, value) {
    setForm((current) => ({ ...current, [field]: value }))
  }

  function swap() {
    setForm((current) => ({ ...current, origin: current.destination, destination: current.origin }))
  }

  async function handleSearch(event) {
  event.preventDefault()

  const origin = form.origin.trim()
  const destination = form.destination.trim()

  if (!origin || !destination) {
    setError(t('home.error.places'))
    return
  }

  if (origin.toLocaleLowerCase('pt-PT') === destination.toLocaleLowerCase('pt-PT')) {
    setError(t('home.error.same'))
    return
  }

  if (!form.date || !form.period) {
    setError(t('home.error.when'))
    return
  }

  const interval = searchInterval(form.date, form.period)
  if (interval.minutes <= 0) {
    setError(t('home.error.periodOver', { period: t(`home.period.${interval.period.id}`) }))
    return
  }

  setError('')
  setRoutes(null)
  setLoading(true)

  try {
    const results = await searchRoutes({
      ...form,
      origin,
      destination,
      time: interval.start,
      endTime: interval.end,
      windowMinutes: interval.minutes,
    })

    setRoutes(results)
  } catch (err) {
    setError(err.message || t('home.error.engine'))
  } finally {
    setLoading(false)
  }
}


  /**
   * Cria a reserva (por pagar) com o percurso escolhido e segue para o pagamento dessa reserva
   * (UC 4.1 -> UC 4.2). Cada "Escolher" é uma reserva nova: dá para marcar outro dia ou o regresso.
   * Os troços a pé não têm bilhete, por isso não entram na reserva.
   */
  async function handleChoose(route, allowDuplicate = false) {
    setChoosing({ routeId: route.id, error: '', duplicate: false })
    try {
      const departureAt = new Date(`${form.date}T${route.departure}:00`)
      const reservation = await createReservation({
        allowDuplicate,
        origin: form.origin,
        destination: form.destination,
        departureAt: Number.isNaN(departureAt.getTime()) ? null : departureAt.toISOString(),
        legs: route.legs
          .filter((leg) => leg.mode !== 'A pé')
          .map((leg) => ({
            operator: leg.operatorCode,
            origin: leg.origin,
            destination: leg.destination,
            price: leg.price,
            name: `${leg.mode} ${leg.operator}`,
            description: leg.label,
          })),
      })

      navigate('/pagamento', {
        state: {
          trip: {
            id: route.id,
            reservationId: reservation.id,
            origin: form.origin,
            destination: form.destination,
            departure: route.departure,
            departureAt: reservation.departureAt,
            arrival: route.arrival,
            duration: route.duration,
            totalPrice: route.price,
            passengerName: 'Ana',
            fareType: route.fareType,
            segments: route.legs.map((leg, index) => ({
              id: `${route.id}-${index}`,
              operator: leg.operator,
              operatorCode: leg.operatorCode,
              mode: leg.mode,
              name: `${leg.mode} ${leg.operator}`,
              description: leg.label,
              origin: leg.origin,
              destination: leg.destination,
              price: leg.price,
              fareType: leg.fareType,
              fareDescription: leg.fareDescription,
            })),
          },
        },
      })
    } catch (err) {
      setChoosing({
        routeId: route.id,
        error: err.message || t('home.error.reserve'),
        duplicate: err.code === 'VIAGEM_DUPLICADA',
      })
    }
  }

  return (
    <div className="home">
      <section className="home-hero">
        <div className="home-hero-inner">
          <p className="home-kicker">{t('home.kicker')}</p>
          <h1>
            {t('home.title1')}
            <span>{t('home.title2')}</span>
          </h1>
          <p className="home-lead">{t('home.lead')}</p>
        </div>
      </section>

      <div className="home-content">
        {returnTrip && !routes && <p className="return-hint">↩ {t('home.returnTrip')}</p>}

        <form className="search-card" onSubmit={handleSearch} noValidate>
          <div className="search-places">
            <label className="search-field">
              <span>{t('home.from')}</span>
              <input
                list="pentamove-cities"
                value={form.origin}
                onChange={(e) => update('origin', e.target.value)}
                placeholder={t('home.originPlaceholder')}
              />
            </label>

            <button type="button" className="swap-button" onClick={swap} aria-label={t('home.swap')}>
              ⇄
            </button>

            <label className="search-field">
              <span>{t('home.to')}</span>
              <input
                list="pentamove-cities"
                value={form.destination}
                onChange={(e) => update('destination', e.target.value)}
                placeholder={t('home.destinationPlaceholder')}
              />
            </label>
          </div>

          <label className="search-field search-small">
            <span>{t('home.date')}</span>
            <input type="date" value={form.date} min={today()} onChange={(e) => update('date', e.target.value)} />
          </label>

          <label className="search-field search-small">
            <span>{t('home.period')}</span>
            <select value={form.period} onChange={(e) => update('period', e.target.value)}>
              {PERIODS.map((p) => (
                <option key={p.id} value={p.id}>
                  {t(`home.period.${p.id}`)}
                </option>
              ))}
            </select>
          </label>

          <button type="submit" className="search-button" disabled={loading}>
            {loading ? t('home.searching') : t('home.search')}
          </button>

          <datalist id="pentamove-cities">
            {CITIES.map((city) => (
              <option key={city} value={city} />
            ))}
          </datalist>

          {error && <p className="search-error">{error}</p>}
        </form>

        {routes && (
          <section className="results" aria-live="polite">
            <div className="results-header">
              <div>
                <p className="eyebrow">{t('home.results')}</p>
                <h2>
                  {form.origin} → {form.destination}
                </h2>
              </div>
              <span className="demo-badge">{t('home.engine')}</span>
            </div>

            {routes.length === 0 && (
              <p className="search-error">{t('home.noResults')}</p>
            )}

            <ul className="route-list">
              {routes.map((route) => (
                <li key={route.id} className="route-card">
                  <div className="route-times">
                    <strong>{route.departure}</strong>
                    <span className="route-line" aria-hidden="true" />
                    <strong>{route.arrival}</strong>
                  </div>

                  <div className="route-info">
                    <span className="route-tag">{route.tag}</span>
                    <div className="route-legs">
                      {route.legs.map((leg, index) => (
                        <span key={index} className="route-leg">
                          {index > 0 && <span className="leg-arrow">›</span>}
                          <span className={`leg-badge ${leg.operator.toLowerCase()}`}>{leg.operator}</span>
                          <span className="leg-label">
                            {t(modeKey(leg.mode))} · {leg.label}
                          </span>
                        </span>
                      ))}
                    </div>
                    <span className="route-meta">
                      {route.duration} ·{' '}
                      {route.transfers === 0
                        ? t('home.direct')
                        : route.transfers === 1
                          ? t('home.transfers1')
                          : t('home.transfersN', { n: route.transfers })}
                    </span>
                  </div>

                  <div className="route-action">
                    <strong className="route-price">
                      {route.price == null
                        ? t('home.priceTbc')
                        : route.fareType === 'SIMULADA'
                          ? `${formatPrice(route.price)} · ${t('home.simulated')}`
                          : formatPrice(route.price)}
                    </strong>
                    <button
                      type="button"
                      className="choose-button"
                      disabled={route.price == null || (choosing.routeId !== null && !choosing.error)}
                      onClick={() => handleChoose(route)}
                    >
                      {route.price == null
                        ? t('home.fareMissing')
                        : choosing.routeId === route.id && !choosing.error
                          ? t('home.reserving')
                          : t('home.choose')}
                    </button>
                    {choosing.routeId === route.id && choosing.error && !choosing.duplicate && (
                      <span className="choose-error">{choosing.error}</span>
                    )}
                  </div>

                  {choosing.routeId === route.id && choosing.duplicate && (
                    <div className="duplicate-warning" role="alert">
                      <p>{choosing.error} {t('home.duplicateAsk')}</p>
                      <div className="duplicate-actions">
                        <button type="button" className="choose-button" onClick={() => navigate('/bilhetes')}>
                          {t('home.seeTickets')}
                        </button>
                        <button type="button" className="buy-anyway" onClick={() => handleChoose(route, true)}>
                          {t('home.buyAnyway')}
                        </button>
                      </div>
                    </div>
                  )}
                </li>
              ))}
            </ul>
          </section>
        )}

        <section className="how-it-works">
          {STEPS.map((n) => (
            <div key={n} className="how-step">
              <span className="how-number">{n}</span>
              <div>
                <h3>{t(`home.step${n}.title`)}</h3>
                <p>{t(`home.step${n}.text`)}</p>
              </div>
            </div>
          ))}
        </section>

        <section className="operators">
          <p className="eyebrow">{t('home.operators')}</p>
          <ul className="operator-list">
            {OPERATORS.map((operator) => (
              <li key={operator.code} className="operator-item">
                <span className={`leg-badge ${operator.code.toLowerCase()}`}>{operator.code}</span>
                <div>
                  <strong>{operator.name}</strong>
                  <span>{t(modeKey(operator.type))}</span>
                </div>
              </li>
            ))}
          </ul>
        </section>
      </div>
    </div>
  )
}

export default HomePage
