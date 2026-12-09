package pt.pentamove.pipeline;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Relógio da simulação de GPS.
 *  - live: devolve a hora atual de Portugal;
 *  - demo: começa em GPS_SIMULATION_START quando o pipeline arranca e anda GPS_SIMULATION_SPEED vezes
 *    mais depressa (10 = cada segundo real são 10 segundos simulados).
 */
public final class SimulatedClock {

    public static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    private final GpsConfig config;
    private final Instant startedAt;

    public SimulatedClock(GpsConfig config, Instant startedAt) {
        this.config = config;
        this.startedAt = startedAt;
    }

    /** Hora simulada (hora local de Portugal) no instante real {@code now}. */
    public LocalDateTime at(Instant now) {
        if (config.mode() != GpsConfig.Mode.DEMO) {
            return LocalDateTime.ofInstant(now, LISBON).withNano(0);
        }
        long realMillis = Duration.between(startedAt, now).toMillis();
        long simulatedMillis = Math.round(realMillis * config.speed());
        return config.start().plus(Duration.ofMillis(simulatedMillis)).withNano(0);
    }
}
