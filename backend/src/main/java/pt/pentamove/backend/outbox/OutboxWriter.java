package pt.pentamove.backend.outbox;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Regista um evento na tabela outbox. Tem de ser chamado dentro da transação que muda o estado
 * (ex.: confirmar o pagamento): ou ficam gravados os dois, ou nenhum. O OutboxPublisher envia-o depois para o Kafka.
 */
@Component
public class OutboxWriter {

    private final OutboxEventRepository outboxEvents;
    private final ObjectMapper objectMapper;

    public OutboxWriter(OutboxEventRepository outboxEvents, ObjectMapper objectMapper) {
        this.outboxEvents = outboxEvents;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String topic, Object event) {
        try {
            outboxEvents.save(new OutboxEvent(topic, objectMapper.writeValueAsString(event)));
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Não foi possível registar o evento " + topic + ".", exception);
        }
    }
}
