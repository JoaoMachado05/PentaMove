import { CURRENT_PASSENGER_ID, requestApi } from './api'

/**
 * Cria uma reserva nova (por pagar) com o percurso escolhido na página inicial.
 * POST /api/reservations -> devolve a reserva com o id, o total e os troços.
 */
export function createReservation({ origin, destination, departureAt, legs }) {
  return requestApi('/reservations', {
    method: 'POST',
    body: JSON.stringify({ passengerId: CURRENT_PASSENGER_ID, origin, destination, departureAt, legs }),
  })
}
