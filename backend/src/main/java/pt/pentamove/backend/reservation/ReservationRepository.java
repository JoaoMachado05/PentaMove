package pt.pentamove.backend.reservation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {
    List<Reservation> findByPassengerIdOrderByCreatedAtDesc(Long passengerId);

    /** Viagem com o mesmo percurso, neste estado, a partir entre [from, to[ (para evitar compras duplicadas no mesmo dia). */
    Optional<Reservation> findFirstByPassengerIdAndOriginIgnoreCaseAndDestinationIgnoreCaseAndStatusAndDepartureAtGreaterThanEqualAndDepartureAtLessThanOrderByDepartureAtAsc(
            Long passengerId, String origin, String destination, ReservationStatus status, Instant from, Instant to);
}
