package pt.pentamove.backend.payment;

import pt.pentamove.backend.ticket.Ticket;

import java.math.BigDecimal;
import java.util.List;

/** Pedidos e respostas da API de pagamentos (mesmo formato que o frontend já usa). */
public final class PaymentDtos {

    private PaymentDtos() {
    }

    /**
     * Os troços vêm da reserva guardada na base de dados. O campo "segments" continua a ser
     * aceite para não partir o frontend atual, mas é ignorado.
     */
    public record PaymentRequest(
            Long reservationId,
            String method,
            String phoneNumber,
            List<Object> segments
    ) {}

    public record PaymentResponse(
            String paymentId,
            String status,
            Long reservationId,
            BigDecimal amount,
            String currency,
            String receivedAt,
            String confirmedAt
    ) {
        static PaymentResponse from(Payment payment) {
            return new PaymentResponse(
                    payment.getId(),
                    payment.getStatus().name(),
                    payment.getReservation().getId(),
                    payment.getAmount(),
                    payment.getCurrency(),
                    payment.getReceivedAt().toString(),
                    payment.getConfirmedAt() == null ? null : payment.getConfirmedAt().toString()
            );
        }
    }

    public record TicketResponse(
            String ticketId,
            String operator,
            String origin,
            String destination,
            BigDecimal amount,
            String currency,
            String qrCode,
            String status
    ) {
        static TicketResponse from(Ticket ticket) {
            return new TicketResponse(
                    ticket.getId(),
                    ticket.getOperator().getCode(),
                    ticket.getOrigin(),
                    ticket.getDestination(),
                    ticket.getAmount(),
                    ticket.getCurrency(),
                    ticket.getQrCode(),
                    ticket.getStatus().name()
            );
        }
    }
}
