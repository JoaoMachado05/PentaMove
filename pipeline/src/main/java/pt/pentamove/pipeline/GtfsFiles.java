package pt.pentamove.pipeline;

import java.util.List;
import java.util.Optional;

/**
 * Ficheiros GTFS que o pipeline valida e normaliza registo a registo, pela ordem das dependências.
 * Os outros ficheiros do feed (shapes.txt, feed_info.txt, fare_*.txt, transfers.txt, ...) seguem
 * intactos a partir da cópia guardada do ZIP (claim check) e entram no feed publicado.
 */
public final class GtfsFiles {

    public record Spec(String file, boolean required, String... idColumns) {
    }

    public static final List<Spec> PROCESSED = List.of(
            new Spec("agency.txt", true, "agency_id"),
            new Spec("stops.txt", true, "stop_id"),
            new Spec("routes.txt", true, "route_id"),
            new Spec("calendar.txt", false, "service_id"),
            new Spec("calendar_dates.txt", false, "service_id", "date"),
            new Spec("trips.txt", true, "trip_id"),
            new Spec("stop_times.txt", true, "trip_id", "stop_sequence"),
            new Spec("frequencies.txt", false, "trip_id", "start_time"));

    private GtfsFiles() {
    }

    public static Optional<Spec> spec(String file) {
        return PROCESSED.stream().filter(s -> s.file().equals(file)).findFirst();
    }

    public static boolean isProcessed(String file) {
        return spec(file).isPresent();
    }
}
