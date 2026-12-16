import { useEffect, useState } from 'react'
import { QRCodeSVG } from 'qrcode.react'
import {
  createPayment,
  confirmPayment,
  getPayment,
  getPaymentTickets,
} from '../services/paymentService'
import StatusMessage from './StatusMessage'
import { useI18n } from '../i18n/I18nProvider'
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

function PaymentForm({ trip }) {
  const { t, money: formatPrice } = useI18n()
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
            message: t('pay.msg.issued', { n: issued.length }),
          })
          return
        }

        if (payment?.status === 'PAGAMENTO_REEMBOLSADO') {
          setFailed(true)
          setStatus({
            type: 'error',
            message: t('pay.msg.refunded', {
              reason: payment.failureReason || '—',
              amount: formatPrice(payment.amount),
            }),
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
          message: t('pay.msg.slow'),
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
  }, [paymentId, confirmed, tickets, failed, t, formatPrice])

  async function handlePayment(event) {
    event.preventDefault()

    const phoneNumber = phone.replace(/\D/g, '')

    if (!/^[0-9]{9}$/.test(phoneNumber)) {
      setStatus({
        type: 'error',
        message: t('pay.err.phone'),
      })
      return
    }

    if (paidSegments.length === 0) {
      setStatus({
        type: 'error',
        message: t('pay.err.noLegs'),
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
        message: t('pay.err.badLegs'),
      })
      return
    }

    setLoading(true)
    setStatus({
      type: 'info',
      message: t('pay.msg.sending'),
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
        throw new Error(t('pay.err.notReceived'))
      }

      setPaymentId(data.paymentId)
      setPaymentAmount(Number(data.amount ?? totalPrice))
      setConfirmed(false)
      setTickets(null)

      setStatus({
        type: 'success',
        message: t('pay.msg.received'),
      })
    } catch (error) {
      setStatus({
        type: 'error',
        message: error.message || t('pay.err.send'),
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
        throw new Error(t('pay.err.notConfirmed'))
      }

      setConfirmed(true)
      setOperatorShares(Array.isArray(data.operatorShares) ? data.operatorShares : [])

      setStatus({
        type: 'info',
        message: t('pay.msg.confirmed'),
      })
    } catch (error) {
      setStatus({
        type: 'error',
        message: error.message || t('pay.err.confirm'),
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
              <p className="eyebrow">{t('pay.kicker')}</p>
              <h2>{t('pay.title')}</h2>
              <span className="payment-caption">{t('pay.totalToPay')}</span>
            </div>

            <strong className="payment-total">
              {formatPrice(paymentAmount)}
            </strong>
          </div>

          <div className="payment-notice">
            <span aria-hidden="true">ⓘ</span>
            <span>{t('pay.notice')}</span>
          </div>

          <h3 className="payment-section-title">{t('pay.method')}</h3>

          <div className="payment-option selected">
            <img className="mbway-logo" src="/logos/mbway.webp" alt="" width="58" height="33" />

            <div className="payment-option-text">
              <strong>MB WAY</strong>
              <span>{t('pay.mbwayText')}</span>
            </div>

            <span className="selected-radio" aria-label={t('pay.selected')} />
          </div>

          <form onSubmit={handlePayment}>
            <label htmlFor="phone">{t('pay.phone')}</label>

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
                  ? t('pay.sending')
                  : t('pay.payButton', { total: formatPrice(totalPrice) })}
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
                ? t('pay.confirming')
                : t('pay.simulate')}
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
              <strong>{failed ? t('pay.cancelled') : t('pay.confirmed')}</strong>
              <span>{t('pay.reference', { ref: paymentId })}</span>
              {operatorShares.map((share) => (
                <span key={share.operator}>
                  {share.operatorName || share.operator}: {formatPrice(share.amount)}
                </span>
              ))}
            </div>
          )}

          <p className="payment-terms">{t('pay.terms')}</p>

          <div className="secure-note">
            <span aria-hidden="true">✓</span>
            <span>{t('pay.simulatedTx')}</span>
          </div>
        </>
      ) : (
        <section className="tickets-result">
          <p className="eyebrow">{t('pay.done.kicker')}</p>
          <h2>{t('pay.done.title')}</h2>
          <p>{t('pay.done.total', { total: formatPrice(paymentAmount) })}</p>

          {tickets.map((ticket) => (
            <article className="issued-ticket" key={ticket.ticketId}>
              <div>
                <span className="ticket-operator">
                  {ticket.operator}
                </span>

                <h3>
                  {ticket.origin} → {ticket.destination}
                </h3>

                <p>{t('pay.reference', { ref: ticket.ticketId })}</p>

                <strong>
                  {formatPrice(ticket.amount)}
                </strong>
              </div>

              <div className="issued-ticket-qr">
                <QRCodeSVG
                  value={ticket.qrCode}
                  size={150}
                  level="M"
                  includeMargin
                  title={t('pay.done.qrTitle', { operator: ticket.operator })}
                />

                <span>{t('pay.done.qrDemo')}</span>
              </div>
            </article>
          ))}

          <p className="simulation-note">{t('pay.done.note')}</p>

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
