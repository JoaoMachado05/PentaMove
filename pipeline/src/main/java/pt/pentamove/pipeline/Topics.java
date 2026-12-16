package pt.pentamove.pipeline;

/** Tópicos Kafka (pipes) do pipeline. */
public final class Topics {

    /** Ingestão GTFS (os cinco pipes da Figura 12 do M2). */
    public static final String RAW = "map.gtfs.raw";
    public static final String EXTRACTED = "map.gtfs.extracted";
    public static final String VALID = "map.gtfs.valid";
    public static final String NORMALIZED = "map.gtfs.normalized";
    public static final String REJECTED = "map.gtfs.rejected";
    /** Bilhetes emitidos pelo backend para envio de email através do Camel. */
    public static final String BILHETES_EMITIDOS = "pentamove.bilhetes.emitidos";
    /** Compras anuladas pelo backend quando a emissão falha (UC 4.2 FA4): email a avisar do reembolso. */
    public static final String COMPRAS_ANULADAS = "pentamove.compras.anuladas";

    /** Recolha de GPS (simulador): posições válidas e posições com dados avariados. */
    public static final String GPS_POSITIONS = "map.gps.positions";
    public static final String GPS_SNAPSHOTS = "map.gps.snapshots";
    public static final String GPS_REJECTED = "map.gps.rejected";

    private Topics() {
    }
}
