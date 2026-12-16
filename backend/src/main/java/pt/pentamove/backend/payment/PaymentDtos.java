package pt.pentamove.backend.payment;

import pt.pentamove.backend.reservation.ReservationSegment;
import pt.pentamove.backend.ticket.Ticket;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /** Parte do pagamento que cabe a cada operador (Cenário 1, passo 5: TUB 1,75 €; CP 3,10 €). */
    public record OperatorShare(String operator, String operatorName, BigDecimal amount) {}

    public record PaymentResponse(
            String paymentId,
            String status,
            Long reservationId,
            BigDecimal amount,
            String currency,
            String receivedAt,
            String confirmedAt,
            List<OperatorShare> operatorShares,
            String refundedAt,
            String failureReason
    ) {
        static PaymentResponse from(Payment payment) {
            return new PaymentResponse(
                    payment.getId(),
                    payment.getStatus().name(),
                    payment.getReservation().getId(),
                    payment.getAmount(),
                    payment.getCurrency(),
                    payment.getReceivedAt().toString(),
                    payment.getConfirmedAt() == null ? null : payment.getConfirmedAt().toString(),
                    sharesByOperator(payment.getReservation().getSegments()),
                    payment.getRefundedAt() == null ? null : payment.getRefundedAt().toString(),
                    payment.getFailureReason()
            );
        }

        private static List<OperatorShare> sharesByOperator(List<ReservationSegment> segments) {
            Map<String, OperatorShare> shares = new LinkedHashMap<>();
            for (ReservationSegment segment : segments) {
                String code = segment.getOperator().getCode();
                OperatorShare current = shares.get(code);
                BigDecimal amount = current == null ? segment.getPrice() : current.amount().add(segment.getPrice());
                shares.put(code, new OperatorShare(code, segment.getOperator().getName(), amount));
            }
            return List.copyOf(shares.values());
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

    /** Um troço que ainda precisa de título (usado pela geração de títulos, fora de uma transação). */
    public record SegmentToIssue(Long segmentId, int seq, String operatorCode, String origin, String destination) {}
}
