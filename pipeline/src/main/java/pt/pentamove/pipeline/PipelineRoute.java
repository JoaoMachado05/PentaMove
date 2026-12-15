package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Base das rotas (filters) do pipeline GTFS: endpoints Kafka e tratamento de erros comum (Desafio 5).
 *  - erro de dados (PipelineException) -> vai logo para map.gtfs.rejected com o seu código;
 *  - erro técnico (base de dados, disco, broker) -> 3 novas tentativas (1 s, 5 s, 25 s) e depois ERRO_TECNICO.
 * Nenhum erro pára o pipeline: a mensagem é tratada e o filter continua com a seguinte (RNF_D2).
 */
public abstract class PipelineRoute extends RouteBuilder {

    static final String FEED_ID = "pentamoveFeedId";
    static final String SOURCE = "pentamoveSource";
    static final String TRACE_ID = "pentamoveTraceId";

    protected final PipelineConfig config;
    protected final Logger logger = LoggerFactory.getLogger(getClass());

    protected PipelineRoute(PipelineConfig config) {
        this.config = config;
    }

    /** Nome da rota Camel (= nome do componente nas fichas). */
    protected abstract String routeName();

    /** De onde a rota lê (para o campo sourceTopic dos erros). */
    protected abstract String sourceTopic();

    /** Consumidor: cada componente tem o seu grupo, por isso recebe todas as mensagens do tópico. */
    protected String consume(String topic) {
        return "kafka:" + topic + "?brokers=" + config.kafkaBrokers() + "&groupId=" + routeName()
                + "&autoOffsetReset=earliest&maxPollRecords=50";
    }

    /** Produtor: lotes até 2 MB (o broker aceita 1 MB por omissão; os lotes têm 500 linhas, bem abaixo disso). */
    protected String produce(String topic) {
        return "kafka:" + topic + "?brokers=" + config.kafkaBrokers() + "&compressionCodec=gzip";
    }

    /** Chave Kafka = feedId: um feed inteiro na mesma partição, pela ordem (Desafio 4). */
    protected static void keyByFeed(Exchange exchange, String feedId) {
        exchange.getIn().setHeader(KafkaConstants.KEY, feedId);
    }

    /**
     * Uma linha de log por mensagem tratada: com o traceId segue-se um feed de ponta a ponta,
     * e com a instância vê-se que réplica tratou cada lote (teste de elasticidade).
     */
    protected void logStep(ObjectNode msg, String detail) {
        logger.info("[{}] {} trace={} feed={} {}", config.instanceId(), routeName(),
                shortTrace(msg.path("traceId").asText("-")), msg.path("feedId").asText(), detail);
    }

    static String shortTrace(String traceId) {
        return traceId.length() > 8 ? traceId.substring(0, 8) : traceId;
    }

    /** Guarda o feedId e a fonte da mensagem recebida, para pôr no erro se algo falhar. */
    protected static ObjectNode remember(Exchange exchange) {
        ObjectNode msg = Messages.parse(exchange.getIn().getBody(String.class));
        exchange.setProperty(FEED_ID, msg.path("feedId").asText());
        exchange.setProperty(SOURCE, msg.path("source").asText());
        exchange.setProperty(TRACE_ID, msg.path("traceId").asText(""));
        return msg;
    }

    /**
     * Mensagens de outra versão do formato (ex.: as que ficaram no Kafka de um protótipo anterior) são
     * ignoradas com um aviso, em vez de darem erro: não fazem parte de nenhum feed que este pipeline conheça.
     */
    protected boolean currentFormat(Exchange exchange) {
        try {
            ObjectNode msg = Messages.parse(exchange.getIn().getBody(String.class));
            String type = msg.path("type").asText();
            boolean ok = msg.path("schemaVersion").asInt() == Messages.SCHEMA_VERSION
                    && (sourceTopic().equals(Topics.RAW) ? msg.hasNonNull("zipPath") : type.equals("BATCH") || type.equals("FEED_END"));
            if (!ok) {
                logger.warn("{}: mensagem ignorada (formato antigo, schemaVersion {}) do feed {}", routeName(),
                        msg.path("schemaVersion").asInt(), msg.path("feedId").asText());
            }
            return ok;
        } catch (IllegalArgumentException e) {
            logger.warn("{}: mensagem ignorada (não é JSON)", routeName());
            return false;
        }
    }

    /** Liga o tratamento de erros comum. Chamar no início de configure(), antes de from(...). */
    protected void sendErrorsToRejected() {
        onException(PipelineException.class)
                .handled(true)
                .process(this::toRejection)
                .to(produce(Topics.REJECTED));

        onException(Exception.class)
                .maximumRedeliveries(3)
                .redeliveryDelay(1000)
                .useExponentialBackOff()
                .backOffMultiplier(5)
                .handled(true)
                .process(this::toRejection)
                .to(produce(Topics.REJECTED));
    }

    private void toRejection(Exchange exchange) {
        Exception error = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
        String reasonCode = error instanceof PipelineException pe ? pe.reasonCode() : "ERRO_TECNICO";
        String reason = error == null ? "erro desconhecido" : String.valueOf(error.getMessage());
        String feedId = exchange.getProperty(FEED_ID, "desconhecido", String.class);
        String source = exchange.getProperty(SOURCE, "", String.class);
        ObjectNode rejection = Messages.rejection(feedId, source, routeName(), sourceTopic(), null, 0, null, null, reasonCode, reason);
        String trace = exchange.getProperty(TRACE_ID, "", String.class);
        if (!trace.isEmpty()) rejection.put("traceId", trace);
        logger.warn("[{}] {} trace={} rejeitou o feed {}: {} {}", config.instanceId(), routeName(), shortTrace(trace),
                feedId, reasonCode, reason);
        exchange.getIn().setBody(Messages.write(rejection));
        keyByFeed(exchange, feedId);
    }
}
