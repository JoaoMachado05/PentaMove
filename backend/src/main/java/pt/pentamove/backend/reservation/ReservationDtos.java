package pt.pentamove.backend.reservation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Objetos que a API devolve ao frontend (nunca se devolvem as entidades JPA diretamente). */
public final class ReservationDtos {

    private ReservationDtos() {
    }

    public record ReservationResponse(
            Long id,
            String origin,
            String destination,
            String currency,
            BigDecimal total,
            String status,
            Instant departureAt,
            List<TravelLeg> legs
    ) {
        static ReservationResponse from(Reservation reservation) {
            return new ReservationResponse(
                    reservation.getId(),
                    reservation.getOrigin(),
                    reservation.getDestination(),
                    reservation.getCurrency(),
                    reservation.getTotal(),
                    reservation.getStatus().name(),
                    reservation.getDepartureAt(),
                    reservation.getSegments().stream().map(TravelLeg::from).toList()
            );
        }
    }

    /**
     * Pedido para criar uma reserva a partir do percurso escolhido na pesquisa (UC 4.1).
     * Cada troço indica o operador, a origem, o destino e o preço.
     */
    public record CreateReservationRequest(
            Long passengerId,
            String origin,
            String destination,
            Instant departureAt,
            List<NewLeg> legs,
            Boolean allowDuplicate
    ) {
    }

    public record NewLeg(
            String operator,
            String origin,
            String destination,
            BigDecimal price,
            String name,
            String description
    ) {
    }

    public record TravelLeg(
            String operator,
            String origin,
            String destination,
            BigDecimal price,
            String name,
            String description
    ) {
        static TravelLeg from(ReservationSegment segment) {
            return new TravelLeg(
                    segment.getOperator().getCode(),
                    segment.getOrigin(),
                    segment.getDestination(),
                    segment.getPrice(),
                    segment.getName(),
                    segment.getDescription()
            );
        }
    }
}
