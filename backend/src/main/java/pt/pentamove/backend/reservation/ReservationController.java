
package pt.pentamove.backend.reservation;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    @GetMapping("/1")
    public ReservationResponse getReservation() {
        return new ReservationResponse(
                1L,
                "Braga",
                "Viana do Castelo",
                "EUR",
                new BigDecimal("4.85"),
                List.of(
                        new TravelLeg("TUB", new BigDecimal("1.75")),
                        new TravelLeg("CP", new BigDecimal("3.10"))
                )
        );
    }

    public record ReservationResponse(
            Long id,
            String origin,
            String destination,
            String currency,
            BigDecimal total,
            List<TravelLeg> legs
    ) {}

    public record TravelLeg(
            String operator,
            BigDecimal price
    ) {}
}
