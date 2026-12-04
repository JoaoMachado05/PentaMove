package pt.pentamove.backend.reservation;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.pentamove.backend.reservation.ReservationDtos.CreateReservationRequest;
import pt.pentamove.backend.reservation.ReservationDtos.ReservationResponse;
import pt.pentamove.backend.ticket.TicketDtos.CancellationResponse;
import pt.pentamove.backend.ticket.TicketService;

import java.util.List;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservationService;
    private final TicketService ticketService;

    public ReservationController(ReservationService reservationService, TicketService ticketService) {
        this.reservationService = reservationService;
        this.ticketService = ticketService;
    }

    /** Cria uma reserva com o percurso escolhido na página inicial (fica por pagar). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse createReservation(@RequestBody CreateReservationRequest request) {
        return reservationService.createReservation(request);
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

    /** Cancela uma viagem paga: anula os bilhetes e devolve o valor (simulado). */
    @PostMapping("/{id}/cancel")
    public CancellationResponse cancelReservation(@PathVariable Long id) {
        return ticketService.cancelReservation(id);
    }
}
