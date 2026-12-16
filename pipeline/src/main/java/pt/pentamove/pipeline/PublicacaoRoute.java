package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Data sink "Publicação no Motor de Rotas" (rota publicacao-gtfs): map.gtfs.normalized -> ZIP na pasta de
 * dados do OTP2 (OTP_DATA_DIR) + estado em gtfs_feeds. Só troca o feed quando chega o FEED_END e tudo bate certo.
 * Uma segunda rota (publicacao-gtfs-prazo) abandona, de minuto a minuto, os feeds a meio há mais de 30 minutos.
 */
public class PublicacaoRoute extends PipelineRoute {

    static final Duration FEED_DEADLINE = Duration.ofMinutes(30);

    private final GtfsRepository repository;
    private final FeedPublisher publisher;

    public PublicacaoRoute(PipelineConfig config, GtfsRepository repository) {
        super(config);
        this.repository = repository;
        this.publisher = new FeedPublisher(config.stagingDir(), config.otpDataDir());
    }

    @Override
    protected String routeName() {
        return "publicacao-gtfs";
    }

    /** Configurável (PUBLICACAO_INPUT): para inserir um filter antes da Publicação basta mudar este tópico. */
    @Override
    protected String sourceTopic() {
        return config.publicationInput();
    }

    @Override
    public void configure() {
        sendErrorsToRejected();

        from(consume(sourceTopic()))
                .routeId(routeName())
                .filter(this::currentFormat)
                .process(e -> {
                    ObjectNode msg = remember(e);
                    List<String> rejections = new ArrayList<>();
                    if ("FEED_END".equals(msg.path("type").asText())) {
                        FeedPublisher.Result r = publisher.finish(msg);
                        repository.finishFeed(r);
                        logStep(msg, "FEED_END: " + r.status() + " · " + r.message());
                        r.rejections().forEach(x -> {
                            Messages.copyTrace(msg, x);
                            rejections.add(Messages.write(x));
                        });
                        if (r.status() == FeedPublisher.Status.ACTIVE) {
                            logger.info("Feed {} ATIVO. {} Correções: {}", r.feedId(), r.message(), r.corrections());
                        } else {
                            logger.warn("Feed {} {}: {}", r.feedId(), r.status(), r.message());
                            ObjectNode feedError = Messages.rejection(r.feedId(), r.source(), routeName(), sourceTopic(),
                                    null, 0, null, null, r.reasonCode(), r.message());
                            Messages.copyTrace(msg, feedError);
                            rejections.add(Messages.write(feedError));
                        }
                    } else {
                        publisher.receive(msg);
                        logStep(msg, "lote " + msg.path("batch").asInt() + " " + msg.path("file").asText()
                                + " guardado no staging (" + msg.path("rows").size() + " linhas)");
                    }
                    e.getIn().setBody(rejections);
                    keyByFeed(e, msg.path("feedId").asText());
                })
                .split(body())
                    .to(produce(Topics.REJECTED))
                .end();

        from("timer:publicacao-prazo?period=60000")
                .routeId(routeName() + "-prazo")
                .process(e -> {
                    List<String> rejections = new ArrayList<>();
                    for (String feedId : publisher.expire(FEED_DEADLINE)) {
                        String message = "O feed não terminou em " + FEED_DEADLINE.toMinutes() + " minutos (falta o FEED_END)";
                        repository.markIncomplete(feedId, message);
                        rejections.add(Messages.write(Messages.rejection(feedId, "", routeName(), sourceTopic(),
                                null, 0, null, null, "FEED_INCOMPLETO", message)));
                    }
                    e.getIn().setBody(rejections);
                })
                .split(body())
                    .process(e -> keyByFeed(e, Messages.parse(e.getIn().getBody(String.class)).path("feedId").asText()))
                    .to(produce(Topics.REJECTED))
                .end();
    }
}
