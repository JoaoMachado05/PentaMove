package pt.pentamove.backend.ticket;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.pentamove.backend.common.NotFoundException;
import pt.pentamove.backend.ticket.TicketDtos.PassengerTicket;

import java.util.List;

/** {0a.4.4.d} títulos e validações: consulta dos bilhetes de um passageiro (UC 4.5 e UC 4.7). */
@Service
public class TicketService {

    private final TicketRepository tickets;

    public TicketService(TicketRepository tickets) {
        this.tickets = tickets;
    }

    @Transactional(readOnly = true)
    public List<PassengerTicket> getPassengerTickets(Long passengerId) {
        if (passengerId == null) {
            throw new IllegalArgumentException("O passageiro é obrigatório.");
        }
        return tickets.findByPaymentReservationPassengerIdOrderByIssuedAtDescSegmentSeqAsc(passengerId).stream()
                .map(PassengerTicket::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PassengerTicket getTicket(String ticketId) {
        return tickets.findById(ticketId)
                .map(PassengerTicket::from)
                .orElseThrow(() -> new NotFoundException("Bilhete não encontrado."));
    }
}
