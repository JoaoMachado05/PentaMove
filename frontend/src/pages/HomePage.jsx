import { lazy, Suspense, useState } from 'react'
import { useNavigate } from 'react-router'
import '../styles/HomePage.css'
import { searchRoutes } from '../services/routeService'
import { createReservation } from '../services/reservationService'
import { getOperatorLogo } from '../utils/operatorLogos'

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

const STEPS = [
  { n: '1', title: 'Planeia', text: 'Compara percursos de vários operadores numa só pesquisa.' },
  { n: '2', title: 'Paga uma vez', text: 'Um único pagamento, mesmo com autocarro e comboio.' },
  { n: '3', title: 'Viaja', text: 'Os bilhetes ficam no telemóvel, também sem rede.' },
]

function today() {
  return new Date().toISOString().slice(0, 10)
}

function nextHour() {
  const d = new Date()
  d.setHours(d.getHours() + 1, 0, 0, 0)
  return d.toTimeString().slice(0, 5)
}

function formatPrice(value) {
  return value.toLocaleString('pt-PT', { style: 'currency', currency: 'EUR' })
}

function HomePage() {
  const navigate = useNavigate()
  const [form, setForm] = useState({
    origin: 'Braga',
    destination: 'Viana do Castelo',
    date: today(),
    time: nextHour(),
  })
  const [mapOpen, setMapOpen] = useState(false)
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
    setError('Indica a origem e o destino.')
    return
  }

  if (origin.toLocaleLowerCase('pt-PT') === destination.toLocaleLowerCase('pt-PT')) {
    setError('A origem e o destino têm de ser diferentes.')
    return
  }

  if (!form.date || !form.time) {
  setError('Indica a data e a hora de partida.')
  return
}

if (
  form.date === today() &&
  form.time < new Date().toTimeString().slice(0, 5)
) {
  setError('A hora de partida já passou. Escolhe uma hora futura.')
  return
}

  setError('')
  setResult(null)
  setLoading(true)

  try {
    const results = await searchRoutes({
      ...form,
      origin,
      destination,
    })

    setResult({ routes: results, origin, destination, date: form.date })
  } catch (err) {
    setError(err.message || 'Não foi possível consultar o motor de rotas.')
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
        error: err.message || 'Não foi possível reservar este percurso.',
        duplicate: err.code === 'VIAGEM_DUPLICADA',
      })
    }
  }

  return (
    <div className="home">
      <section className="home-hero">
        <div className="home-hero-inner">
          <p className="home-kicker">Pentágono Urbano · Minho</p>
          <h1>
            Uma viagem. Vários transportes.
            <span> Um só bilhete.</span>
          </h1>
          <p className="home-lead">
            Planeia, paga e viaja entre Braga, Barcelos, Guimarães, Famalicão e Viana do Castelo,
            com autocarro e comboio no mesmo percurso.
          </p>
        </div>
      </section>

      <div className="home-content">
        <form className="search-card" onSubmit={handleSearch} noValidate>
          <div className="search-places">
            <label className="search-field">
              <span>De onde</span>
              <input
                list="pentamove-cities"
                value={form.origin}
                onChange={(e) => update('origin', e.target.value)}
                placeholder="Origem"
              />
            </label>

            <button type="button" className="map-toggle" aria-haspopup="dialog" onClick={() => setMapOpen(true)}>
              Abrir mapa
            </button>

            <button type="button" className="swap-button" onClick={swap} aria-label="Trocar origem e destino">
              ⇄
            </button>

            <label className="search-field">
              <span>Para onde</span>
              <input
                list="pentamove-cities"
                value={form.destination}
                onChange={(e) => update('destination', e.target.value)}
                placeholder="Destino"
              />
            </label>
          </div>

          <label className="search-field search-small">
            <span>Data</span>
            <input type="date" value={form.date} min={today()} onChange={(e) => update('date', e.target.value)} />
          </label>

          <label className="search-field search-small">
            <span>Hora de partida</span>
            <input
              type="time"
              value={form.time}
              onChange={(e) => update('time', e.target.value)}
              required
            />
          </label>

          <button type="submit" className="search-button" disabled={loading}>
            {loading ? 'A pesquisar percursos...' : 'Pesquisar viagens'}
          </button>

          <button type="button" className="map-toggle map-toggle-mobile" aria-haspopup="dialog" onClick={() => setMapOpen(true)}>
            Abrir mapa
          </button>

          <datalist id="pentamove-cities">
            {CITIES.map((city) => (
              <option key={city} value={city} />
            ))}
          </datalist>

          {error && <p className="search-error">{error}</p>}
        </form>

        {mapOpen && (
          <Suspense fallback={<p role="status">A abrir o mapa…</p>}>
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
              <p className="eyebrow">PERCURSOS DISPONÍVEIS</p>
              <h2>
                {result.origin} → {result.destination}
              </h2>
            </div>

            {result.routes.length === 0 && (
              <p className="search-error">
                Não há viagens neste período. Experimenta outro período ou outro dia.
              </p>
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
                              {leg.mode} · {leg.label}
                            </span>
                          </span>
                        )
                      })}
                    </div>
                    <span className="route-meta">
                      {route.duration} ·{' '}
                      {route.transfers === 0
                      ? 'direto'
                      : `${route.transfers} transbordo${route.transfers === 1 ? '' : 's'}`}
                    </span>
                  </div>

                  <div className="route-action">
                    <strong className="route-price">
                      {route.price == null
                        ? 'Preço por confirmar'
                        : route.fareType === 'SIMULADA'
                          ? `${formatPrice(route.price)} · Simulado`
                          : formatPrice(route.price)}
                    </strong>
                    <button
                      type="button"
                      className="choose-button"
                      disabled={route.price == null || (choosing.routeId !== null && !choosing.error)}
                      onClick={() => handleChoose(route)}
                    >
                      {route.price == null
                        ? 'Tarifa por integrar'
                        : choosing.routeId === route.id && !choosing.error
                          ? 'A reservar…'
                          : 'Escolher'}
                    </button>
                    {choosing.routeId === route.id && choosing.error && !choosing.duplicate && (
                      <span className="choose-error">{choosing.error}</span>
                    )}
                  </div>

                  {choosing.routeId === route.id && choosing.duplicate && (
                    <div className="duplicate-warning" role="alert">
                      <p>{choosing.error} Queres comprar outra?</p>
                      <div className="duplicate-actions">
                        <button type="button" className="choose-button" onClick={() => navigate('/bilhetes')}>
                          Ver os meus bilhetes
                        </button>
                        <button type="button" className="buy-anyway" onClick={() => handleChoose(route, true)}>
                          Comprar na mesma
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
          {STEPS.map((step) => (
            <div key={step.n} className="how-step">
              <span className="how-number">{step.n}</span>
              <div>
                <h3>{step.title}</h3>
                <p>{step.text}</p>
              </div>
            </div>
          ))}
        </section>

        <section className="operators">
          <h2 className="eyebrow">OPERADORES INTEGRADOS</h2>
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
