import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router'
import { QRCodeSVG } from 'qrcode.react'
import { getMyTickets } from '../services/ticketService'
import '../styles/TicketsPage.css'

/**
 * Bilhetes e viagens – área do passageiro depois da compra (UC 4.5 e UC 4.7).
 * Mostra os bilhetes por usar e o histórico, agrupados por reserva (viagem).
 */

const STATUS_LABEL = {
  VALIDO: 'Válido',
  UTILIZADO: 'Utilizado',
  ANULADO: 'Anulado',
}

function formatPrice(value) {
  return Number(value).toLocaleString('pt-PT', { style: 'currency', currency: 'EUR' })
}

function formatDate(iso) {
  return new Date(iso).toLocaleDateString('pt-PT', { day: 'numeric', month: 'long', year: 'numeric' })
}

function formatDateTime(iso) {
  return new Date(iso).toLocaleString('pt-PT', {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  })
}

/** Junta os bilhetes por reserva, para mostrar uma "viagem" com os seus troços. */
function groupByReservation(tickets) {
  const groups = new Map()
  for (const ticket of tickets) {
    if (!groups.has(ticket.reservationId)) {
      groups.set(ticket.reservationId, {
        reservationId: ticket.reservationId,
        origin: ticket.reservationOrigin,
        destination: ticket.reservationDestination,
        total: ticket.reservationTotal,
        issuedAt: ticket.issuedAt,
        tickets: [],
      })
    }
    groups.get(ticket.reservationId).tickets.push(ticket)
  }
  for (const group of groups.values()) {
    group.tickets.sort((a, b) => a.seq - b.seq)
  }
  return [...groups.values()]
}

