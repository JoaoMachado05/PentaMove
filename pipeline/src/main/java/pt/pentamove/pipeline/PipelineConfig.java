package pt.pentamove.pipeline;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Configuração do pipeline, toda fora do código (variáveis de ambiente, com valores por omissão para o PC).
 *   KAFKA_BROKERS     localhost:9092
 *   KAFKA_PARTITIONS  partições de cada tópico (>= número de réplicas de um filter)    3
 *   PIPELINE_ROUTES   rotas que esta instância corre: "all" ou lista separada por vírgulas,
 *                     ex.: "validacao-gtfs,normalizacao-gtfs" para uma réplica só desses filters   all
 *   INSTANCE_ID       nome desta instância nos logs (para ver que réplica tratou cada lote)  máquina-pid
 *   PUBLICACAO_INPUT  tópico de onde a Publicação lê (permite inserir um filter antes dela)   map.gtfs.normalized
 *   DB_URL            jdbc:postgresql://localhost:5432/pentamove   (DB_USER / DB_PASSWORD: pentamove)
 *   GTFS_PIPELINE     on | off  (off: só corre a recolha de GPS, sem base de dados)
 *   GTFS_INBOX        pasta onde chegam os feeds (ZIP FONTE-AAAA-MM-DD.zip)   data/inbox
 *   GTFS_RAW          cópia de cada ZIP recebido (claim check)               data/gtfs-raw
 *   GTFS_STAGING      ficheiros validados de cada feed, antes de publicar      data/staging
 *   OTP_DATA_DIR      pasta de dados do motor de rotas, onde o feed é publicado data/otp
 *                     (para atualizar o motor do grupo: ../Motor_Rotas_OTP2/data)
 * A recolha de GPS tem a sua própria configuração em {@link GpsConfig}.
 */
public record PipelineConfig(String kafkaBrokers, int kafkaPartitions, Set<String> routes, String instanceId,
                             String publicationInput, String dbUrl, String dbUser, String dbPassword,
                             boolean gtfsEnabled, Path inbox, Path rawDir, Path stagingDir, Path otpDataDir) {

    public static PipelineConfig fromEnvironment() {
        return new PipelineConfig(
                env("KAFKA_BROKERS", "localhost:9092"),
                Integer.parseInt(env("KAFKA_PARTITIONS", "3")),
                Arrays.stream(env("PIPELINE_ROUTES", "all").split(","))
                        .map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty())
                        .collect(Collectors.toUnmodifiableSet()),
                env("INSTANCE_ID", defaultInstanceId()),
                env("PUBLICACAO_INPUT", Topics.NORMALIZED),
                env("DB_URL", "jdbc:postgresql://localhost:5432/pentamove"),
                env("DB_USER", "pentamove"),
                env("DB_PASSWORD", "pentamove"),
                !env("GTFS_PIPELINE", "on").equalsIgnoreCase("off"),
                path("GTFS_INBOX", "data/inbox"),
                path("GTFS_RAW", "data/gtfs-raw"),
                path("GTFS_STAGING", "data/staging"),
                path("OTP_DATA_DIR", "data/otp"));
    }

    /** Esta instância corre a rota com este nome? */
    public boolean runs(String routeName) {
        return routes.contains("all") || routes.contains(routeName);
    }

    private static String defaultInstanceId() {
        try {
            return InetAddress.getLocalHost().getHostName() + "-" + ManagementFactory.getRuntimeMXBean().getPid();
        } catch (Exception e) {
            return "pipeline-" + ProcessHandle.current().pid();
        }
    }

    private static Path path(String name, String fallback) {
        return Path.of(env(name, fallback)).toAbsolutePath().normalize();
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
