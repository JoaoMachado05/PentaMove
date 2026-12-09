package pt.pentamove.pipeline;

import org.apache.camel.Exchange;

/**
 * Sink de erros "Registo de Erros GTFS" (rota registo-erros-gtfs): map.gtfs.rejected -> tabela gtfs_rejections.
 * Ao contrário dos filters, um erro aqui não volta para map.gtfs.rejected (faria um ciclo): fica só no log.
 */
public class RegistoErrosRoute extends PipelineRoute {

    private final GtfsRepository repository;

    public RegistoErrosRoute(PipelineConfig config, GtfsRepository repository) {
        super(config);
        this.repository = repository;
    }

    @Override
    protected String routeName() {
        return "registo-erros-gtfs";
    }

    @Override
    protected String sourceTopic() {
        return Topics.REJECTED;
    }

    @Override
    public void configure() {
        onException(Exception.class)
                .maximumRedeliveries(3)
                .redeliveryDelay(1000)
                .handled(true)
                .process(e -> logger.error("Não foi possível guardar o erro",
                        e.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class)));

        from(consume(Topics.REJECTED))
                .routeId(routeName())
                .process(e -> repository.saveRejection(Messages.parse(e.getIn().getBody(String.class))));
    }
}
