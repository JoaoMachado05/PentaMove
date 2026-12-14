package pt.pentamove.pipeline;

import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;


/**
 * Rota recolha-gps (Pipes and Filters, tempo real):
 *
 *   timer (GPS_SIMULATION_INTERVAL_MS) -> pedir posições ao simulador na hora simulada
 *   -> validar cada veículo -> map.gps.positions (chave = vehicleId)
 *                           -> map.gps.rejected  (dados avariados: sem id, sem coordenadas)
 *                           (veículos fora da região são descartados e só contados: Message Filter)
 *
 * Se o simulador estiver desligado, avisa uma vez e volta a tentar no ciclo seguinte (não pára o pipeline).
 */
public class RecolhaGpsRoute extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(RecolhaGpsRoute.class);
    private static final String BATCH = "pentamoveGpsBatch";

    private final PipelineConfig config;
    private final GpsConfig gps;
    private final SimulatedClock clock;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private volatile boolean simulatorUp = true;

    public RecolhaGpsRoute(PipelineConfig config, GpsConfig gps) {
        this.config = config;
        this.gps = gps;
        this.clock = new SimulatedClock(gps, Instant.now());
    }

    @Override
    public void configure() {
        String kafka = "?brokers=" + config.kafkaBrokers();

        from("timer:recolha-gps?period=" + gps.intervalMs() + "&delay=2000")
                .routeId("recolha-gps")
                .process(this::collect)
                .filter(exchangeProperty(BATCH).isNotNull())
                // Um lote completo permite retirar veículos que terminaram o serviço, mesmo quando fica vazio.
                .setBody(e -> Messages.write(e.getProperty(BATCH, GpsPositions.Batch.class).snapshot(gps.intervalMs())))
                .setHeader(KafkaConstants.KEY, constant("fleet"))
                .to("kafka:" + Topics.GPS_SNAPSHOTS + kafka + "&compressionCodec=gzip")
                .removeHeader(KafkaConstants.KEY)
                // posições válidas: uma mensagem por veículo
                .setBody(e -> e.getProperty(BATCH, GpsPositions.Batch.class).positions())
                .split(body())
                    .process(e -> toMessage(e, "vehicleId"))
                    .to("kafka:" + Topics.GPS_POSITIONS + kafka)
                .end()
                // posições rejeitadas
                .setBody(e -> e.getProperty(BATCH, GpsPositions.Batch.class).rejected())
                .split(body())
                    .process(e -> toMessage(e, null))
                    .to("kafka:" + Topics.GPS_REJECTED + kafka)
                .end();
    }

    private void collect(Exchange exchange) {
        LocalDateTime simulatedAt = clock.at(Instant.now());
        String url = gps.simulatorUrl() + "/api/vehicles?at="
                + URLEncoder.encode(simulatedAt.toString(), StandardCharsets.UTF_8);
        try {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + response.statusCode() + ": " + response.body());
            }
            GpsPositions.Batch batch = GpsPositions.fromSimulator(response.body(), simulatedAt);
            if (!simulatorUp) {
                LOG.info("Simulador de GPS voltou a responder.");
                simulatorUp = true;
            }
            LOG.info("recolha-gps {} ({}): {} posições, {} fora da região, {} rejeitadas", simulatedAt, gps.mode(),
                    batch.positions().size(), batch.outsideRegion(), batch.rejected().size());
            exchange.setProperty(BATCH, batch);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            if (simulatorUp) {
                LOG.warn("Simulador de GPS sem resposta em {} ({}). Volto a tentar a cada {} ms.",
                        gps.simulatorUrl(), e.getMessage(), gps.intervalMs());
                simulatorUp = false;
            }
        }
    }

    private static void toMessage(Exchange exchange, String keyField) {
        var node = exchange.getIn().getBody(com.fasterxml.jackson.databind.node.ObjectNode.class);
        if (keyField != null) {
            // a mesma chave vai sempre para a mesma partição: as posições de um veículo ficam por ordem
            exchange.getIn().setHeader(KafkaConstants.KEY, node.path(keyField).asText());
        }
        exchange.getIn().setBody(Messages.write(node));
    }

}
