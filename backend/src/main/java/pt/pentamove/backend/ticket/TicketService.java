package pt.pentamove.backend.ticket;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.pentamove.backend.common.NotFoundException;
import pt.pentamove.backend.reservation.Reservation;
import pt.pentamove.backend.reservation.ReservationService;
import pt.pentamove.backend.ticket.TicketDtos.CancellationResponse;
import pt.pentamove.backend.ticket.TicketDtos.PassengerTicket;

import java.util.List;

/**
 * {0a.4.4.d} títulos e validações:
 *  - consulta dos bilhetes de um passageiro (UC 4.5 e UC 4.7);
 *  - validação de um bilhete a bordo (Cenário 2, UC 4.6);
 *  - cancelamento de uma viagem, que anula os bilhetes e devolve o valor (simulado).
 */
@Service
public class TicketService {

    private final TicketRepository tickets;
    private final ReservationService reservationService;

    public TicketService(TicketRepository tickets, ReservationService reservationService) {
        this.tickets = tickets;
        this.reservationService = reservationService;
    }

    @Transactional(readOnly = true)
    public List<PassengerTicket> getPassengerTickets(Long passengerId) {
        if (passengerId == null) {
            throw new IllegalArgumentException("O passageiro é obrigatório.");
        }
        return tickets.findByPaymentReservationPassengerIdAndHiddenFalseOrderByIssuedAtDescSegmentSeqAsc(passengerId).stream()
                .map(PassengerTicket::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PassengerTicket getTicket(String ticketId) {
        return PassengerTicket.from(findTicket(ticketId));
    }

    /** O validador leu o QR code: o bilhete passa a UTILIZADO (ou é recusado se já não for válido). */
    @Transactional
    public PassengerTicket validateTicket(String ticketId) {
        Ticket ticket = findTicket(ticketId);
        ticket.markAsUsed();
        return PassengerTicket.from(ticket);
    }

    /**
     * O passageiro cancela a viagem antes de a fazer: a reserva passa a CANCELADA,
     * todos os bilhetes passam a ANULADO e o total é devolvido (devolução simulada).
     * Não é possível cancelar se algum bilhete já tiver sido utilizado.
     */
    @Transactional
    public CancellationResponse cancelReservation(Long reservationId) {
        Reservation reservation = reservationService.findReservation(reservationId);
        List<Ticket> reservationTickets = tickets.findByPaymentReservationIdOrderBySegmentSeqAsc(reservationId);

        boolean anyUsed = reservationTickets.stream().anyMatch(t -> t.getStatus() == TicketStatus.UTILIZADO);
        if (anyUsed) {
            throw new IllegalStateException("Esta viagem já começou: há bilhetes utilizados, por isso não pode ser cancelada.");
        }

        reservation.cancel();
        reservationTickets.forEach(Ticket::annul);

        return new CancellationResponse(
                reservation.getId(),
                reservation.getStatus().name(),
                reservation.getTotal(),
                reservation.getCurrency(),
                reservationTickets.stream().map(PassengerTicket::from).toList()
        );
    }

    /**
     * Limpar o histórico: os bilhetes utilizados e anulados deixam de aparecer na app.
     * Não se apagam da base de dados (receitas dos operadores e auditoria). Devolve quantos foram escondidos.
     */
    @Transactional
    public int clearHistory(Long passengerId) {
        if (passengerId == null) {
            throw new IllegalArgumentException("O passageiro é obrigatório.");
        }
        List<Ticket> history = tickets.findByPaymentReservationPassengerIdAndHiddenFalseAndStatusIn(
                passengerId, List.of(TicketStatus.UTILIZADO, TicketStatus.ANULADO));
        history.forEach(Ticket::hideFromHistory);
        return history.size();
    }

    private Ticket findTicket(String ticketId) {
        return tickets.findById(ticketId)
                .orElseThrow(() -> new NotFoundException("Bilhete não encontrado."));
    }
}
