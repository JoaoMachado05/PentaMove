package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.camel.Exchange;

import java.util.ArrayList;
import java.util.List;

/**
 * Filter "Validação de Dados" (rota validacao-gtfs): map.gtfs.extracted -> map.gtfs.valid (lote só com as
 * linhas boas) + uma mensagem em map.gtfs.rejected por linha má. Não pára o pipeline por causa de um registo (RNF_D2).
 */
public class ValidacaoRoute extends PipelineRoute {

    static final String TARGET = "pentamoveTarget";

    public ValidacaoRoute(PipelineConfig config) {
        super(config);
    }

    @Override
    protected String routeName() {
        return "validacao-gtfs";
    }

    @Override
    protected String sourceTopic() {
        return Topics.EXTRACTED;
    }

    @Override
    public void configure() {
        sendErrorsToRejected();

        from(consume(Topics.EXTRACTED))
                .routeId(routeName())
                .filter(this::currentFormat)
                .process(this::validate)
                .split(body())
                    .process(e -> {
                        String[] parts = e.getIn().getBody(String[].class);
                        e.getIn().setHeader(TARGET, parts[0]);
                        e.getIn().setBody(parts[1]);
                        keyByFeed(e, e.getProperty(FEED_ID, String.class));
                    })
                    .choice()
                        .when(header(TARGET).isEqualTo("valid")).to(produce(Topics.VALID))
                        .otherwise().to(produce(Topics.REJECTED))
                    .end()
                .end();
    }

    private void validate(Exchange exchange) {
        ObjectNode msg = remember(exchange);
        List<String[]> out = new ArrayList<>();
        if ("FEED_END".equals(msg.path("type").asText())) {
            logStep(msg, "FEED_END (passa)");
            out.add(new String[] {"valid", Messages.write(msg)});
        } else {
            Batches.Validated result = Batches.validate(msg, routeName(), sourceTopic());
            logStep(msg, "lote " + msg.path("batch").asInt() + " " + msg.path("file").asText() + ": "
                    + msg.path("rows").size() + " linhas, " + result.rejections().size() + " inválidas");
            for (ObjectNode rejection : result.rejections()) out.add(new String[] {"rejected", Messages.write(rejection)});
            out.add(new String[] {"valid", Messages.write(result.batch())});
            if (!result.rejections().isEmpty()) {
                logger.warn("Feed {} {}: {} registo(s) inválido(s) no lote {}", msg.path("feedId").asText(),
                        msg.path("file").asText(), result.rejections().size(), msg.path("batch").asInt());
            }
        }
        exchange.getIn().setBody(out);
    }
}
