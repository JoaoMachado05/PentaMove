package pt.pentamove.backend.fare;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

import org.springframework.stereotype.Service;

@Service
public class FareCalculationService {

    private static final String CURRENCY = "EUR";

    public FareQuote calculate(
            String operatorCode,
            String origin,
            String destination,
            Integer crowns) {

        if (operatorCode == null || operatorCode.isBlank()) {
            throw new IllegalArgumentException(
                    "O código do operador é obrigatório.");
        }

        if (origin == null || origin.isBlank()
                || destination == null || destination.isBlank()) {
            throw new IllegalArgumentException(
                    "A origem e o destino são obrigatórios.");
        }

        String code = operatorCode.trim().toUpperCase(Locale.ROOT);
        String cleanOrigin = origin.trim();
        String cleanDestination = destination.trim();

        BigDecimal amount = switch (code) {
            case "TUB" -> new BigDecimal("1.55");

            case "GUIMABUS", "TRANSDEV", "TUBA_BCL",
                    "AVE", "CAV_L1", "CAV_L2", "MOBIAVE" ->
                    new BigDecimal("1.80");

            case "CP" -> new BigDecimal("3.10");

            default -> throw new IllegalArgumentException(
                    "Não existem tarifas simuladas para o operador: "
                            + code);
        };

        return new FareQuote(
                code,
                cleanOrigin,
                cleanDestination,
                amount,
                CURRENCY,
                "SIMULADA",
                "Tarifa simulada para demonstração académica. "
                        + "Não corresponde necessariamente ao preço real "
                        + "do operador.",
                null
        );
    }

    public record FareQuote(
            String operatorCode,
            String origin,
            String destination,
            BigDecimal amount,
            String currency,
            String fareType,
            String description,
            String sourceUrl
    ) {
        public FareQuote {
            amount = amount.setScale(2, RoundingMode.HALF_UP);
        }
    }
}