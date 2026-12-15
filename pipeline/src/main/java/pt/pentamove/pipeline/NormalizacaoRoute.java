package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;

/** Filter "Normalização de Dados" (rota normalizacao-gtfs): map.gtfs.valid -> map.gtfs.normalized. */
public class NormalizacaoRoute extends PipelineRoute {

    public NormalizacaoRoute(PipelineConfig config) {
        super(config);
    }

    @Override
    protected String routeName() {
        return "normalizacao-gtfs";
    }

    @Override
    protected String sourceTopic() {
        return Topics.VALID;
    }

    @Override
    public void configure() {
        sendErrorsToRejected();

        from(consume(Topics.VALID))
                .routeId(routeName())
                .filter(this::currentFormat)
                .process(e -> {
                    ObjectNode msg = remember(e);
                    ObjectNode out = "FEED_END".equals(msg.path("type").asText()) ? msg : Batches.normalize(msg);
                    logStep(msg, "FEED_END".equals(msg.path("type").asText()) ? "FEED_END (passa)"
                            : "lote " + msg.path("batch").asInt() + " " + msg.path("file").asText()
                              + ": correções " + out.path("corrections"));
                    e.getIn().setBody(Messages.write(out));
                    keyByFeed(e, msg.path("feedId").asText());
                })
                .to(produce(Topics.NORMALIZED));
    }
}
