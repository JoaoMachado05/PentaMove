package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.camel.Exchange;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * Data source "Importação GTFS do MAP" (rota importacao-gtfs).
 * No protótipo, o MAP é simulado por uma pasta de entrada: cada ZIP FONTE-AAAA-MM-DD.zip que lá aparece
 * é um feed descarregado. O ZIP fica guardado em gtfs-raw e o tópico leva só a referência (claim check),
 * porque um feed pode ter dezenas de MB, muito mais do que o tamanho máximo de uma mensagem Kafka.
 *  - feed igual ao ativo (mesmo sha256)        -> não é processado outra vez (idempotência, Desafio 4);
 *  - feed mais antigo do que o ativo da fonte  -> FEED_DESATUALIZADO, não substitui o atual.
 */
public class ImportacaoRoute extends PipelineRoute {

    private final GtfsRepository repository;

    public ImportacaoRoute(PipelineConfig config, GtfsRepository repository) {
        super(config);
        this.repository = repository;
    }

    @Override
    protected String routeName() {
        return "importacao-gtfs";
    }

    @Override
    protected String sourceTopic() {
        return "pasta de entrada";
    }

    @Override
    public void configure() {
        sendErrorsToRejected();

        String inbox = config.inbox().toString().replace('\\', '/');
        from("file:" + inbox + "?antInclude=*.zip&move=.done&moveFailed=.error&readLock=changed&readLockMinAge=2000")
                .routeId(routeName())
                .process(this::importFeed)
                .filter(body().isNotNull())
                .to(produce(Topics.RAW))
                .process(e -> logger.info("Feed {} recebido e publicado em {}", e.getProperty(FEED_ID), Topics.RAW));
    }

    private void importFeed(Exchange exchange) throws IOException {
        String fileName = exchange.getIn().getHeader(Exchange.FILE_NAME_ONLY, String.class);
        exchange.setProperty(FEED_ID, fileName);
        FeedName feed;
        try {
            feed = FeedName.parse(fileName);
        } catch (IllegalArgumentException e) {
            throw new PipelineException("NOME_DE_FEED_INVALIDO", e.getMessage());
        }
        exchange.setProperty(FEED_ID, feed.feedId());
        exchange.setProperty(SOURCE, feed.source());

        File zip = exchange.getIn().getBody(File.class);
        String sha256 = sha256(zip.toPath());
        long size = Files.size(zip.toPath());
        Optional<GtfsRepository.ActiveFeed> active = repository.activeFeed(feed.source());

        if (active.isPresent() && sha256.equals(active.get().sha256())) {
            logger.info("Feed {} é igual ao ativo {} (sha256 {}…): não é processado outra vez",
                    feed.feedId(), active.get().feedId(), sha256.substring(0, 12));
            exchange.getIn().setBody(null);
            return;
        }
        if (active.isPresent() && feed.feedDate().isBefore(active.get().feedDate())) {
            String message = "Feed de " + feed.feedDate() + " é mais antigo do que o ativo (" + active.get().feedDate()
                    + "). O motor continua com o feed ativo.";
            repository.startFeed(feed, sha256, size, "STALE", message);
            throw new PipelineException("FEED_DESATUALIZADO", message);
        }

        Files.createDirectories(config.rawDir());
        Path stored = config.rawDir().resolve(feed.feedId() + ".zip");
        Files.copy(zip.toPath(), stored, StandardCopyOption.REPLACE_EXISTING);
        repository.startFeed(feed, sha256, size, "RECEIVING", "A processar");

        ObjectNode raw = Messages.envelope(feed.feedId(), feed.source());
        raw.put("traceId", raw.path("messageId").asText());
        raw.put("feedDate", feed.feedDate().toString());
        raw.put("zipPath", stored.toString());
        raw.put("sha256", sha256);
        raw.put("sizeBytes", size);
        exchange.getIn().setBody(Messages.write(raw));
        keyByFeed(exchange, feed.feedId());
        exchange.setProperty(TRACE_ID, raw.path("traceId").asText());
        logStep(raw, "recebido " + fileName + " (" + size / 1024 + " KB, sha256 " + sha256.substring(0, 12) + "…)");
    }

    static String sha256(Path file) throws IOException {
        return FeedPublisher.sha256(file);
    }
}
