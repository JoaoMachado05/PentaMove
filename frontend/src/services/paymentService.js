
// Pode ser alterado com VITE_API_URL (ficheiro frontend/.env), por exemplo em Docker.
const API_URL = import.meta.env.VITE_API_URL ?? 'http://localhost:8080/api'

async function requestApi(url, options = {}) {
  const response = await fetch(url, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...options.headers,
    },
  })

  const data = await response.json().catch(() => null)

  if (!response.ok) {
    throw new Error(
      data?.message || 'Ocorreu um erro ao comunicar com o servidor.',
    )
  }

  return data
}

export function createPayment({
  reservationId,
  method,
  phoneNumber,
  segments,
}) {
  return requestApi(`${API_URL}/payments`, {
    method: 'POST',
    body: JSON.stringify({
      reservationId,
      method,
      phoneNumber,
      segments,
    }),
  })
}

export function confirmPayment(paymentId) {
  return requestApi(
    `${API_URL}/payments/${encodeURIComponent(paymentId)}/confirm`,
    { method: 'POST' },
  )
}

export function getPayment(paymentId) {
  return requestApi(
    `${API_URL}/payments/${encodeURIComponent(paymentId)}`,
  )
}

// Os bilhetes são emitidos pelo backend depois da confirmação (por Kafka).
// Enquanto a emissão não terminar, a lista vem vazia.
export function getPaymentTickets(paymentId) {
  return requestApi(
    `${API_URL}/payments/${encodeURIComponent(paymentId)}/tickets`,
  )
}
