package pt.pentamove.pipeline;

/** Erro de dados com o código do Desafio 5 (vai para map.gtfs.rejected em vez de parar o pipeline). */
public class PipelineException extends RuntimeException {

    private final String reasonCode;

    public PipelineException(String reasonCode, String message) {
        super(message);
        this.reasonCode = reasonCode;
    }

    public String reasonCode() {
        return reasonCode;
    }
}
