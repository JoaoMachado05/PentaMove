package pt.pentamove.pipeline;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * Configuração da recolha de posições do simulador de GPS (pedido do motor de rotas, Leandro):
 *   GPS_SIMULATOR_URL          endereço do simulador                          http://localhost:18081
 *   GPS_SIMULATION_MODE        live (hora atual), demo (demonstração) ou off   live
 *   GPS_SIMULATION_INTERVAL_MS frequência de recolha das posições (ms)          5000
 *   GPS_SIMULATION_START       data e hora inicial da demonstração              hoje às 08:30
 *   GPS_SIMULATION_SPEED       velocidade do relógio simulado na demonstração   10
 */
public record GpsConfig(String simulatorUrl, Mode mode, long intervalMs, LocalDateTime start, double speed) {

    public enum Mode { LIVE, DEMO, OFF }

    public GpsConfig {
        if (intervalMs < 500) {
            throw new IllegalArgumentException("GPS_SIMULATION_INTERVAL_MS tem de ser pelo menos 500");
        }
        if (speed <= 0) {
            throw new IllegalArgumentException("GPS_SIMULATION_SPEED tem de ser maior que 0");
        }
        simulatorUrl = simulatorUrl.endsWith("/") ? simulatorUrl.substring(0, simulatorUrl.length() - 1) : simulatorUrl;
    }

    public static GpsConfig fromEnvironment() {
        return of(System.getenv("GPS_SIMULATOR_URL"), System.getenv("GPS_SIMULATION_MODE"),
                System.getenv("GPS_SIMULATION_INTERVAL_MS"), System.getenv("GPS_SIMULATION_START"),
                System.getenv("GPS_SIMULATION_SPEED"));
    }

    /** Lê os valores em texto (como vêm das variáveis de ambiente); vazio = valor por omissão. */
    static GpsConfig of(String url, String mode, String intervalMs, String start, String speed) {
        return new GpsConfig(
                blank(url) ? "http://localhost:18081" : url.trim(),
                parseMode(mode),
                blank(intervalMs) ? 5000 : Long.parseLong(intervalMs.trim()),
                blank(start) ? LocalDateTime.now().withHour(8).withMinute(30).withSecond(0).withNano(0) : parseStart(start),
                blank(speed) ? 10 : Double.parseDouble(speed.trim()));
    }

    private static Mode parseMode(String value) {
        if (blank(value)) {
            return Mode.LIVE;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "live", "atual", "real" -> Mode.LIVE;
            case "demo", "demonstracao", "demonstração" -> Mode.DEMO;
            case "off", "desligado" -> Mode.OFF;
            default -> throw new IllegalArgumentException(
                    "GPS_SIMULATION_MODE inválido: " + value + " (usa live, demo ou off)");
        };
    }

    private static LocalDateTime parseStart(String value) {
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                    "GPS_SIMULATION_START inválido: " + value + " (usa AAAA-MM-DDTHH:MM:SS)", e);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
