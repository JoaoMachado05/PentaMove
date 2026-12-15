package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Lógica dos filters Validação e Normalização aplicada a um lote (BATCH) inteiro, sem Camel.
 * As rotas validacao-gtfs e normalizacao-gtfs só chamam estes métodos e encaminham o resultado.
 */
public final class Batches {

    /** Lote válido (só com as linhas boas, campo invalid = quantas saíram) e uma rejeição por linha má. */
    public record Validated(ObjectNode batch, List<ObjectNode> rejections) {
    }

    private Batches() {
    }

    public static List<String> header(ObjectNode batch) {
        List<String> header = new ArrayList<>();
        batch.path("header").forEach(h -> header.add(h.asText()));
        return header;
    }

    static Map<String, String> asMap(List<String> header, JsonNode row) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int c = 0; c < header.size(); c++) map.put(header.get(c), row.path(c).asText(""));
        return map;
    }

    static String recordId(String file, Map<String, String> record) {
        return GtfsFiles.spec(file)
                .map(s -> String.join(":", java.util.Arrays.stream(s.idColumns()).map(c -> record.getOrDefault(c, "")).toList()))
                .orElse("");
    }

    public static Validated validate(ObjectNode batch, String failedAt, String sourceTopic) {
        String file = batch.path("file").asText();
        List<String> header = header(batch);
        ArrayNode kept = Messages.JSON.createArrayNode();
        List<ObjectNode> rejections = new ArrayList<>();
        int line = batch.path("firstLine").asInt();
        for (JsonNode row : batch.path("rows")) {
            Map<String, String> record = asMap(header, row);
            Optional<Validator.Problem> problem = Validator.validate(file, record);
            if (problem.isPresent()) {
                ObjectNode rejection = Messages.rejection(batch.path("feedId").asText(), batch.path("source").asText(),
                        failedAt, sourceTopic, file, line, recordId(file, record), record,
                        problem.get().reasonCode(), problem.get().reason());
                Messages.copyTrace(batch, rejection);
                rejections.add(rejection);
            } else {
                kept.add(row);
            }
            line++;
        }
        ObjectNode valid = batch.deepCopy();
        valid.put("messageId", java.util.UUID.randomUUID().toString());
        valid.put("producedAt", java.time.Instant.now().toString());
        valid.set("rows", kept);
        valid.put("invalid", rejections.size());
        return new Validated(valid, rejections);
    }

    /** Normaliza o lote (novo objeto) e regista as correções feitas no campo corrections. */
    public static ObjectNode normalize(ObjectNode batch) {
        String file = batch.path("file").asText();
        List<String> header = header(batch);
        String defaultAgency = batch.hasNonNull("defaultAgencyId") ? batch.get("defaultAgencyId").asText() : null;
        Map<String, Integer> corrections = new LinkedHashMap<>();

        // routes.txt sem a coluna agency_id num feed com um só operador: acrescenta a coluna
        boolean addAgency = file.equals("routes.txt") && defaultAgency != null && !header.contains("agency_id");
        if (addAgency) header.add("agency_id");

        batch.path("headerFixes").forEach(f -> corrections.merge("CABECALHO_NORMALIZADO", 1, Integer::sum));

        ArrayNode rows = Messages.JSON.createArrayNode();
        for (JsonNode row : batch.path("rows")) {
            List<String> values = new ArrayList<>();
            row.forEach(v -> values.add(v.asText("")));
            if (addAgency) values.add("");
            Normalizer.normalize(file, header, values, defaultAgency, corrections);
            ArrayNode out = rows.addArray();
            values.forEach(out::add);
        }

        ObjectNode normalized = batch.deepCopy();
        normalized.put("messageId", java.util.UUID.randomUUID().toString());
        normalized.put("producedAt", java.time.Instant.now().toString());
        ArrayNode h = normalized.putArray("header");
        header.forEach(h::add);
        normalized.set("rows", rows);
        ObjectNode c = normalized.putObject("corrections");
        corrections.forEach(c::put);
        return normalized;
    }
}