function TicketsPage() {
  const [state, setState] = useState({ loading: true, error: '', tickets: [], offline: false, savedAt: null })
  const [tab, setTab] = useState('valid')
  const [openTicket, setOpenTicket] = useState(null)

  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    let active = true
    getMyTickets()
      .then((result) => active && setState({ loading: false, error: '', ...result }))
      .catch(
        (error) =>
          active && setState({ loading: false, error: error.message, tickets: [], offline: false, savedAt: null }),
      )
    return () => {
      active = false
    }
  }, [reloadKey])

  function reload() {
    setState((current) => ({ ...current, loading: true, error: '' }))
    setReloadKey((key) => key + 1)
  }

  useEffect(() => {
    if (!openTicket) return undefined
    const onKey = (event) => event.key === 'Escape' && setOpenTicket(null)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [openTicket])

  const validTickets = useMemo(() => state.tickets.filter((t) => t.status === 'VALIDO'), [state.tickets])
  const historyTickets = useMemo(() => state.tickets.filter((t) => t.status !== 'VALIDO'), [state.tickets])
  const trips = groupByReservation(tab === 'valid' ? validTickets : historyTickets)

  return (
    <div className="main-content tickets-page">
      <section className="tickets-intro">
        <div>
          <p className="eyebrow">ÁREA DO PASSAGEIRO</p>
          <h1>Os meus bilhetes</h1>
          <p className="tickets-subtitle">
            Mostra o QR code ao validador quando entrares. Funciona mesmo sem rede.
          </p>
        </div>

        <div className="tickets-tabs" role="tablist" aria-label="Filtrar bilhetes">
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'valid'}
            className={tab === 'valid' ? 'tab active' : 'tab'}
            onClick={() => setTab('valid')}
          >
            Por usar <span className="tab-count">{validTickets.length}</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'history'}
            className={tab === 'history' ? 'tab active' : 'tab'}
            onClick={() => setTab('history')}
          >
            Histórico <span className="tab-count">{historyTickets.length}</span>
          </button>
        </div>
      </section>

      {state.offline && (
        <div className="offline-banner" role="status">
          <strong>Sem ligação ao servidor.</strong> A mostrar os bilhetes guardados no dispositivo
          {state.savedAt ? ` (atualizados a ${formatDateTime(state.savedAt)})` : ''}.
          <button type="button" onClick={reload}>
            Tentar de novo
          </button>
        </div>
      )}

      {state.loading && (
        <div className="trip-list" aria-busy="true">
          <div className="tk-trip skeleton" />
          <div className="tk-trip skeleton" />
        </div>
      )}

      {!state.loading && state.error && (
        <div className="tickets-empty">
          <span className="empty-icon" aria-hidden="true">!</span>
          <h2>Não foi possível carregar os bilhetes</h2>
          <p>{state.error}</p>
          <button type="button" className="primary-action" onClick={reload}>
            Tentar de novo
          </button>
        </div>
      )}

      {!state.loading && !state.error && trips.length === 0 && (
        <div className="tickets-empty">
          <span className="empty-icon" aria-hidden="true">🎫</span>
          {tab === 'valid' ? (
            <>
              <h2>Não tens bilhetes por usar</h2>
              <p>Quando comprares uma viagem, os bilhetes aparecem aqui.</p>
              <Link className="primary-action" to="/">
                Pesquisar viagens
              </Link>
            </>
          ) : (
            <>
              <h2>Ainda não tens viagens no histórico</h2>
              <p>Os bilhetes já utilizados ou anulados ficam guardados aqui.</p>
            </>
          )}
        </div>
      )}

      {!state.loading && !state.error && trips.length > 0 && (
        <div className="trip-list">
          {trips.map((trip) => (
            <article key={trip.reservationId} className="tk-trip">
              <header className="trip-header">
                <div>
                  <h2>
                    {trip.origin} <span className="trip-arrow">→</span> {trip.destination}
                  </h2>
                  <p>
                    Reserva #{trip.reservationId} · comprada a {formatDate(trip.issuedAt)} ·{' '}
                    {trip.tickets.length} {trip.tickets.length === 1 ? 'bilhete' : 'bilhetes'}
                  </p>
                </div>
                <strong className="tk-total">{formatPrice(trip.total)}</strong>
              </header>

              <ol className="ticket-list">
                {trip.tickets.map((ticket) => (
                  <li key={ticket.ticketId} className={`tk-ticket ${ticket.status.toLowerCase()}`}>
                    <div className="ticket-main">
                      <div className="ticket-top">
                        <span className={`leg-badge ${ticket.operator.toLowerCase()}`}>{ticket.operator}</span>
                        <span className="ticket-transport">
                          {ticket.transport === 'COMBOIO' ? 'Comboio' : 'Autocarro'} · troço {ticket.seq}
                        </span>
                        <span className={`status-chip ${ticket.status.toLowerCase()}`}>
                          {STATUS_LABEL[ticket.status] ?? ticket.status}
                        </span>
                      </div>

                      <p className="ticket-route">
                        {ticket.origin} <span className="trip-arrow">→</span> {ticket.destination}
                      </p>
                      <p className="ticket-meta">
                        {ticket.operatorName} · {formatPrice(ticket.amount)}
                      </p>
                    </div>

                    <div className="ticket-divider" aria-hidden="true" />

                    <button
                      type="button"
                      className="ticket-qr"
                      onClick={() => setOpenTicket(ticket)}
                      aria-label={`Mostrar o QR code do bilhete ${ticket.operator}`}
                    >
                      <QRCodeSVG value={ticket.qrCode} size={76} />
                      <span>Mostrar QR</span>
                    </button>
                  </li>
                ))}
              </ol>
            </article>
          ))}
        </div>
      )}

      {openTicket && (
        <div className="qr-overlay" onClick={() => setOpenTicket(null)}>
          <div
            className="qr-dialog"
            role="dialog"
            aria-modal="true"
            aria-label="QR code do bilhete"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="qr-dialog-top">
              <span className={`leg-badge ${openTicket.operator.toLowerCase()}`}>{openTicket.operator}</span>
              <button type="button" className="qr-close" onClick={() => setOpenTicket(null)} aria-label="Fechar">
                ✕
              </button>
            </div>
            <h2>
              {openTicket.origin} → {openTicket.destination}
            </h2>
            <p className="qr-dialog-meta">{openTicket.operatorName}</p>
            <div className="qr-big">
              <QRCodeSVG value={openTicket.qrCode} size={232} />
            </div>
            <p className="qr-ref">Ref. {openTicket.ticketId}</p>
            <p className="qr-hint">Aproxima o ecrã do validador. Bilhete de demonstração, não válido para viajar.</p>
          </div>
        </div>
      )}
    </div>
  )
}

export default TicketsPage
