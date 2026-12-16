package pt.pentamove.backend.outbox;

import java.time.Instant;

/** Mensagem emissãoFalhada (Figura 9 do M2): um operador não respondeu depois das tentativas (UC 4.4 FA1). */
public record TicketIssuanceFailedEvent(
        String eventType,
        String paymentId,
        Long reservationId,
        String operator,
        String reason,
        String failedAt
) {
    public static TicketIssuanceFailedEvent of(String paymentId, Long reservationId, String operator, String reason) {
        return new TicketIssuanceFailedEvent("EMISSAO_FALHADA", paymentId, reservationId, operator, reason,
                Instant.now().toString());
    }
}
