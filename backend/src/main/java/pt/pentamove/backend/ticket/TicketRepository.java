package pt.pentamove.backend.ticket;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TicketRepository extends JpaRepository<Ticket, String> {
    List<Ticket> findByPaymentIdOrderBySegmentSeqAsc(String paymentId);

    /** Todos os bilhetes de um passageiro, os mais recentes primeiro. */
    List<Ticket> findByPaymentReservationPassengerIdAndHiddenFalseOrderByIssuedAtDescSegmentSeqAsc(Long passengerId);

    /** Bilhetes do histórico (utilizados ou anulados) que o passageiro ainda vê. */
    List<Ticket> findByPaymentReservationPassengerIdAndHiddenFalseAndStatusIn(Long passengerId, List<TicketStatus> statuses);

    /** Bilhetes de uma reserva (de todos os pagamentos dessa reserva). */
    List<Ticket> findByPaymentReservationIdOrderBySegmentSeqAsc(Long reservationId);
}
