package pt.pentamove.pipeline;

/** Tópicos Kafka (pipes) do pipeline. */
public final class Topics {

    /** Recolha de GPS (simulador): posições válidas e posições com dados avariados. */
    public static final String GPS_POSITIONS = "map.gps.positions";
    public static final String GPS_REJECTED = "map.gps.rejected";

    private Topics() {
    }
}
