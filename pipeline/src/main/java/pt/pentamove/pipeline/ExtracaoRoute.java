package pt.pentamove.pipeline;

import org.apache.camel.Exchange;

import java.util.Iterator;

/**
 * Filter "Extração de Dados" (rota extracao-gtfs): map.gtfs.raw -> lotes de registos em map.gtfs.extracted.
 * O split é em streaming: os lotes saem à medida que o ZIP é lido.
 */
public class ExtracaoRoute extends PipelineRoute {

    public ExtracaoRoute(PipelineConfig config) {
        super(config);
    }

    @Override
    protected String routeName() {
        return "extracao-gtfs";
    }

    @Override
    protected String sourceTopic() {
        return Topics.RAW;
    }

    @Override
    public void configure() {
        sendErrorsToRejected();

        from(consume(Topics.RAW))
                .routeId(routeName())
                .filter(this::currentFormat)
                .process(this::open)
                .split(body()).streaming()
                    .process(e -> e.getIn().setBody(Messages.write(e.getIn().getBody(com.fasterxml.jackson.databind.node.ObjectNode.class))))
                    .to(produce(Topics.EXTRACTED))
                .end()
                .process(e -> logger.info("Feed {} extraído para {}", e.getProperty(FEED_ID), Topics.EXTRACTED));
    }

    private void open(Exchange exchange) {
        var raw = remember(exchange);
        logStep(raw, "a extrair o ZIP em lotes de " + Extractor.BATCH_SIZE + " registos");
        Iterator<com.fasterxml.jackson.databind.node.ObjectNode> batches = new Extractor(raw);
        exchange.getIn().setBody(batches);
        keyByFeed(exchange, raw.path("feedId").asText());
    }
}
