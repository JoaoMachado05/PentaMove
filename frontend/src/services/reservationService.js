import { CURRENT_PASSENGER_ID, requestApi } from './api'

/**
 * Cria uma reserva nova (por pagar) com o percurso escolhido na página inicial.
 * POST /api/reservations -> devolve a reserva com o id, o total e os troços.
 * Se já houver uma viagem paga igual, o backend responde 409 com o código VIAGEM_DUPLICADA;
 * para comprar na mesma, repete-se o pedido com allowDuplicate = true.
 */
export function createReservation({ origin, destination, departureAt, legs, allowDuplicate = false }) {
  return requestApi('/reservations', {
    method: 'POST',
    body: JSON.stringify({ passengerId: CURRENT_PASSENGER_ID, origin, destination, departureAt, legs, allowDuplicate }),
  })
}
