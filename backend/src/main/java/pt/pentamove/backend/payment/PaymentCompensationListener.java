package pt.pentamove.backend.payment;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import pt.pentamove.backend.common.NotFoundException;
import pt.pentamove.backend.outbox.EventTopics;
import tools.jackson.databind.ObjectMapper;

/**
 * {0a.4.2.c} processamento de pagamento, lado da compensação (UC 4.2 FA4, Figura 9 do M2):
 * recebe emissãoFalhada do Kafka, anula a reserva e devolve o valor.
 */
@Component
public class PaymentCompensationListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentCompensationListener.class);

    @JsonIgnoreProperties(ignoreUnknown = true)
    record IssuanceFailedMessage(String paymentId, String reason) {}

    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;

    public PaymentCompensationListener(PaymentService paymentService, ObjectMapper objectMapper) {
        this.paymentService = paymentService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(
            topics = EventTopics.EMISSAO_FALHADA,
            groupId = "pentamove-compensacao",
            properties = "auto.offset.reset=earliest")
    public void onIssuanceFailed(String message) {
        IssuanceFailedMessage event = objectMapper.readValue(message, IssuanceFailedMessage.class);
        log.info("emissãoFalhada recebida do Kafka (pagamento {}): a compensar.", event.paymentId());
        try {
            paymentService.compensate(event.paymentId(), event.reason());
        } catch (NotFoundException exception) {
            log.warn("Pagamento {} não existe: compensação ignorada.", event.paymentId());
        }
    }
}
