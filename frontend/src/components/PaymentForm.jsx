import { useEffect, useState } from 'react'
import { QRCodeSVG } from 'qrcode.react'
import {
  createPayment,
  confirmPayment,
  getPayment,
  getPaymentTickets,
} from '../services/paymentService'
import StatusMessage from './StatusMessage'
import '../styles/PaymentForm.css'

const DEFAULT_TRIP = {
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

// Depois da confirmação, a emissão é assíncrona: pergunta-se ao backend de segundo a segundo.
const POLL_INTERVAL_MS = 1000
const POLL_TIMEOUT_MS = 60000

const formatPrice = (value) =>
  Number(value).toLocaleString('pt-PT', {
    style: 'currency',
    currency: 'EUR',
  })

function PaymentForm({ trip }) {
  const selectedTrip = trip ?? DEFAULT_TRIP
  const segments = selectedTrip.segments ?? []
  // Os troços a pé aparecem no resumo, mas não se pagam nem têm bilhete.
  const paidSegments = segments.filter((segment) => segment.mode !== 'A pé')

  const total = segments.reduce(
    (sum, segment) => sum + Number(segment.price || 0),
    0,
  )

  const totalPrice =
    selectedTrip.totalPrice != null
      ? Number(selectedTrip.totalPrice)
      : total

  const [phone, setPhone] = useState('')
  const [status, setStatus] = useState(null)
  const [loading, setLoading] = useState(false)
  const [paymentId, setPaymentId] = useState(null)
  const [paymentAmount, setPaymentAmount] = useState(totalPrice)
  const [confirmed, setConfirmed] = useState(false)
  const [tickets, setTickets] = useState(null)
  const [operatorShares, setOperatorShares] = useState([])
  const [failed, setFailed] = useState(false)

  // Espera pelos bilhetes emitidos pelo backend (pagamentoConfirmado -> geração de títulos, por Kafka).
  // Se a emissão falhar, o backend anula a compra e o pagamento passa a PAGAMENTO_REEMBOLSADO.
  useEffect(() => {
    if (!paymentId || !confirmed || tickets || failed) return undefined

    let active = true
    let timer = null
    const startedAt = Date.now()

    async function poll() {
      try {
        const [issued, payment] = await Promise.all([
          getPaymentTickets(paymentId),
          getPayment(paymentId),
        ])
        if (!active) return

        if (Array.isArray(issued) && issued.length > 0) {
          setTickets(issued)
          setStatus({
            type: 'success',
            message: `${issued.length} bilhete(s) emitido(s) pelos operadores.`,
          })
          return
        }

        if (payment?.status === 'PAGAMENTO_REEMBOLSADO') {
          setFailed(true)
          setStatus({
            type: 'error',
            message: `Não foi possível emitir os bilhetes${payment.failureReason ? ` (${payment.failureReason})` : ''}. A compra foi anulada e ${formatPrice(payment.amount)} foram devolvidos (simulação).`,
          })
          return
        }
      } catch {
        // Erro de rede: tenta de novo na próxima volta.
      }

      if (!active) return
      if (Date.now() - startedAt > POLL_TIMEOUT_MS) {
        setStatus({
          type: 'info',
          message: 'A emissão está a demorar. Os bilhetes vão aparecer em "Os meus bilhetes" assim que forem emitidos.',
        })
        return
      }
      timer = setTimeout(poll, POLL_INTERVAL_MS)
    }

    timer = setTimeout(poll, POLL_INTERVAL_MS)
    return () => {
      active = false
      clearTimeout(timer)
    }
  }, [paymentId, confirmed, tickets, failed])

  async function handlePayment(event) {
    event.preventDefault()

    const phoneNumber = phone.replace(/\D/g, '')

    if (!/^[0-9]{9}$/.test(phoneNumber)) {
      setStatus({
        type: 'error',
        message: 'Introduz um número de telemóvel com 9 dígitos.',
      })
      return
    }

    if (paidSegments.length === 0) {
      setStatus({
        type: 'error',
        message: 'O percurso não contém etapas para pagar.',
      })
      return
    }

    if (
      paidSegments.some(
        (segment) =>
          !segment.operator ||
          !segment.origin ||
          !segment.destination ||
          !Number.isFinite(Number(segment.price)) ||
          Number(segment.price) <= 0,
      )
    ) {
      setStatus({
        type: 'error',
        message: 'O percurso contém etapas com dados ou preços inválidos.',
      })
      return
    }

    setLoading(true)
    setStatus({
      type: 'info',
      message: 'A enviar o pedido de pagamento...',
    })

    try {
      const data = await createPayment({
        reservationId: trip?.reservationId ?? 1,
        method: 'MB_WAY',
        phoneNumber,
        segments: paidSegments.map((segment) => ({
          operator: segment.operator,
          origin: segment.origin,
          destination: segment.destination,
          price: Number(segment.price),
          name: segment.name ?? '',
          description: segment.description ?? '',
        })),
      })

      if (data?.status !== 'PEDIDO_RECEBIDO' || !data?.paymentId) {
        throw new Error('O servidor não confirmou a receção do pedido.')
      }

      setPaymentId(data.paymentId)
      setPaymentAmount(Number(data.amount ?? totalPrice))
      setConfirmed(false)
      setTickets(null)

      setStatus({
        type: 'success',
        message: 'Pedido recebido. O pagamento aguarda confirmação.',
      })
    } catch (error) {
      setStatus({
        type: 'error',
        message: error.message || 'Não foi possível enviar o pedido.',
      })
    } finally {
      setLoading(false)
    }
  }

  async function handleConfirmPayment() {
    if (!paymentId || loading || confirmed) return

    setLoading(true)

    try {
      const data = await confirmPayment(paymentId)

      if (data?.status !== 'PAGAMENTO_CONFIRMADO') {
        throw new Error('O pagamento ainda não está confirmado.')
      }

      setConfirmed(true)
      setOperatorShares(Array.isArray(data.operatorShares) ? data.operatorShares : [])

      setStatus({
        type: 'info',
        message: 'Pagamento confirmado. A pedir os bilhetes aos operadores...',
      })
    } catch (error) {
      setStatus({
        type: 'error',
        message: error.message || 'Não foi possível confirmar o pagamento.',
      })
    } finally {
      setLoading(false)
    }
  }

  return (
    <aside className="payment-card">
      {!tickets ? (
        <>
          <div className="payment-heading">
            <div>
              <p className="eyebrow">FINALIZAR COMPRA</p>
              <h2>Pagamento</h2>
              <span className="payment-caption">Total a pagar</span>
            </div>

            <strong className="payment-total">
              {formatPrice(paymentAmount)}
            </strong>
          </div>

          <div className="payment-notice">
            <span aria-hidden="true">ⓘ</span>
            <span>Confirma os dados antes de prosseguir.</span>
          </div>

          <h3 className="payment-section-title">
            Método de pagamento
          </h3>

          <div className="payment-option selected">
            <img className="mbway-logo" src="/logos/mbway.webp" alt="" width="58" height="33" />

            <div className="payment-option-text">
              <strong>MB WAY</strong>
              <span>Autorização através da aplicação</span>
            </div>

            <span className="selected-radio" aria-label="Selecionado" />
          </div>

          <form onSubmit={handlePayment}>
            <label htmlFor="phone">Número de telemóvel</label>

            <div className="phone-input">
              <span className="phone-prefix">🇵🇹 +351</span>

              <input
                id="phone"
                name="phone"
                type="tel"
                inputMode="numeric"
                autoComplete="tel-national"
                placeholder="912 345 678"
                value={phone}
                onChange={(event) => {
                  setPhone(event.target.value)
                  setStatus(null)
                  setPaymentId(null)
                  setPaymentAmount(totalPrice)
                  setConfirmed(false)
                  setTickets(null)
                  setOperatorShares([])
                  setFailed(false)
                }}
                maxLength={11}
                disabled={loading || Boolean(paymentId)}
              />
            </div>

            {!paymentId && (
              <button
                className="pay-button"
                type="submit"
                disabled={loading}
              >
                {loading
                  ? 'A enviar pedido...'
                  : `Confirmar e pagar · ${formatPrice(totalPrice)}`}
              </button>
            )}
          </form>

          {paymentId && !confirmed && (
            <button
              className="confirm-simulation-button"
              type="button"
              onClick={handleConfirmPayment}
              disabled={loading}
            >
              {loading
                ? 'A confirmar...'
                : 'Simular confirmação do pagamento'}
            </button>
          )}

          <div id="payment-status" aria-live="polite">
            <StatusMessage
              message={status?.message}
              type={status?.type}
            />
          </div>

          {confirmed && (
            <div className="payment-confirmed">
              <strong>{failed ? 'Compra anulada · valor devolvido' : 'Pagamento confirmado'}</strong>
              <span>Referência: {paymentId}</span>
              {operatorShares.map((share) => (
                <span key={share.operator}>
                  {share.operatorName || share.operator}: {formatPrice(share.amount)}
                </span>
              ))}
            </div>
          )}

          <p className="payment-terms">
            Ao continuar, aceitas as condições de compra e transporte.
          </p>

          <div className="secure-note">
            <span aria-hidden="true">✓</span>
            <span>Transação simulada · PentaMove</span>
          </div>
        </>
      ) : (
        <section className="tickets-result">
          <p className="eyebrow">COMPRA CONCLUÍDA</p>
          <h2>Os teus bilhetes</h2>
          <p>
            Pagamento confirmado · Total: {formatPrice(paymentAmount)}
          </p>

          {tickets.map((ticket) => (
            <article className="issued-ticket" key={ticket.ticketId}>
              <div>
                <span className="ticket-operator">
                  {ticket.operator}
                </span>

                <h3>
                  {ticket.origin} → {ticket.destination}
                </h3>

                <p>Referência: {ticket.ticketId}</p>

                <strong>
                  {formatPrice(ticket.amount)}
                </strong>
              </div>

              <div className="ticket-qr">
                <QRCodeSVG
                  value={ticket.qrCode}
                  size={150}
                  level="M"
                  includeMargin
                  title={`QR code do bilhete ${ticket.operator}`}
                />

                <span>QR code de demonstração</span>
              </div>
            </article>
          ))}

          <p className="simulation-note">
            Bilhetes e códigos QR de demonstração.
            Não são válidos para viajar.
          </p>

          <div aria-live="polite">
            <StatusMessage
              message={status?.message}
              type={status?.type}
            />
          </div>
        </section>
      )}
    </aside>
  )
}

export default PaymentForm
