import { CURRENT_PASSENGER_ID, requestApi } from './api'

const CACHE_KEY = `pentamove.tickets.${CURRENT_PASSENGER_ID}`

/**
 * Bilhetes da passageira atual.
 * Cada vez que a API responde, a lista fica guardada no browser. Se depois não houver
 * ligação, devolve a última cópia guardada (UC 4.5 Visualizar Bilhete Offline).
 */
export async function getMyTickets() {
  try {
    const tickets = await requestApi(`/tickets?passengerId=${CURRENT_PASSENGER_ID}`)
    saveCache(tickets)
    return { tickets, offline: false, savedAt: null }
  } catch (error) {
    const cached = readCache()
    if (cached) {
      return { tickets: cached.tickets, offline: true, savedAt: cached.savedAt }
    }
    throw error
  }
}

function saveCache(tickets) {
  try {
    localStorage.setItem(CACHE_KEY, JSON.stringify({ savedAt: new Date().toISOString(), tickets }))
  } catch {
    // Sem acesso ao armazenamento do browser: a página funciona na mesma, só sem cópia offline.
  }
}

function readCache() {
  try {
    const raw = localStorage.getItem(CACHE_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

/** Simula o validador a bordo (Cenário 2): o bilhete passa a "Utilizado". */
export function validateTicket(ticketId) {
  return requestApi(`/tickets/${ticketId}/validate`, { method: 'POST' })
}

/** Cancela uma viagem paga: os bilhetes passam a "Anulado" e o valor é devolvido (simulado). */
export function cancelTrip(reservationId) {
  return requestApi(`/reservations/${reservationId}/cancel`, { method: 'POST' })
}

/** Limpa o histórico: os bilhetes usados e anulados deixam de aparecer (o registo fica no servidor). */
export function clearHistory() {
  return requestApi(`/tickets/history?passengerId=${CURRENT_PASSENGER_ID}`, { method: 'DELETE' })
}
