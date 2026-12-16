
package pt.pentamove.backend.outbox;

import pt.pentamove.backend.payment.PaymentDtos.TicketResponse;

import java.time.Instant;
import java.util.List;

public record TicketIssuedEvent(
        String eventType,
        String paymentId,
        Long reservationId,
        String issuedAt,
        List<TicketResponse> tickets
) {
    public static final String TOPIC = EventTopics.BILHETES_EMITIDOS;

    public TicketIssuedEvent(
            String paymentId,
            Long reservationId,
            List<TicketResponse> tickets
    ) {
        this(
                "BILHETES_EMITIDOS",
                paymentId,
                reservationId,
                Instant.now().toString(),
                List.copyOf(tickets)
        );
    }
}
