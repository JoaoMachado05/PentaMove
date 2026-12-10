
import '../styles/TripSummary.css'

const operatorLogos = new Map([
  ['TUB', 'tub.png'],
  ['TUB_BRAGA', 'tub.png'],
  ['TRANSPORTES URBANOS DE BRAGA', 'tub.png'],
  ['CP', 'cp.webp'],
  ['GUIMABUS', 'guimabus.png'],
  ['TUBA', 'tuba.png'],
  ['TUBA_BCL', 'tuba.png'],
  ['MOBIAVE', 'mobiave.svg'],
  ['AVE', 'cimave.png'],
  ['AVE MOBILIDADE', 'cimave.png'],
  ['CAV_L1', 'cimcavado.png'],
  ['CAV_L2', 'cimcavado.png'],
  ['MOV CÁVADO', 'cimcavado.png'],
  ['TRANSDEV & AVIC CÁVADO', 'cimcavado.png'],
])

function OperatorLogo({ segment }) {
  const operator = String(segment.operator).trim()
  const code = segment.operatorCode?.trim().toUpperCase()
  const logo = segment.mode === 'A pé' ? undefined : operatorLogos.get(code) ?? operatorLogos.get(operator.toUpperCase())

  if (logo) {
    return (
      <div className="operator-logo">
        <img src={`/logos/${logo}`} alt={operator} />
      </div>
    )
  }

  const normalized = operator.toLowerCase()
  const style = normalized.includes('tub') ? 'tub' : normalized.includes('cp') ? 'cp' : 'other'
  return <div className={`operator-logo ${style}`}>{segment.operator}</div>
}

function TripSummary({ trip }) {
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

  const formatPrice = (price) =>
    Number(price).toLocaleString('pt-PT', {
      style: 'currency',
      currency: 'EUR',
    })

  return (
    <div className="trip-column">
      <section className="trip-card">
        <div className="trip-heading">
          <div>
            <p className="eyebrow">RESUMO DA VIAGEM</p>

            <h2>
              {selectedTrip.origin}
              {' '}
              <span>→</span>
              {' '}
              {selectedTrip.destination}
            </h2>

            <p className="trip-subtitle">
              {segments.length} {segments.length === 1 ? 'percurso' : 'percursos'}
              {' · '}
              {operators.length} {operators.length === 1 ? 'operador' : 'operadores'}
            </p>
          </div>

          <span className="trip-badge">
            ↗ {operators.length > 1 ? 'Multimodal' : 'Direto'}
          </span>
        </div>

        <div className="route-panel">
          <div className="route-track">
            <div className="route-point">
              <span className="route-dot start-dot" />
              <span>Partida</span>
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
                <span>Ligação</span>
              </div>
            )}

            <span className="route-line" />

            <div className="route-point destination-point">
              <span className="route-dot end-dot" />
              <span>Destino</span>
            </div>
          </div>

          <div className="route-locations">
            <div>
              <strong>{selectedTrip.origin}</strong>
              <span>Origem</span>
            </div>

            {segments.length > 1 && (
              <div className="route-middle">
                <strong>
                  {selectedTrip.connection ?? 'Transbordo'}
                </strong>
                <span>Ligação</span>
              </div>
            )}

            <div className="route-destination">
              <strong>{selectedTrip.destination}</strong>
              <span>Destino final</span>
            </div>
          </div>
        </div>

        <div className="trip-section">
          <h3>Discriminação dos transportes</h3>

          <div className="legs-list">
            {segments.map((segment, index) => (
              <div
                className="leg"
                key={segment.id ?? `${segment.operator}-${index}`}
              >
                <OperatorLogo segment={segment} />

                <div className="leg-info">
                  <strong>
                    {segment.name ?? segment.operator}
                  </strong>

                  <span>
                    {segment.description ??
                      `${segment.origin ?? ''} → ${segment.destination ?? ''}`}
                  </span>
                </div>

                <strong className="leg-price">
                  {segment.mode === 'A pé'
                    ? 'Gratuito'
                    : segment.price == null
                      ? 'Preço por confirmar'
                      : formatPrice(Number(segment.price))}
                </strong>
              </div>
            ))}
          </div>
        </div>

        <div className="trip-total">
          <div>
            <strong>Total da viagem</strong>
            <span>
              Inclui {segments.length}{' '}
              {segments.length === 1 ? 'percurso' : 'percursos'}
            </span>
          </div>

          <strong className="total-price">
            {totalPrice == null
              ? 'Preço por confirmar'
              : formatPrice(totalPrice)}
          </strong>
        </div>
      </section>

      <section className="ticket-info-card">
        <div className="ticket-info-icon" aria-hidden="true">
          ▤
        </div>

        <div>
          <h3>Emissão dos teus bilhetes</h3>

          <p>
            Os bilhetes dos operadores selecionados ficarão disponíveis
            após a confirmação do pagamento e a emissão bem-sucedida.
          </p>

          <p className="ticket-info-secondary">
            Poderás consultar os títulos de transporte na tua área de bilhetes.
          </p>
        </div>
      </section>
    </div>
  )
}

export default TripSummary
