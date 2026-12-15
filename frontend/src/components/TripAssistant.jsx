import { useState } from 'react'
import { useNavigate } from 'react-router'
import { planTrip } from '../services/assistantService'
import { useI18n } from '../i18n/I18nProvider'
import '../styles/TripAssistant.css'

/** AAAA-MM-DD (hora local) da partida da viagem, ou hoje. */
function tripDate(trip) {
  const d = trip?.departureAt ? new Date(trip.departureAt) : new Date()
  const local = new Date(d.getTime() - d.getTimezoneOffset() * 60000)
  return local.toISOString().slice(0, 10)
}

/** Hora do regresso: a sugerida pela IA, ou 3 horas depois da chegada, ou 17:00. */
function returnTime(suggestion, arrival) {
  if (/^\d{2}:\d{2}$/.test(suggestion ?? '')) return suggestion
  const [h, m] = (arrival ?? '').split(':').map(Number)
  if (Number.isNaN(h) || Number.isNaN(m)) return '17:00'
  return `${String(Math.min(h + 3, 22)).padStart(2, '0')}:${String(m).padStart(2, '0')}`
}

/**
 * Assistente de viagem, depois de a compra estar concluída:
 * pergunta se a viagem é de passeio ou de trabalho e, se for passeio, mostra sítios no destino
 * (escolhidos pela IA a partir da lista verificada do backend) e deixa comprar o regresso.
 */
function TripAssistant({ trip }) {
  const { t, lang } = useI18n()
  const navigate = useNavigate()
  const [state, setState] = useState({ purpose: null, loading: false, error: '', plan: null })
  const city = trip?.destination

  if (!city) return null

  async function choose(purpose) {
    setState({ purpose, loading: true, error: '', plan: null })
    try {
      const plan = await planTrip({ city, purpose, language: lang, arrival: trip.arrival, date: tripDate(trip) })
      setState({ purpose, loading: false, error: '', plan })
    } catch (error) {
      setState({ purpose, loading: false, error: error.message || t('ai.error'), plan: null })
    }
  }

  function buyReturn() {
    const plan = state.plan
    navigate('/', {
      state: {
        returnTrip: {
          origin: trip.destination,
          destination: trip.origin,
          date: tripDate(trip),
          time: returnTime(plan?.returnSuggestion, trip.arrival),
        },
      },
    })
  }

  return (
    <section className="trip-assistant" aria-live="polite">
      <div className="ta-head">
        <span className="ta-icon" aria-hidden="true">✦</span>
        <div>
          <p className="eyebrow">{t('ai.kicker')}</p>
          {!state.plan && <h3>{t('ai.question', { city })}</h3>}
          {state.plan && <h3>{state.plan.intro}</h3>}
        </div>
      </div>

      {!state.plan && !state.loading && (
        <div className="ta-choices">
          <button type="button" className="ta-choice" onClick={() => choose('LAZER')}>
            <span aria-hidden="true">🧭</span> {t('ai.leisure')}
          </button>
          <button type="button" className="ta-choice" onClick={() => choose('TRABALHO')}>
            <span aria-hidden="true">💼</span> {t('ai.work')}
          </button>
        </div>
      )}

      {state.loading && (
        <p className="ta-loading">
          <span className="ta-dot" />
          <span className="ta-dot" />
          <span className="ta-dot" />
          {t('ai.loading', { city })}
        </p>
      )}

      {state.error && <p className="ta-error">{state.error}</p>}

      {state.plan && state.plan.places.length > 0 && (
        <>
          <ol className="ta-places">
            {state.plan.places.map((place) => (
              <li key={place.id} className="ta-place">
                <div className="ta-place-top">
                  <span className={`ta-cat ta-cat-${place.category.toLowerCase()}`}>{t(`ai.cat.${place.category}`)}</span>
                  <span className="ta-walk">
                    {t('ai.walk', { n: place.walkMinutes })} · {t('ai.visit', { n: place.visitMinutes })}
                  </span>
                </div>
                <h4>{place.name}</h4>
                {place.why && <p className="ta-why">{place.why}</p>}
                <p className="ta-desc">{place.description}</p>
                {place.tip && <p className="ta-tip">💡 {place.tip}</p>}
                {/* Pesquisa pelo nome: as coordenadas da lista são aproximadas (servem para o tempo a pé). */}
                <a
                  className="ta-map"
                  href={`https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(`${place.name}, ${city}`)}`}
                  target="_blank"
                  rel="noreferrer"
                >
                  {t('ai.map')} ↗
                </a>
              </li>
            ))}
          </ol>

          {state.plan.returnSuggestion && (
            <p className="ta-return">{t('ai.return', { time: state.plan.returnSuggestion })}</p>
          )}

          <div className="ta-actions">
            <button type="button" className="ta-buy-return" onClick={buyReturn}>
              {t('ai.buyReturn')}
            </button>
            <button type="button" className="ta-link" onClick={() => setState({ purpose: null, loading: false, error: '', plan: null })}>
              {t('ai.change')}
            </button>
          </div>

          <p className="ta-badge">{state.plan.aiUsed ? t('ai.aiBadge') : t('ai.baseBadge')}</p>
        </>
      )}

      {state.plan && state.plan.places.length === 0 && (
        <div className="ta-actions">
          <button type="button" className="ta-link" onClick={() => setState({ purpose: null, loading: false, error: '', plan: null })}>
            {t('ai.change')}
          </button>
        </div>
      )}
    </section>
  )
}

export default TripAssistant
