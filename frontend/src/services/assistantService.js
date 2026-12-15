import { requestApi } from './api'

/**
 * Assistente de viagem: pede sugestões para o destino (POST /api/assistant/trip-plan).
 * purpose: 'LAZER' ou 'TRABALHO'; language: 'pt' | 'en' | 'es' | 'fr'.
 */
export function planTrip({ city, purpose, language, arrival, date }) {
  return requestApi('/assistant/trip-plan', {
    method: 'POST',
    body: JSON.stringify({ city, purpose, language, arrival, date }),
  })
}
