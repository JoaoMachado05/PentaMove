package pt.pentamove.backend.outbox;

/**
 * Tópicos Kafka do Cenário 1 (compra de uma viagem), entre os pacotes P2, P5 e P6 do 4SRS:
 *
 *   POST /confirm ─▶ pagamentos.confirmados ─▶ geração de títulos {0a.4.4.c}
 *                                                ├─ ok    ─▶ bilhetes.emitidos ─▶ email (Camel)
 *                                                └─ falha ─▶ emissao.falhada ─▶ compensação {0a.4.2.c}
 *                                                                                 └─▶ compras.anuladas ─▶ email (Camel)
 */
public final class EventTopics {

    /** {0a.4.2.c} → {0a.4.4.c}: o gateway confirmou o pagamento (mensagem pagamentoConfirmado, Figura 9). */
    public static final String PAGAMENTOS_CONFIRMADOS = "pentamove.pagamentos.confirmados";

    /** {0a.4.4.c} → {0a.4.8.c}: os títulos de todos os troços foram emitidos. */
    public static final String BILHETES_EMITIDOS = "pentamove.bilhetes.emitidos";

    /** {0a.4.4.c} → {0a.4.2.c}: um operador não respondeu (mensagem emissãoFalhada, Figura 9). */
    public static final String EMISSAO_FALHADA = "pentamove.emissao.falhada";

    /** {0a.4.2.c} → {0a.4.8.c}: a reserva foi anulada e o valor devolvido (UC 4.2 FA4). */
    public static final String COMPRAS_ANULADAS = "pentamove.compras.anuladas";

    private EventTopics() {
    }
}
