package pt.pentamove.backend.assistant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.boot.json.JsonWriter;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Cliente mínimo da API da Anthropic (Messages API), só no backend: a chave nunca vai para o browser.
 * A chave vem da variável de ambiente ANTHROPIC_API_KEY (app.ai.api-key). Sem chave, o assistente
 * funciona na mesma com a lista base de sítios.
 */
@Component
public class ClaudeClient {

    private static final Logger LOG = LoggerFactory.getLogger(ClaudeClient.class);
    private static final URI MESSAGES = URI.create("https://api.anthropic.com/v1/messages");

    private final String apiKey;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public ClaudeClient(@Value("${app.ai.api-key:}") String apiKey, @Value("${app.ai.model:claude-haiku-5-5}") String model) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        LOG.info("Assistente de viagem: {}", isConfigured() ? "IA ligada (modelo " + model + ")"
                : "sem ANTHROPIC_API_KEY, usa só a lista base de sítios");
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    /** Devolve o texto da resposta, ou vazio se a IA não estiver configurada ou falhar (nunca lança exceção). */
    public Optional<String> complete(String system, String user, int maxTokens) {
        if (!isConfigured()) return Optional.empty();
        try {
            String body = JsonWriter.standard().writeToString(Map.of(
                    "model", model,
                    "max_tokens", maxTokens,
                    "system", system,
                    "messages", List.of(Map.of("role", "user", "content", user))));
            HttpRequest request = HttpRequest.newBuilder(MESSAGES)
                    .timeout(Duration.ofSeconds(30))
                    .header("content-type", "application/json")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                LOG.warn("IA respondeu HTTP {}: {}", response.statusCode(), abbreviate(response.body()));
                return Optional.empty();
            }
            // content é uma lista de blocos; só interessam os de texto (pode haver blocos de "thinking")
            Map<String, Object> json = JsonParserFactory.getJsonParser().parseMap(response.body());
            StringBuilder text = new StringBuilder();
            if (json.get("content") instanceof List<?> blocks) {
                for (Object block : blocks) {
                    if (block instanceof Map<?, ?> b && "text".equals(b.get("type"))) text.append(b.get("text"));
                }
            }
            return text.isEmpty() ? Optional.empty() : Optional.of(text.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            LOG.warn("IA indisponível: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private static String abbreviate(String s) {
        return s == null ? "" : s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }
}
