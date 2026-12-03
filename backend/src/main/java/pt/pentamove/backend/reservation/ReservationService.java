package pt.pentamove.backend.reservation;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.pentamove.backend.common.NotFoundException;
import pt.pentamove.backend.reservation.ReservationDtos.ReservationResponse;

import java.util.List;

@Service
public class ReservationService {

    private final ReservationRepository reservations;

    public ReservationService(ReservationRepository reservations) {
        this.reservations = reservations;
    }

    @Transactional(readOnly = true)
    public ReservationResponse getReservation(Long id) {
        return ReservationResponse.from(findReservation(id));
    }

    @Transactional(readOnly = true)
    public List<ReservationResponse> getPassengerReservations(Long passengerId) {
        return reservations.findByPassengerIdOrderByCreatedAtDesc(passengerId).stream()
                .map(ReservationResponse::from)
                .toList();
    }

    /** Usado por outros serviços (ex.: pagamentos) dentro da mesma transação. */
    public Reservation findReservation(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("A reserva é obrigatória.");
        }
        return reservations.findById(id)
                .orElseThrow(() -> new NotFoundException("Reserva não encontrada."));
    }
}
