package pt.pentamove.backend.assistant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.boot.json.JsonWriter;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Cliente mínimo da API do Google Gemini (plano gratuito do Google AI Studio), só no backend:
 * a chave nunca vai para o browser. A chave vem da variável de ambiente GEMINI_API_KEY (app.ai.api-key)
 * e o modelo de GEMINI_MODEL (app.ai.model). Sem chave, o assistente funciona com a lista base de sítios.
 */
@Component
public class AiClient {

    private static final Logger LOG = LoggerFactory.getLogger(AiClient.class);
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";

    private final String apiKey;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public AiClient(@Value("${app.ai.api-key:}") String apiKey, @Value("${app.ai.model:gemini-3.8-flash}") String model) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.isBlank() ? "gemini-3.8-flash" : model.trim();
        LOG.info("Assistente de viagem: {}", isConfigured() ? "IA ligada (Google Gemini, modelo " + this.model + ")"
                : "sem GEMINI_API_KEY, usa só a lista base de sítios");
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    public String model() {
        return model;
    }

    /** Devolve o texto (JSON) da resposta, ou vazio se a IA não estiver configurada ou falhar (nunca lança exceção). */
    public Optional<String> complete(String system, String user, int maxTokens) {
        if (!isConfigured()) return Optional.empty();
        try {
            String body = JsonWriter.standard().writeToString(Map.of(
                    "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                    "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", user)))),
                    "generationConfig", Map.of(
                            "maxOutputTokens", maxTokens,
                            "responseMimeType", "application/json")));
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create(BASE + URLEncoder.encode(model, StandardCharsets.UTF_8) + ":generateContent"))
                    .timeout(Duration.ofSeconds(30))
                    .header("content-type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                LOG.warn("IA respondeu HTTP {}: {}", response.statusCode(), abbreviate(response.body()));
                return Optional.empty();
            }
            // candidates[0].content.parts[].text (as partes "thought" são o raciocínio do modelo e ficam de fora)
            Map<String, Object> json = JsonParserFactory.getJsonParser().parseMap(response.body());
            StringBuilder text = new StringBuilder();
            if (json.get("candidates") instanceof List<?> candidates && !candidates.isEmpty()
                    && candidates.get(0) instanceof Map<?, ?> first
                    && first.get("content") instanceof Map<?, ?> content
                    && content.get("parts") instanceof List<?> parts) {
                for (Object part : parts) {
                    if (part instanceof Map<?, ?> p && p.get("text") != null && !Boolean.TRUE.equals(p.get("thought"))) {
                        text.append(p.get("text"));
                    }
                }
            }
            if (text.isEmpty()) {
                LOG.warn("IA respondeu sem texto: {}", abbreviate(response.body()));
                return Optional.empty();
            }
            return Optional.of(text.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            LOG.warn("IA indisponível: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private static String abbreviate(String s) {
        return s == null ? "" : s.length() > 400 ? s.substring(0, 400) + "…" : s;
    }
}
