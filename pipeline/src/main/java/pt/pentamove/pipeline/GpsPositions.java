package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Filtros puros da recolha de GPS: valida cada veículo devolvido pelo simulador
 * (GET /api/vehicles) e converte-o para o formato das mensagens de map.gps.positions.
 */
public final class GpsPositions {

    static final String OUTSIDE_REGION = "FORA_DA_REGIAO";

    /** Região do Pentágono Urbano, com folga: Norte de Portugal (o GTFS da CP traz o país inteiro). */
    static final double MIN_LAT = 40.8, MAX_LAT = 42.2, MIN_LON = -9.3, MAX_LON = -6.1;

    private GpsPositions() {
    }

    /**
     * Resultado de uma recolha: posições válidas, veículos rejeitados (dados avariados, já com o motivo)
     * e quantos ficaram de fora por estarem fora da região (ex.: comboios da CP no resto do país).
     */
    public record Batch(List<ObjectNode> positions, List<ObjectNode> rejected, int outsideRegion,
                        LocalDateTime simulatedAt, String collectedAt, JsonNode operatorIds, int operatorCount) {
        ObjectNode snapshot(long intervalMs) {
            ObjectNode snapshot = Messages.JSON.createObjectNode();
            snapshot.put("simulatedAt", simulatedAt.toString());
            snapshot.put("collectedAt", collectedAt);
            snapshot.put("intervalMs", intervalMs);
            snapshot.set("operatorIds", operatorIds);
            snapshot.put("operatorCount", operatorCount);
            snapshot.set("vehicles", Messages.JSON.valueToTree(positions));
            return snapshot;
        }
    }

    public static Batch fromSimulator(String responseJson, LocalDateTime simulatedAt) {
        ObjectNode response = Messages.parse(responseJson);
        JsonNode vehicles = response.path("vehicles");
        if (!(vehicles instanceof ArrayNode list)) {
            throw new IllegalArgumentException("Resposta do simulador sem a lista 'vehicles'");
        }
        String collectedAt = Instant.now().toString();
        List<ObjectNode> positions = new ArrayList<>();
        List<ObjectNode> rejected = new ArrayList<>();
        int outsideRegion = 0;
        for (JsonNode vehicle : list) {
            String problem = problemOf(vehicle);
            if (OUTSIDE_REGION.equals(problem)) {
                // Message Filter: não é erro, só não interessa ao Pentágono Urbano
                outsideRegion++;
            } else if (problem == null) {
                positions.add(toPosition(vehicle, simulatedAt, collectedAt));
            } else {
                ObjectNode r = Messages.JSON.createObjectNode();
                r.put("messageId", UUID.randomUUID().toString());
                r.put("failedAt", "recolha-gps");
                r.put("reasonCode", problem);
                r.put("simulatedAt", simulatedAt.toString());
                r.set("original", vehicle);
                rejected.add(r);
            }
        }
        return new Batch(positions, rejected, outsideRegion, simulatedAt, collectedAt,
                response.get("operatorIds"), response.path("operators").asInt());
    }

    /** null se o veículo está bom; senão o código do problema. */
    static String problemOf(JsonNode v) {
        if (v.path("vehicle_id").asText("").isBlank() || v.path("operator_id").asText("").isBlank()) {
            return "CAMPO_OBRIGATORIO_EM_FALTA";
        }
        if (!v.path("lat").isNumber() || !v.path("lon").isNumber()) {
            return "COORDENADAS_INVALIDAS";
        }
        double lat = v.path("lat").asDouble(), lon = v.path("lon").asDouble();
        if (lat < MIN_LAT || lat > MAX_LAT || lon < MIN_LON || lon > MAX_LON) {
            return OUTSIDE_REGION;
        }
        if (v.path("speed_mps").asDouble(0) < 0) {
            return "VELOCIDADE_INVALIDA";
        }
        return null;
    }

    static ObjectNode toPosition(JsonNode v, LocalDateTime simulatedAt, String collectedAt) {
        ObjectNode p = Messages.JSON.createObjectNode();
        p.put("messageId", UUID.randomUUID().toString());
        p.put("vehicleId", v.path("vehicle_id").asText());
        p.put("operator", v.path("operator_id").asText());
        p.put("operatorName", v.path("operator").asText(""));
        p.put("vehicleType", v.path("vehicle_type").asText("bus"));
        p.put("line", v.path("route").asText(""));
        p.put("routeKey", v.path("route_key").asText(""));
        p.put("tripId", v.path("trip_id").asText(""));
        p.put("headsign", v.path("headsign").asText(""));
        p.put("lat", v.path("lat").asDouble());
        p.put("lon", v.path("lon").asDouble());
        p.put("bearing", v.path("bearing").asDouble(0));
        p.put("speedKmh", Math.round(v.path("speed_mps").asDouble(0) * 36) / 10.0);
        p.put("simulatedAt", simulatedAt.toString());
        p.put("collectedAt", collectedAt);
        p.put("simulation", true);
        p.put("schemaVersion", Messages.SCHEMA_VERSION);
        return p;
    }
}
