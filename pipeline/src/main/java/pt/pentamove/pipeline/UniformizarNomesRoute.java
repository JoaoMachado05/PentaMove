package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Filter "Uniformizar nomes de paragens" (rota uniformizar-nomes), inserido entre a Normalização e a Publicação
 * no teste de recombinação: map.gtfs.normalized -> map.gtfs.names. Para o ligar basta pôr a Publicação a ler
 * de map.gtfs.names (PUBLICACAO_INPUT); nenhuma outra rota muda.
 */
public class UniformizarNomesRoute extends PipelineRoute {

    public static final String OUTPUT = "map.gtfs.names";

    public UniformizarNomesRoute(PipelineConfig config) {
        super(config);
    }

    @Override
    protected String routeName() {
        return "uniformizar-nomes";
    }

    @Override
    protected String sourceTopic() {
        return Topics.NORMALIZED;
    }

    @Override
    public void configure() {
        sendErrorsToRejected();

        from(consume(Topics.NORMALIZED))
                .routeId(routeName())
                .filter(this::currentFormat)
                .process(e -> {
                    ObjectNode msg = remember(e);
                    ObjectNode out = "FEED_END".equals(msg.path("type").asText()) ? msg : NomesParagens.apply(msg);
                    if ("stops.txt".equals(msg.path("file").asText())) {
                        logStep(msg, "lote " + msg.path("batch").asInt() + " stops.txt: "
                                + out.path("corrections").path("NOME_UNIFORMIZADO").asInt(0) + " nomes uniformizados");
                    }
                    e.getIn().setBody(Messages.write(out));
                    keyByFeed(e, msg.path("feedId").asText());
                })
                .to(produce(OUTPUT));
    }
}
