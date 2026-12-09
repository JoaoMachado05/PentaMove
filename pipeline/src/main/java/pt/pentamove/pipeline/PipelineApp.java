package pt.pentamove.pipeline;

import org.apache.camel.main.Main;

/**
 * Arranca o pipeline Camel do PentaMove (Pipes and Filters, "Worker Pool" do deployment).
 *
 * Recolha de posições do simulador de GPS (variáveis GPS_SIMULATION_*):
 *   timer -> recolha-gps -> map.gps.positions   (dados avariados: map.gps.rejected)
 */
public class PipelineApp {

    public static void main(String[] args) throws Exception {
        PipelineConfig config = PipelineConfig.fromEnvironment();
        GpsConfig gps = GpsConfig.fromEnvironment();

        Main main = new Main();
        if (gps.mode() == GpsConfig.Mode.OFF) {
            System.out.println("Recolha de GPS desligada (GPS_SIMULATION_MODE=off).");
        } else {
            main.configure().addRoutesBuilder(new RecolhaGpsRoute(config, gps));
            System.out.println("Recolha de GPS: " + gps.simulatorUrl() + " · modo " + gps.mode()
                    + " · a cada " + gps.intervalMs() + " ms"
                    + (gps.mode() == GpsConfig.Mode.DEMO ? " · início " + gps.start() + " · velocidade " + gps.speed() + "x" : ""));
        }
        System.out.println("Pipeline Camel a correr. Kafka: " + config.kafkaBrokers());
        main.run(args);
    }
}
