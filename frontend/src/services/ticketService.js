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
