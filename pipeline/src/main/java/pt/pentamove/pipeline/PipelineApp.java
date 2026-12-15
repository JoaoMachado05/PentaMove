package pt.pentamove.pipeline;

import org.apache.camel.main.Main;
import org.postgresql.ds.PGSimpleDataSource;

import org.apache.camel.builder.RouteBuilder;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Arranca o pipeline Camel do PentaMove (Pipes and Filters, "Worker Pool" do deployment).
 *
 * Ingestão GTFS (Figura 12 do M2), que entrega os feeds validados ao motor de rotas (OTP2):
 *   pasta de entrada -> importacao-gtfs -> map.gtfs.raw -> extracao-gtfs -> map.gtfs.extracted
 *   -> validacao-gtfs -> map.gtfs.valid -> normalizacao-gtfs -> map.gtfs.normalized
 *   -> publicacao-gtfs -> ZIP em OTP_DATA_DIR (+ estado em gtfs_feeds)
 *   erros: map.gtfs.rejected -> registo-erros-gtfs -> gtfs_rejections
 *
 * Réplicas: arrancar outra instância com PIPELINE_ROUTES=validacao-gtfs,normalizacao-gtfs (por exemplo).
 * Como cada rota tem o seu groupId, as réplicas de um filter repartem as partições do tópico entre si.
 *
 * Recolha de posições do simulador de GPS (variáveis GPS_SIMULATION_*):
 *   timer -> recolha-gps -> map.gps.positions   (dados avariados: map.gps.rejected)
 */
public class PipelineApp {

    public static void main(String[] args) throws Exception {
        PipelineConfig config = PipelineConfig.fromEnvironment();
        GpsConfig gps = GpsConfig.fromEnvironment();
        Main main = new Main();
        List<String> started = new ArrayList<>();

        // os pipes têm de existir com partições suficientes antes de as réplicas se ligarem
        KafkaTopics.ensure(config, KafkaTopics.PIPELINE_TOPICS);

        if (config.gtfsEnabled()) {
            Files.createDirectories(config.inbox());
            Files.createDirectories(config.rawDir());
            Files.createDirectories(config.stagingDir());
            Files.createDirectories(config.otpDataDir());

            PGSimpleDataSource dataSource = new PGSimpleDataSource();
            dataSource.setURL(config.dbUrl());
            dataSource.setUser(config.dbUser());
            dataSource.setPassword(config.dbPassword());
            GtfsRepository repository = new GtfsRepository(dataSource);
            if (config.runs("publicacao-gtfs")) {
                int abandoned = repository.abandonReceiving();
                if (abandoned > 0) System.out.println(abandoned + " feed(s) que tinham ficado a meio passaram a INCOMPLETE.");
            }

            // Cada filter é uma rota autónoma: PIPELINE_ROUTES escolhe quais correm nesta instância (réplicas).
            add(main, config, started, "importacao-gtfs", () -> new ImportacaoRoute(config, repository));
            add(main, config, started, "extracao-gtfs", () -> new ExtracaoRoute(config));
            add(main, config, started, "validacao-gtfs", () -> new ValidacaoRoute(config));
            add(main, config, started, "normalizacao-gtfs", () -> new NormalizacaoRoute(config));
            add(main, config, started, "uniformizar-nomes", () -> new UniformizarNomesRoute(config));
            add(main, config, started, "publicacao-gtfs", () -> new PublicacaoRoute(config, repository));
            add(main, config, started, "registo-erros-gtfs", () -> new RegistoErrosRoute(config, repository));
            if (config.runs("importacao-gtfs")) System.out.println("Ingestão GTFS: pasta de entrada " + config.inbox());
            if (config.runs("publicacao-gtfs")) System.out.println("               publica em " + config.otpDataDir()
                    + " (lê de " + config.publicationInput() + ")");
        } else {
            System.out.println("Ingestão GTFS desligada (GTFS_PIPELINE=off).");
        }

        // Recolha de GPS (estava desligada por engano desde o commit do email; volta a arrancar).
        if (gps.mode() == GpsConfig.Mode.OFF || !config.runs("recolha-gps")) {
            System.out.println("Recolha de GPS desligada (GPS_SIMULATION_MODE=off ou fora de PIPELINE_ROUTES).");
        } else {
            main.configure().addRoutesBuilder(new RecolhaGpsRoute(config, gps));
            started.add("recolha-gps");
            System.out.println("Recolha de GPS: " + gps.simulatorUrl() + " · modo " + gps.mode()
                    + " · a cada " + gps.intervalMs() + " ms"
                    + (gps.mode() == GpsConfig.Mode.DEMO ? " · início " + gps.start() + " · velocidade " + gps.speed() + "x" : ""));
        }

        // Envio de bilhetes por email através do Kafka e Apache Camel.
        boolean emailEnabled = Boolean.parseBoolean(
                System.getenv().getOrDefault("TICKETS_EMAIL_ENABLED", "false"));

        if (emailEnabled) {
            main.configure().addRoutesBuilder(new TicketEmailRoute(config));
            started.add("envio-email-bilhetes");
            System.out.println("Envio de emails de bilhetes ativado.");
        } else {
            System.out.println("Envio de emails de bilhetes desligado (TICKETS_EMAIL_ENABLED=false).");
        }

        System.out.println("Instância " + config.instanceId() + " · rotas: " + started
                + " · Kafka: " + config.kafkaBrokers() + " (" + config.kafkaPartitions() + " partições por tópico)"
                + (config.gtfsEnabled() ? " · Base de dados: " + config.dbUrl() : ""));
        main.run(args);
    }

    private static void add(Main main, PipelineConfig config, List<String> started, String name,
                            Supplier<RouteBuilder> route) {
        if (config.runs(name)) {
            main.configure().addRoutesBuilder(route.get());
            started.add(name);
        }
    }
}
