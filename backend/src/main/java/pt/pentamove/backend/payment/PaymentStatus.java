package pt.pentamove.backend.payment;

public enum PaymentStatus {
    PEDIDO_RECEBIDO,
    PAGAMENTO_CONFIRMADO,
    PAGAMENTO_RECUSADO,
    /** A emissão dos títulos falhou: a reserva foi anulada e o valor devolvido (UC 4.2 FA4). */
    PAGAMENTO_REEMBOLSADO
}
