package pt.pentamove.pipeline;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.TopicDescription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Cria os tópicos (pipes) com KAFKA_PARTITIONS partições antes de as rotas arrancarem, e aumenta as partições
 * dos que já existiam com menos. Sem isto o Kafka criava-os com 1 partição e uma segunda réplica de um filter
 * ficava parada: no mesmo grupo de consumidores, cada partição só é lida por uma réplica.
 */
public final class KafkaTopics {

    private static final Logger LOG = LoggerFactory.getLogger(KafkaTopics.class);

    static final List<String> PIPELINE_TOPICS = List.of(
            Topics.RAW, Topics.EXTRACTED, Topics.VALID, Topics.NORMALIZED, Topics.REJECTED,
            Topics.GPS_POSITIONS, Topics.GPS_REJECTED);

    private KafkaTopics() {
    }

    public static void ensure(PipelineConfig config, List<String> topics) {
        Properties props = new Properties();
        props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, config.kafkaBrokers());
        props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 10000);
        int partitions = Math.max(1, config.kafkaPartitions());
        try (Admin admin = Admin.create(props)) {
            Set<String> existing = admin.listTopics().names().get(15, TimeUnit.SECONDS);
            List<NewTopic> create = topics.stream().filter(t -> !existing.contains(t))
                    .map(t -> new NewTopic(t, partitions, (short) 1)).toList();
            if (!create.isEmpty()) admin.createTopics(create).all().get(15, TimeUnit.SECONDS);

            Map<String, TopicDescription> described = admin.describeTopics(
                    topics.stream().filter(existing::contains).toList()).allTopicNames().get(15, TimeUnit.SECONDS);
            Map<String, NewPartitions> grow = new HashMap<>();
            described.forEach((name, d) -> {
                if (d.partitions().size() < partitions) grow.put(name, NewPartitions.increaseTo(partitions));
            });
            if (!grow.isEmpty()) admin.createPartitions(grow).all().get(15, TimeUnit.SECONDS);
            LOG.info("Tópicos prontos com {} partições ({} criados, {} aumentados)", partitions, create.size(), grow.size());
        } catch (Exception e) {
            // não pára o arranque: o Kafka cria o tópico na primeira mensagem, mas com 1 partição
            LOG.warn("Não foi possível preparar os tópicos ({}). As réplicas podem ficar sem partições.", e.getMessage());
        }
    }
}
