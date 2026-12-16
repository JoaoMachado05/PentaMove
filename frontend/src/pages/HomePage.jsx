import { lazy, Suspense, useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import '../styles/HomePage.css'
import { listDepartures, searchRoutes } from '../services/routeService'
import { createReservation } from '../services/reservationService'
import { getOperatorLogo } from '../utils/operatorLogos'
import { modeKey, useI18n } from '../i18n/I18nProvider'

const TripMapPicker = lazy(() => import('../components/TripMapPicker'))

const CITIES = ['Braga', 'Barcelos', 'Guimarães', 'Vila Nova de Famalicão', 'Viana do Castelo']

const OPERATORS = [
  { logo: 'tub.png', name: 'Transportes Urbanos de Braga' },
  { logo: 'guimabus.png', name: 'Guimabus' },
  { logo: 'cp.webp', name: 'CP – Comboios de Portugal' },
  { logo: 'tuba.png', name: 'Transportes Urbanos de Barcelos' },
  { logo: 'mobiave.svg', name: 'MobiAve' },
  { logo: 'cimave.png', name: 'CIM Ave' },
  { logo: 'cimcavado.png', name: 'CIM Cavado' },
]

const STEPS = ['1', '2', '3']

function today() {
  return new Date().toISOString().slice(0, 10)
}

function nextHour() {
  const d = new Date()
  d.setHours(d.getHours() + 1, 0, 0, 0)
  return d.toTimeString().slice(0, 5)
}

function HomePage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { t, money: formatPrice } = useI18n()
  // Vindo do assistente de viagem ("Comprar o regresso"): a pesquisa já vem preenchida com a volta.
  const returnTrip = location.state?.returnTrip
  
  const [form, setForm] = useState(() => ({
    origin: returnTrip?.origin ?? '',
    destination: returnTrip?.destination ?? '',
    date: returnTrip?.date && returnTrip.date >= today() ? returnTrip.date : today(),
    time: returnTrip?.time ?? nextHour(),
  }))

  const [mapOpen, setMapOpen] = useState(false)
  // Partidas que existem mesmo nesse dia (a "Hora de partida" só deixa escolher estas).
  const [departures, setDepartures] = useState({ key: '', loading: false, list: [], error: '' })
  const departuresKey = `${form.origin.trim()}|${form.destination.trim()}|${form.date}`

  useEffect(() => {
    const origin = form.origin.trim()
    const destination = form.destination.trim()
    if (!origin || !destination || !form.date || origin.toLocaleLowerCase() === destination.toLocaleLowerCase()) return
    const controller = new AbortController()
    // espera um pouco: enquanto a pessoa escreve a morada, não se pergunta ao motor a cada letra
    const timer = setTimeout(async () => {
      setDepartures({ key: departuresKey, loading: true, list: [], error: '' })
      try {
        const list = await listDepartures({ origin, destination, date: form.date, signal: controller.signal })
        setDepartures({ key: departuresKey, loading: false, list, error: '' })
        // fica a hora escolhida se existir; senão a primeira partida a seguir (ou a primeira do dia)
        setForm((current) => ({
          ...current,
          time: list.includes(current.time) ? current.time : (list.find((t) => t >= current.time) ?? list[0] ?? ''),
        }))
      } catch (err) {
        if (!controller.signal.aborted) setDepartures({ key: departuresKey, loading: false, list: [], error: err.message })
      }
    }, 500)
    return () => {
      clearTimeout(timer)
      controller.abort()
    }
  }, [departuresKey, form.origin, form.destination, form.date])
  const [result, setResult] = useState(null)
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

  if (!form.date || !form.time) {
  setError(t('home.error.whenTime'))
  return
}

if (
  form.date === today() &&
  form.time < new Date().toTimeString().slice(0, 5)
) {
  setError(t('home.error.past'))
  return
}

  setError('')
  setResult(null)
  setLoading(true)

  try {
    const results = (await searchRoutes({
      ...form,
      origin,
      destination,
      windowMinutes: 30,
    })).filter((route) => route.departure === form.time)

    setResult({ routes: results, origin, destination, date: form.date })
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
      const departureAt = new Date(`${result.date}T${route.departure}:00`)
      const reservation = await createReservation({
        allowDuplicate,
        origin: result.origin,
        destination: result.destination,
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
            origin: result.origin,
            destination: result.destination,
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
        {returnTrip && !result && <p className="return-hint">↩ {t('home.returnTrip')}</p>}

        <form className="search-card" onSubmit={handleSearch} noValidate>
          <div className="search-places">
            <label className="search-field">
              <span>{t('home.from')}</span>
              <input
                list="pentamove-cities"
                value={form.origin}
                onChange={(e) => update('origin', e.target.value)}
                placeholder="Braga"
              />
            </label>

            <button type="button" className="map-toggle" aria-haspopup="dialog" onClick={() => setMapOpen(true)}>
              {t('home.openMap')}
            </button>

            <button type="button" className="swap-button" onClick={swap} aria-label={t('home.swap')}>
              ⇄
            </button>

            <label className="search-field">
              <span>{t('home.to')}</span>
              <input
                list="pentamove-cities"
                value={form.destination}
                onChange={(e) => update('destination', e.target.value)}
                placeholder="Viana do Castelo"
              />
            </label>
          </div>

          <label className="search-field search-small">
            <span>{t('home.date')}</span>
            <input type="date" value={form.date} min={today()} onChange={(e) => update('date', e.target.value)} />
          </label>

          <label className="search-field search-small">
            <span>{t('home.time')}</span>
<select
              value={form.time}
              onChange={(e) => update('time', e.target.value)}
              disabled={departures.loading || departures.list.length === 0}
              required
            >
              {departures.loading && <option value={form.time}>{t('home.loadingTimes')}</option>}
              {!departures.loading && departures.list.length === 0 && (
                <option value="">{departures.error ? t('home.departuresError') : t('home.noDepartures')}</option>
              )}
              {!departures.loading && departures.list.map((time) => (
                <option key={time} value={time}>{time}</option>
              ))}
            </select>
          </label>

          <button type="submit" className="search-button" disabled={loading}>
            {loading ? t('home.searching') : t('home.search')}
          </button>

          <button type="button" className="map-toggle map-toggle-mobile" aria-haspopup="dialog" onClick={() => setMapOpen(true)}>
            {t('home.openMap')}
          </button>

          <datalist id="pentamove-cities">
            {CITIES.map((city) => (
              <option key={city} value={city} />
            ))}
          </datalist>

          {error && <p className="search-error">{error}</p>}
        </form>

        {mapOpen && (
          <Suspense fallback={<p role="status">{t('home.mapLoading')}</p>}>
            <TripMapPicker origin={form.origin} destination={form.destination}
              onClose={() => setMapOpen(false)}
              onApply={(places) => {
                setForm((current) => ({ ...current, ...places }))
                setError('')
                setMapOpen(false)
              }}
            />
          </Suspense>
        )}

        {result && (
          <section className="results" aria-live="polite">
            <div className="results-header">
              <p className="eyebrow">{t('home.results')}</p>
              <h2>
                {result.origin} → {result.destination}
              </h2>
            </div>

            {result.routes.length === 0 && (
              <p className="search-error">{t('home.noResultsTime')}</p>
            )}

            <ul className="route-list">
              {result.routes.map((route) => (
                <li key={route.id} className="route-card">
                  <div className="route-times">
                    <strong>{route.departure}</strong>
                    <span className="route-line" aria-hidden="true" />
                    <strong>{route.arrival}</strong>
                  </div>

                  <div className="route-info">
                    <span className="route-tag">{route.tag}</span>
                    <div className="route-legs">
                      {route.legs.map((leg, index) => {
                        const logo = getOperatorLogo(leg)
                        return (
                          <span key={index} className="route-leg">
                            {index > 0 && <span className="leg-arrow">›</span>}
                            {logo ? (
                              <img className="route-operator-logo" src={logo} alt={leg.operator} />
                            ) : (
                              <span className={`leg-badge ${leg.operator.toLowerCase()}`}>{leg.operator}</span>
                            )}
                            <span className="leg-label">
                              {t(modeKey(leg.mode))} · {leg.label}
                            </span>
                          </span>
                        )
                      })}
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
                    <div className="route-price">
                      {route.price == null ? (
                        <strong>{t('home.priceTbc')}</strong>
                      ) : (
                        <>
                          <strong>{formatPrice(route.price)}</strong>
                          {route.fareType === 'SIMULADA' && (
                            <span className="route-price-note">
                              {t('home.simulated')}
                            </span>
                          )}
                        </>
                      )}
                    </div>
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
          <h2 className="eyebrow">{t('home.operators')}</h2>
          <div className="operator-window">
            <ul className="operator-list">
              {[...OPERATORS, ...OPERATORS].map(({ name, logo }, index) => (
                <li key={index} aria-hidden={index >= OPERATORS.length || undefined}>
                  <img src={`/logos/${logo}`} alt={index < OPERATORS.length ? name : ''} />
                </li>
              ))}
            </ul>
          </div>
        </section>
      </div>
    </div>
  )
}

export default HomePage
