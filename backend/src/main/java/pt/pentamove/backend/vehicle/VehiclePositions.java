package pt.pentamove.backend.vehicle;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class VehiclePositions {
    private static final Map<String, String> FEEDS = Map.of(
            "TUB_BRAGA", "tub", "TUBA_BCL", "tuba", "GUIMABUS", "guimabus", "MOBIAVE", "mobiave",
            "AVE", "ave", "CAV_L1", "cavado_l1", "CAV_L2", "cavado_l2", "CP", "cp");

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Vehicle(String vehicleId, String routeKey, String tripId, String headsign,
                          String vehicleType, double lat, double lon) {}
    public record Snapshot(LocalDateTime simulatedAt, Instant collectedAt, long intervalMs,
                           Set<String> operatorIds, int operatorCount, List<Vehicle> vehicles) {}
    public record Result(String status, boolean simulation, LocalDateTime simulatedAt,
                         Instant collectedAt, List<Vehicle> vehicles) {}

    private final ObjectMapper json;
    private volatile Snapshot latest;

    public VehiclePositions(ObjectMapper json) {
        this.json = json;
    }

    // Cada instância que serve HTTP precisa de receber a frota completa na sua própria memória.
    @KafkaListener(topics = "map.gps.snapshots", groupId = "pentamove-vehicles-${random.uuid}")
    public synchronized void receive(String message) {
        Snapshot next = json.readValue(message, Snapshot.class);
        if (next.collectedAt() == null || next.simulatedAt() == null || next.vehicles() == null || next.intervalMs() <= 0) {
            throw new IllegalArgumentException("Recolha GPS incompleta");
        }
        if (latest == null || next.collectedAt().isAfter(latest.collectedAt())) latest = next;
    }

    public Result forLine(String lineId, Instant now) {
        int separator = lineId.indexOf(':');
        String operator = separator > 0 ? FEEDS.get(lineId.substring(0, separator)) : null;
        Snapshot batch = latest;
        if (operator == null || batch == null) return new Result("UNAVAILABLE", true, null, null, List.of());
        String routeKey = operator + lineId.substring(separator);
        boolean stale = batch.collectedAt().plusMillis(Math.max(30_000, 3 * batch.intervalMs())).isBefore(now);
        List<Vehicle> vehicles = batch.vehicles().stream().filter(v -> routeKey.equals(v.routeKey())).toList();
        // Simuladores anteriores devolvem apenas o número de operadores carregados.
        boolean covered = batch.operatorIds() != null ? batch.operatorIds().contains(operator)
                : batch.operatorCount() == FEEDS.size() || !vehicles.isEmpty();
        String status = stale ? "STALE" : covered ? "AVAILABLE" : "UNAVAILABLE";
        return new Result(status, true, batch.simulatedAt(), batch.collectedAt(),
                status.equals("AVAILABLE") ? vehicles : List.of());
    }
}
