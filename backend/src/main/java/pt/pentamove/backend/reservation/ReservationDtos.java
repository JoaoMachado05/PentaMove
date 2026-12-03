package pt.pentamove.backend.reservation;

import java.math.BigDecimal;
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
                    reservation.getSegments().stream().map(TravelLeg::from).toList()
            );
        }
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
