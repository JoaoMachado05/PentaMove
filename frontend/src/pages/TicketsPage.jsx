import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router'
import { QRCodeSVG } from 'qrcode.react'
import { cancelTrip, clearHistory, getMyTickets, validateTicket } from '../services/ticketService'
import { getOperatorLogo } from '../utils/operatorLogos'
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
    weekday: 'short',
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
        status: ticket.reservationStatus,
        departureAt: ticket.departureAt,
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

/**
 * Etiqueta da viagem no histórico: cancelada ou concluída.
 * Vê todos os bilhetes da reserva (não só os do separador), para uma viagem a meio não aparecer como concluída.
 */
function tripLabel(trip, allTickets) {
  if (trip.status === 'CANCELADA') return { text: 'Viagem cancelada', className: 'anulado' }
  const reservationTickets = allTickets.filter((ticket) => ticket.reservationId === trip.reservationId)
  if (reservationTickets.every((ticket) => ticket.status === 'UTILIZADO')) {
    return { text: 'Viagem concluída', className: 'utilizado' }
  }
  return null
}

function TicketOperator({ ticket }) {
  const [unavailableLogo, setUnavailableLogo] = useState(null)
  const logo = getOperatorLogo(ticket)

  if (logo && logo !== unavailableLogo) {
    return (
      <img
        className="ticket-operator-logo"
        src={logo}
        alt={ticket.operatorName || ticket.operator}
        onError={() => setUnavailableLogo(logo)}
      />
    )
  }

  return <span className={`leg-badge ${ticket.operator.toLowerCase()}`}>{ticket.operator}</span>
}

