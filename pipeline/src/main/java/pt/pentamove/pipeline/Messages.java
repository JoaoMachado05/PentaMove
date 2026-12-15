package pt.pentamove.pipeline;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Formato das mensagens (Desafio 3 das fichas): todas levam o mesmo envelope
 * messageId, feedId, source, producedAt e schemaVersion.
 */
public final class Messages {

    public static final ObjectMapper JSON = new ObjectMapper();
    public static final int SCHEMA_VERSION = 2;

    private Messages() {
    }

    public static ObjectNode envelope(String feedId, String source) {
        ObjectNode node = JSON.createObjectNode();
        node.put("messageId", UUID.randomUUID().toString());
        node.put("feedId", feedId);
        node.put("source", source);
        node.put("producedAt", Instant.now().toString());
        node.put("schemaVersion", SCHEMA_VERSION);
        return node;
    }

    /** Novo envelope (novo messageId e producedAt) para o mesmo feed, com o mesmo traceId. */
    public static ObjectNode envelopeFrom(ObjectNode source) {
        ObjectNode node = envelope(source.path("feedId").asText(), source.path("source").asText());
        copyTrace(source, node);
        return node;
    }

    /**
     * traceId: o messageId da mensagem de map.gtfs.raw, copiado para todas as mensagens desse feed
     * (lotes, FEED_END e erros). Com ele segue-se um feed nos logs de todas as rotas e réplicas.
     */
    public static void copyTrace(ObjectNode from, ObjectNode to) {
        if (from.hasNonNull("traceId")) to.put("traceId", from.get("traceId").asText());
    }

    public static ObjectNode parse(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (JsonProcessingException | ClassCastException e) {
            throw new IllegalArgumentException("Mensagem JSON inválida: " + e.getMessage(), e);
        }
    }

    public static String write(ObjectNode node) {
        try {
            return JSON.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Mensagem de erro para map.gtfs.rejected (Desafio 5).
     * @param failedAt  rota que encontrou o erro (ex.: validacao-gtfs)
     * @param file      ficheiro GTFS do registo (null se o erro é do feed inteiro)
     * @param line      linha do ficheiro (0 se não se aplica)
     * @param original  colunas do registo que falhou (pode ser null)
     */
    public static ObjectNode rejection(String feedId, String source, String failedAt, String sourceTopic,
                                       String file, int line, String recordId, Map<String, String> original,
                                       String reasonCode, String reason) {
        ObjectNode node = envelope(feedId, source);
        node.put("failedAt", failedAt);
        node.put("sourceTopic", sourceTopic);
        if (file != null) node.put("file", file);
        if (line > 0) node.put("line", line);
        if (recordId != null) node.put("recordId", recordId);
        if (original != null) {
            ObjectNode o = node.putObject("original");
            original.forEach(o::put);
        }
        node.put("reasonCode", reasonCode);
        node.put("reason", reason);
        return node;
    }
}
