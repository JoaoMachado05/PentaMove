package pt.pentamove.backend.ticket;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.pentamove.backend.ticket.TicketDtos.PassengerTicket;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    /** Bilhetes de um passageiro, os mais recentes primeiro. */
    @GetMapping
    public List<PassengerTicket> getPassengerTickets(@RequestParam Long passengerId) {
        return ticketService.getPassengerTickets(passengerId);
    }

    @GetMapping("/{ticketId}")
    public PassengerTicket getTicket(@PathVariable String ticketId) {
        return ticketService.getTicket(ticketId);
    }

    /** Limpa o histórico do passageiro (os registos ficam guardados, só deixam de aparecer). */
    @DeleteMapping("/history")
    public Map<String, Integer> clearHistory(@RequestParam Long passengerId) {
        return Map.of("removed", ticketService.clearHistory(passengerId));
    }

    /** Simula o validador a bordo (Cenário 2): marca o bilhete como utilizado. */
    @PostMapping("/{ticketId}/validate")
    public PassengerTicket validateTicket(@PathVariable String ticketId) {
        return ticketService.validateTicket(ticketId);
    }
}
