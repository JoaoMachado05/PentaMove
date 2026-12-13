
package pt.pentamove.backend.outbox;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxPublisher {

    private static final Logger log =
            LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxEventRepository outboxEvents;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public OutboxPublisher(
            OutboxEventRepository outboxEvents,
            KafkaTemplate<String, String> kafkaTemplate) {
        this.outboxEvents = outboxEvents;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:2000}")
    public void publishPendingEvents() {
        List<OutboxEvent> pendingEvents =
                outboxEvents.findTop100ByPublishedAtIsNullOrderByCreatedAtAsc();

        for (OutboxEvent event : pendingEvents) {
            try {
                kafkaTemplate.send(
                        event.getTopic(),
                        event.getPayload()
                ).get(10, TimeUnit.SECONDS);

                event.markAsPublished();
                outboxEvents.save(event);

                log.info(
                        "Evento Outbox {} publicado no tópico {}",
                        event.getId(),
                        event.getTopic()
                );

            } catch (Exception exception) {
                String error = exception.getMessage();

                if (error == null || error.isBlank()) {
                    error = exception.getClass().getSimpleName();
                }

                event.registerFailure(error);
                outboxEvents.save(event);

                log.error(
                        "Falha ao publicar o evento Outbox {}: {}",
                        event.getId(),
                        error
                );
            }
        }
    }
}
