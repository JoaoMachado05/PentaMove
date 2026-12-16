package pt.pentamove.backend.ticket;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import pt.pentamove.backend.operator.OperatorTicketingGateway;
import pt.pentamove.backend.operator.OperatorUnavailableException;
import pt.pentamove.backend.outbox.EventTopics;
import pt.pentamove.backend.payment.PaymentDtos.SegmentToIssue;
import pt.pentamove.backend.payment.PaymentService;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {0a.4.4.c} geração de títulos (UC 4.4, Figura 9 do M2).
 *
 * Consome pagamentoConfirmado do Kafka e pede a cada operador o título do seu troço. Se um operador
 * não responder, repete o pedido até max-attempts vezes; se a falha persistir, anula nos operadores os
 * títulos já emitidos e publica emissãoFalhada para a compensação (UC 4.2 FA4). Corre fora de qualquer
 * transação, para não prender a base de dados enquanto espera pelos operadores.
 */
@Service
public class TicketIssuanceService {

    private static final Logger log = LoggerFactory.getLogger(TicketIssuanceService.class);

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PaymentConfirmedMessage(String paymentId) {}

    private final PaymentService paymentService;
    private final OperatorTicketingGateway operators;
    private final ObjectMapper objectMapper;
    private final int maxAttempts;

    public TicketIssuanceService(
            PaymentService paymentService,
            OperatorTicketingGateway operators,
            ObjectMapper objectMapper,
            @Value("${app.operators.max-attempts:3}") int maxAttempts) {
        this.paymentService = paymentService;
        this.operators = operators;
        this.objectMapper = objectMapper;
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    @KafkaListener(
            topics = EventTopics.PAGAMENTOS_CONFIRMADOS,
            groupId = "pentamove-geracao-titulos",
            properties = "auto.offset.reset=earliest")
    public void onPaymentConfirmed(String message) {
        PaymentConfirmedMessage event = objectMapper.readValue(message, PaymentConfirmedMessage.class);
        log.info("pagamentoConfirmado recebido do Kafka (pagamento {}).", event.paymentId());
        issue(event.paymentId());
    }

    /** Emite os títulos de todos os troços de um pagamento confirmado, ou publica emissãoFalhada. */
    public void issue(String paymentId) {
        List<SegmentToIssue> segments = paymentService.segmentsToIssue(paymentId);
        if (segments.isEmpty()) {
            log.info("Pagamento {}: nada a emitir (já emitido, não confirmado ou inexistente).", paymentId);
            return;
        }

        Map<Long, String> operatorRefs = new LinkedHashMap<>();
        for (SegmentToIssue segment : segments) {
            try {
                operatorRefs.put(segment.segmentId(), requestWithRetries(paymentId, segment));
            } catch (OperatorUnavailableException exception) {
                log.error("Pagamento {}: emissão falhada no operador {}: {}",
                        paymentId, segment.operatorCode(), exception.getMessage());
                operatorRefs.values().forEach(operators::cancelTicket);
                paymentService.registerIssuanceFailure(paymentId, segment.operatorCode(), exception.getMessage());
                return;
            }
        }

        int issued = paymentService.issueTickets(paymentId, operatorRefs).size();
        log.info("Pagamento {}: {} título(s) emitido(s).", paymentId, issued);
    }

    private String requestWithRetries(String paymentId, SegmentToIssue segment) {
        OperatorUnavailableException lastFailure = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return operators.issueTicket(segment.operatorCode(), paymentId, segment.seq());
            } catch (OperatorUnavailableException exception) {
                lastFailure = exception;
                log.warn("Pagamento {}: tentativa {}/{} no operador {} falhou: {}",
                        paymentId, attempt, maxAttempts, segment.operatorCode(), exception.getMessage());
            }
        }
        throw new OperatorUnavailableException(
                "O operador " + segment.operatorCode() + " não respondeu depois de " + maxAttempts + " tentativas.",
                lastFailure);
    }
}
