package pt.pentamove.pipeline;

/**
 * Configuração geral do pipeline, lida de variáveis de ambiente (com valor por omissão para o PC).
 *   KAFKA_BROKERS  localhost:9092
 * A recolha de GPS tem a sua própria configuração em {@link GpsConfig}.
 */
public record PipelineConfig(String kafkaBrokers) {

    public static PipelineConfig fromEnvironment() {
        String brokers = System.getenv("KAFKA_BROKERS");
        return new PipelineConfig(brokers == null || brokers.isBlank() ? "localhost:9092" : brokers);
    }
}
