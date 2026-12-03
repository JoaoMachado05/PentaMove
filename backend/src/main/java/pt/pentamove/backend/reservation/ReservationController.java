package pt.pentamove.backend.reservation;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.pentamove.backend.reservation.ReservationDtos.ReservationResponse;

import java.util.List;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @GetMapping("/{id}")
    public ReservationResponse getReservation(@PathVariable Long id) {
        return reservationService.getReservation(id);
    }

    /** Reservas de um passageiro (para a página "Bilhetes e viagens"). */
    @GetMapping
    public List<ReservationResponse> getPassengerReservations(@RequestParam Long passengerId) {
        return reservationService.getPassengerReservations(passengerId);
    }
}
