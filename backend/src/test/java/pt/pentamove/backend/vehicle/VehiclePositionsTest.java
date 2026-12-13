package pt.pentamove.backend.vehicle;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class VehiclePositionsTest {
    private final VehiclePositions positions = new VehiclePositions(JsonMapper.builder().build());
    private final Instant now = Instant.parse("2026-12-13T10:00:00Z");
    private final String vehicle = """
            {"vehicleId":"bus-1","routeKey":"tub:7","lat":41.55,"lon":-8.42,"simulation":true}
            """;

    private String batch(Instant collected, String vehicles) {
        return """
                {"simulatedAt":"2026-11-02T08:30:00","collectedAt":"%s","intervalMs":5000,
                 "operatorIds":["tub","cp"],"operatorCount":2,"vehicles":[%s]}
                """.formatted(collected, vehicles);
    }

    @Test
    void filtersByFeedAndLineAndExpiresUsingCollectionTime() {
        assertEquals("UNAVAILABLE", positions.forLine("TUB_BRAGA:7", now).status());
        positions.receive(batch(now, vehicle));
        assertEquals("bus-1", positions.forLine("TUB_BRAGA:7", now).vehicles().getFirst().vehicleId());
        assertEquals("AVAILABLE", positions.forLine("CP:7", now).status());
        assertTrue(positions.forLine("CP:7", now).vehicles().isEmpty());
        assertEquals("UNAVAILABLE", positions.forLine("TUBA_BCL:7", now).status());
        var stale = positions.forLine("TUB_BRAGA:7", now.plusSeconds(31));
        assertEquals("STALE", stale.status());
        assertTrue(stale.vehicles().isEmpty());
    }

    @Test
    void emptyCollectionRemovesVehiclesAndDelayedMessagesCannotRestoreThem() {
        positions.receive(batch(now, vehicle));
        positions.receive(batch(now.plusSeconds(5), ""));
        positions.receive(batch(now, vehicle));
        var result = positions.forLine("TUB_BRAGA:7", now.plusSeconds(6));
        assertEquals("AVAILABLE", result.status());
        assertTrue(result.vehicles().isEmpty());
    }
}
