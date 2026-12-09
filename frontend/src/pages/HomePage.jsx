import { useState } from 'react'
import { useNavigate } from 'react-router'
import '../styles/HomePage.css'
import { searchRoutes } from '../services/routeService'
import { createReservation } from '../services/reservationService'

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

const STEPS = [
  { n: '1', title: 'Planeia', text: 'Compara percursos de vários operadores numa só pesquisa.' },
  { n: '2', title: 'Paga uma vez', text: 'Um único pagamento, mesmo com autocarro e comboio.' },
  { n: '3', title: 'Viaja', text: 'Os bilhetes ficam no telemóvel, também sem rede.' },
]

function today() {
  return new Date().toISOString().slice(0, 10)
}

// Em vez de uma hora exata, o passageiro escolhe um período e vê todas as viagens que partem nele.
const PERIODS = [
  { id: 'manha', label: 'Manhã (6h–12h)', start: '06:00', end: '12:00' },
  { id: 'tarde', label: 'Tarde (12h–18h)', start: '12:00', end: '18:00' },
  { id: 'noite', label: 'Noite (18h–24h)', start: '18:00', end: '23:59' },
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

function formatPrice(value) {
  return value.toLocaleString('pt-PT', { style: 'currency', currency: 'EUR' })
}

function HomePage() {
  const navigate = useNavigate()
  const [form, setForm] = useState({
    origin: 'Braga',
    destination: 'Viana do Castelo',
    date: today(),
    period: currentPeriod(),
  })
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
    setError('Indica a origem e o destino.')
    return
  }

  if (origin.toLocaleLowerCase('pt-PT') === destination.toLocaleLowerCase('pt-PT')) {
    setError('A origem e o destino têm de ser diferentes.')
    return
  }

  if (!form.date || !form.period) {
    setError('Indica a data e o período de partida.')
    return
  }

  const interval = searchInterval(form.date, form.period)
  if (interval.minutes <= 0) {
    setError(`O período "${interval.period.label}" de hoje já terminou. Escolhe outro período ou outro dia.`)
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
            <span>Período de partida</span>
            <select value={form.period} onChange={(e) => update('period', e.target.value)}>
              {PERIODS.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.label}
                </option>
              ))}
            </select>
          </label>

          <button type="submit" className="search-button" disabled={loading}>
            {loading ? 'A pesquisar percursos...' : 'Pesquisar viagens'}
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
                <p className="eyebrow">PERCURSOS DISPONÍVEIS</p>
                <h2>
                  {form.origin} → {form.destination}
                </h2>
              </div>
              <span className="demo-badge">Motor de rotas OTP2</span>
            </div>

            {routes.length === 0 && (
              <p className="search-error">
                Não há viagens neste período. Experimenta outro período ou outro dia.
              </p>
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
                            {leg.mode} · {leg.label}
                          </span>
                        </span>
                      ))}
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
          <p className="eyebrow">OPERADORES INTEGRADOS</p>
          <ul className="operator-list">
            {OPERATORS.map((operator) => (
              <li key={operator.code} className="operator-item">
                <span className={`leg-badge ${operator.code.toLowerCase()}`}>{operator.code}</span>
                <div>
                  <strong>{operator.name}</strong>
                  <span>{operator.type}</span>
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
