package pt.pentamove.backend.outbox;

import java.math.BigDecimal;

/** Mensagem pagamentoConfirmado (Figura 9 do M2): o gateway confirmou o pagamento de uma reserva. */
public record PaymentConfirmedEvent(
        String eventType,
        String paymentId,
        Long reservationId,
        BigDecimal amount,
        String currency,
        String confirmedAt
) {
    public static PaymentConfirmedEvent of(String paymentId, Long reservationId, BigDecimal amount,
                                           String currency, String confirmedAt) {
        return new PaymentConfirmedEvent("PAGAMENTO_CONFIRMADO", paymentId, reservationId, amount, currency, confirmedAt);
    }
}
