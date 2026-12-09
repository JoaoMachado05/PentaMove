package pt.pentamove.pipeline;

import java.nio.file.Path;

/**
 * Configuração geral do pipeline, lida de variáveis de ambiente (com valores por omissão para o PC).
 *   KAFKA_BROKERS   localhost:9092
 *   DB_URL          jdbc:postgresql://localhost:5432/pentamove   (DB_USER / DB_PASSWORD: pentamove)
 *   GTFS_PIPELINE   on | off  (off: só corre a recolha de GPS, sem base de dados)
 *   GTFS_INBOX      pasta onde chegam os feeds (ZIP FONTE-AAAA-MM-DD.zip)   data/inbox
 *   GTFS_RAW        cópia de cada ZIP recebido (claim check)               data/gtfs-raw
 *   GTFS_STAGING    ficheiros validados de cada feed, antes de publicar      data/staging
 *   OTP_DATA_DIR    pasta de dados do motor de rotas, onde o feed é publicado data/otp
 *                   (para atualizar o motor do grupo: ../Motor_Rotas_OTP2/data)
 * A recolha de GPS tem a sua própria configuração em {@link GpsConfig}.
 */
public record PipelineConfig(String kafkaBrokers, String dbUrl, String dbUser, String dbPassword, boolean gtfsEnabled,
                             Path inbox, Path rawDir, Path stagingDir, Path otpDataDir) {

    public static PipelineConfig fromEnvironment() {
        return new PipelineConfig(
                env("KAFKA_BROKERS", "localhost:9092"),
                env("DB_URL", "jdbc:postgresql://localhost:5432/pentamove"),
                env("DB_USER", "pentamove"),
                env("DB_PASSWORD", "pentamove"),
                !env("GTFS_PIPELINE", "on").equalsIgnoreCase("off"),
                path("GTFS_INBOX", "data/inbox"),
                path("GTFS_RAW", "data/gtfs-raw"),
                path("GTFS_STAGING", "data/staging"),
                path("OTP_DATA_DIR", "data/otp"));
    }

    private static Path path(String name, String fallback) {
        return Path.of(env(name, fallback)).toAbsolutePath().normalize();
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
