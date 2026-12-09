package pt.pentamove.pipeline;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Leitura e escrita das mensagens JSON que circulam nos tópicos. */
public final class Messages {

    public static final ObjectMapper JSON = new ObjectMapper();
    public static final int SCHEMA_VERSION = 1;

    private Messages() {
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
}
