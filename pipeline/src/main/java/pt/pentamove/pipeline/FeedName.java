package pt.pentamove.pipeline;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nome de um feed recebido: FONTE-AAAA-MM-DD.zip, em que FONTE é o feedId do motor de rotas
 * (ex.: TUB_BRAGA-2026-12-09.zip, CP-2026-12-09.zip, CAV_L1-2026-12-09.zip).
 */
public record FeedName(String source, LocalDate feedDate) {

    private static final Pattern NAME = Pattern.compile("^([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*)-(\\d{4}-\\d{2}-\\d{2})\\.zip$");

    /** Identificador do feed no pipeline: FONTE-AAAA-MM-DD. */
    public String feedId() {
        return source + "-" + feedDate;
    }

    public static FeedName parse(String fileName) {
        Matcher m = NAME.matcher(fileName);
        if (!m.matches()) {
            throw new IllegalArgumentException(
                    "Nome de feed inválido: " + fileName + " (esperado FONTE-AAAA-MM-DD.zip, ex.: TUB_BRAGA-2026-12-09.zip)");
        }
        try {
            return new FeedName(m.group(1), LocalDate.parse(m.group(2)));
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("Data inválida no nome do feed: " + fileName);
        }
    }
}