function TicketsPage() {
  const [state, setState] = useState({ loading: true, error: '', tickets: [], offline: false, savedAt: null })
  const [tab, setTab] = useState('valid')
  const [openTicket, setOpenTicket] = useState(null)
  const [validation, setValidation] = useState({ busy: false, error: '', done: false })
  const [cancelling, setCancelling] = useState({ reservationId: null, busy: false, error: '' })
  const [notice, setNotice] = useState('')
  const [clearing, setClearing] = useState({ confirm: false, busy: false, error: '' })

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

  function openQr(ticket) {
    setValidation({ busy: false, error: '', done: false })
    setOpenTicket(ticket)
  }

  function closeQr() {
    setOpenTicket(null)
    if (validation.done) reload()
  }

  /** Cenário 2: o validador lê o QR code e o bilhete passa a "Utilizado". */
  async function handleValidate() {
    setValidation({ busy: true, error: '', done: false })
    try {
      const updated = await validateTicket(openTicket.ticketId)
      setOpenTicket(updated)
      setValidation({ busy: false, error: '', done: true })
    } catch (error) {
      setValidation({ busy: false, error: error.message, done: false })
    }
  }

  /** Cancelar a viagem: anula os bilhetes e devolve o valor (simulado). */
  async function handleCancel(reservationId) {
    setCancelling({ reservationId, busy: true, error: '' })
    try {
      const result = await cancelTrip(reservationId)
      setCancelling({ reservationId: null, busy: false, error: '' })
      setNotice(
        `Viagem cancelada. Os bilhetes foram anulados e ${formatPrice(result.refundedAmount)} foram devolvidos (simulação).`,
      )
      reload()
    } catch (error) {
      setCancelling({ reservationId, busy: false, error: error.message })
    }
  }

  /** Limpar o histórico: os bilhetes usados e anulados deixam de aparecer aqui. */
  async function handleClearHistory() {
    setClearing({ confirm: true, busy: true, error: '' })
    try {
      await clearHistory()
      setClearing({ confirm: false, busy: false, error: '' })
      setNotice('Histórico limpo.')
      reload()
    } catch (error) {
      setClearing({ confirm: true, busy: false, error: error.message })
    }
  }

  useEffect(() => {
    if (!openTicket) return undefined
    const onKey = (event) => event.key === 'Escape' && closeQr()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  })

  const validTickets = useMemo(() => state.tickets.filter((t) => t.status === 'VALIDO'), [state.tickets])
  const historyTickets = useMemo(() => state.tickets.filter((t) => t.status !== 'VALIDO'), [state.tickets])
  const trips = groupByReservation(tab === 'valid' ? validTickets : historyTickets)

  // Viagens canceladas (uma por reserva) e o total devolvido, para o resumo do Histórico.
  const refunds = useMemo(() => {
    const cancelled = new Map()
    for (const ticket of state.tickets) {
      if (ticket.reservationStatus === 'CANCELADA') cancelled.set(ticket.reservationId, Number(ticket.reservationTotal))
    }
    return { count: cancelled.size, total: [...cancelled.values()].reduce((sum, value) => sum + value, 0) }
  }, [state.tickets])
  if (tab === 'valid') {
    // Por usar: a próxima viagem primeiro.
    trips.sort((a, b) => (a.departureAt ?? '9999').localeCompare(b.departureAt ?? '9999'))
  }

  /** Só se pode cancelar uma viagem paga em que nenhum bilhete foi usado. */
  function canCancel(reservationId) {
    const all = state.tickets.filter((t) => t.reservationId === reservationId)
    return all.length > 0 && all[0].reservationStatus === 'PAGA' && all.every((t) => t.status === 'VALIDO')
  }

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

      {notice && (
        <div className="tk-notice" role="status">
          <span>{notice}</span>
          <button type="button" onClick={() => setNotice('')} aria-label="Fechar aviso">
            ✕
          </button>
        </div>
      )}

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

      {!state.loading && !state.error && tab === 'history' && historyTickets.length > 0 && (
        <div className="history-bar">
          {refunds.count > 0 ? (
            <div className="refund-summary">
              <span className="refund-label">Total devolvido</span>
              <strong>{formatPrice(refunds.total)}</strong>
              <span className="refund-count">
                {refunds.count} {refunds.count === 1 ? 'viagem cancelada' : 'viagens canceladas'} · devolução simulada
              </span>
            </div>
          ) : (
            <span className="refund-count">Viagens feitas e canceladas.</span>
          )}

          {clearing.confirm ? (
            <div className="clear-confirm">
              <span>Os bilhetes usados e anulados deixam de aparecer aqui. Limpar?</span>
              <button
                type="button"
                className="ghost-action"
                disabled={clearing.busy}
                onClick={() => setClearing({ confirm: false, busy: false, error: '' })}
              >
                Não
              </button>
              <button type="button" className="danger-action" disabled={clearing.busy} onClick={handleClearHistory}>
                {clearing.busy ? 'A limpar…' : 'Sim, limpar'}
              </button>
              {clearing.error && <p className="tk-error">{clearing.error}</p>}
            </div>
          ) : (
            <button
              type="button"
              className="ghost-action"
              disabled={state.offline}
              onClick={() => setClearing({ confirm: true, busy: false, error: '' })}
            >
              Limpar histórico
            </button>
          )}
        </div>
      )}

      {!state.loading && !state.error && trips.length > 0 && (
        <div className="trip-list">
          {trips.map((trip) => (
            <article key={trip.reservationId} className="tk-trip">
              <header className="trip-header">
                <div>
                  {tab === 'history' && tripLabel(trip, state.tickets) && (
                    <span className={`status-chip trip-chip ${tripLabel(trip, state.tickets).className}`}>{tripLabel(trip, state.tickets).text}</span>
                  )}
                  <h2>
                    {trip.origin} <span className="trip-arrow">→</span> {trip.destination}
                  </h2>
                  {trip.departureAt && <p className="trip-departure">Partida {formatDateTime(trip.departureAt)}</p>}
                  <p>
                    Reserva #{trip.reservationId} · comprada a {formatDate(trip.issuedAt)} ·{' '}
                    {trip.tickets.length} {trip.tickets.length === 1 ? 'bilhete' : 'bilhetes'}
                  </p>
                </div>
                <div className="tk-amount">
                  <strong className="tk-total">{formatPrice(trip.total)}</strong>
                  {trip.status === 'CANCELADA' && <span className="tk-refunded">devolvidos</span>}
                </div>
              </header>

              <ol className="ticket-list">
                {trip.tickets.map((ticket) => (
                  <li key={ticket.ticketId} className={`tk-ticket ${ticket.status.toLowerCase()}`}>
                    <div className="ticket-main">
                      <div className="ticket-top">
                        <TicketOperator ticket={ticket} />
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
                        {ticket.usedAt ? ` · validado a ${formatDateTime(ticket.usedAt)}` : ''}
                      </p>
                    </div>

                    <div className="ticket-divider" aria-hidden="true" />

                    <button
                      type="button"
                      className="ticket-qr"
                      onClick={() => openQr(ticket)}
                      aria-label={`Mostrar o QR code do bilhete ${ticket.operator}`}
                    >
                      <QRCodeSVG value={ticket.qrCode} size={76} />
                      <span>Mostrar QR</span>
                    </button>
                  </li>
                ))}
              </ol>

              {tab === 'valid' && canCancel(trip.reservationId) && (
                <footer className="trip-actions">
                  {cancelling.reservationId === trip.reservationId ? (
                    <div className="cancel-confirm">
                      <p>
                        Cancelar esta viagem? Os bilhetes vão ser anulados e recebes {formatPrice(trip.total)} de volta.
                      </p>
                      {cancelling.error && <p className="tk-error">{cancelling.error}</p>}
                      <div className="cancel-buttons">
                        <button
                          type="button"
                          className="ghost-action"
                          disabled={cancelling.busy}
                          onClick={() => setCancelling({ reservationId: null, busy: false, error: '' })}
                        >
                          Não
                        </button>
                        <button
                          type="button"
                          className="danger-action"
                          disabled={cancelling.busy}
                          onClick={() => handleCancel(trip.reservationId)}
                        >
                          {cancelling.busy ? 'A cancelar…' : 'Sim, cancelar viagem'}
                        </button>
                      </div>
                    </div>
                  ) : (
                    <button
                      type="button"
                      className="ghost-action"
                      disabled={state.offline}
                      onClick={() => setCancelling({ reservationId: trip.reservationId, busy: false, error: '' })}
                    >
                      Cancelar viagem
                    </button>
                  )}
                </footer>
              )}
            </article>
          ))}
        </div>
      )}

      {openTicket && (
        <div className="qr-overlay" onClick={closeQr}>
          <div
            className="qr-dialog"
            role="dialog"
            aria-modal="true"
            aria-label="QR code do bilhete"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="qr-dialog-top">
              <TicketOperator ticket={openTicket} />
              <button type="button" className="qr-close" onClick={closeQr} aria-label="Fechar">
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

            {validation.done ? (
              <p className="validation-ok" role="status">
                ✓ Entrada autorizada. O bilhete passou a "Utilizado".
              </p>
            ) : (
              openTicket.status === 'VALIDO' && (
                <button
                  type="button"
                  className="validate-action"
                  disabled={validation.busy || state.offline}
                  onClick={handleValidate}
                >
                  {validation.busy ? 'A validar…' : 'Simular validação no autocarro'}
                </button>
              )
            )}
            {validation.error && <p className="tk-error">{validation.error}</p>}
          </div>
        </div>
      )}
    </div>
  )
}

export default TicketsPage
