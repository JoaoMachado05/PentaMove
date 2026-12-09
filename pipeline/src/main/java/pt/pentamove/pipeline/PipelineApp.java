package pt.pentamove.pipeline;

import org.apache.camel.main.Main;
import org.postgresql.ds.PGSimpleDataSource;

import java.nio.file.Files;

/**
 * Arranca o pipeline Camel do PentaMove (Pipes and Filters, "Worker Pool" do deployment).
 *
 * Ingestão GTFS (Figura 12 do M2), que entrega os feeds validados ao motor de rotas (OTP2):
 *   pasta de entrada -> importacao-gtfs -> map.gtfs.raw -> extracao-gtfs -> map.gtfs.extracted
 *   -> validacao-gtfs -> map.gtfs.valid -> normalizacao-gtfs -> map.gtfs.normalized
 *   -> publicacao-gtfs -> ZIP em OTP_DATA_DIR (+ estado em gtfs_feeds)
 *   erros: map.gtfs.rejected -> registo-erros-gtfs -> gtfs_rejections
 *
 * Recolha de posições do simulador de GPS (variáveis GPS_SIMULATION_*):
 *   timer -> recolha-gps -> map.gps.positions   (dados avariados: map.gps.rejected)
 */
public class PipelineApp {

    public static void main(String[] args) throws Exception {
        PipelineConfig config = PipelineConfig.fromEnvironment();
        GpsConfig gps = GpsConfig.fromEnvironment();
        Main main = new Main();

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
            int abandoned = repository.abandonReceiving();
            if (abandoned > 0) System.out.println(abandoned + " feed(s) que tinham ficado a meio passaram a INCOMPLETE.");

            main.configure().addRoutesBuilder(new ImportacaoRoute(config, repository));
            main.configure().addRoutesBuilder(new ExtracaoRoute(config));
            main.configure().addRoutesBuilder(new ValidacaoRoute(config));
            main.configure().addRoutesBuilder(new NormalizacaoRoute(config));
            main.configure().addRoutesBuilder(new PublicacaoRoute(config, repository));
            main.configure().addRoutesBuilder(new RegistoErrosRoute(config, repository));
            System.out.println("Ingestão GTFS: pasta de entrada " + config.inbox());
            System.out.println("               publica em " + config.otpDataDir());
        } else {
            System.out.println("Ingestão GTFS desligada (GTFS_PIPELINE=off).");
        }

        if (gps.mode() == GpsConfig.Mode.OFF) {
            System.out.println("Recolha de GPS desligada (GPS_SIMULATION_MODE=off).");
        } else {
            main.configure().addRoutesBuilder(new RecolhaGpsRoute(config, gps));
            System.out.println("Recolha de GPS: " + gps.simulatorUrl() + " · modo " + gps.mode()
                    + " · a cada " + gps.intervalMs() + " ms"
                    + (gps.mode() == GpsConfig.Mode.DEMO ? " · início " + gps.start() + " · velocidade " + gps.speed() + "x" : ""));
        }
        System.out.println("Pipeline Camel a correr. Kafka: " + config.kafkaBrokers()
                + (config.gtfsEnabled() ? " · Base de dados: " + config.dbUrl() : ""));
        main.run(args);
    }
}
