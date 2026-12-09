package pt.pentamove.pipeline;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Filter Validação de Dados: valida cada registo SOZINHO (sem estado, propriedade 2 do M2).
 * Aceita formatos que a Normalização sabe corrigir (ex.: hora 6:50:00, coordenada 41,55, timepoint 1.0);
 * rejeita o que não tem conserto (campo obrigatório vazio, hora 25:99, coordenada fora de Portugal).
 * As referências entre registos (ex.: stop_times -> stops) são verificadas no fim, na Publicação.
 */
public final class Validator {

    /** Portugal continental: uma paragem fora disto é um erro de dados. */
    static final double LAT_MIN = 36.9, LAT_MAX = 42.2, LON_MIN = -9.6, LON_MAX = -6.1;

    private static final Pattern TIME = Pattern.compile("^\\d{1,2}:\\d{2}(:\\d{2})?$");
    private static final Pattern DATE_BASIC = Pattern.compile("^\\d{8}$");
    private static final Pattern DATE_ISO = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    static final String[] DAYS = {"monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"};

    public record Problem(String reasonCode, String reason) {
    }

    private Validator() {
    }

    public static Optional<Problem> validate(String file, Map<String, String> r) {
        return switch (file) {
            case "agency.txt" -> firstOf(
                    () -> required(r, "agency_name", "agency_url", "agency_timezone"),
                    () -> timezone(r, "agency_timezone"));
            case "stops.txt" -> firstOf(
                    () -> required(r, "stop_id"),
                    () -> needsPosition(r) ? firstOf(
                            () -> required(r, "stop_name", "stop_lat", "stop_lon"),
                            () -> coordinates(r)) : Optional.empty(),
                    () -> optionalIntIn(r, "location_type", 0, 4));
            case "routes.txt" -> firstOf(
                    () -> required(r, "route_id", "route_type"),
                    () -> blank(r, "route_short_name") && blank(r, "route_long_name")
                            ? problem("CAMPO_OBRIGATORIO_EM_FALTA", "A linha não tem route_short_name nem route_long_name")
                            : Optional.empty(),
                    () -> routeType(r));
            case "calendar.txt" -> firstOf(
                    () -> required(r, "service_id", "start_date", "end_date"),
                    () -> date(r, "start_date"), () -> date(r, "end_date"),
                    () -> weekDays(r),
                    () -> parseDate(r.get("end_date")).isBefore(parseDate(r.get("start_date")))
                            ? problem("DATA_INVALIDA", "end_date é anterior a start_date") : Optional.empty());
            case "calendar_dates.txt" -> firstOf(
                    () -> required(r, "service_id", "date", "exception_type"),
                    () -> date(r, "date"),
                    () -> optionalIntIn(r, "exception_type", 1, 2));
            case "trips.txt" -> firstOf(
                    () -> required(r, "route_id", "service_id", "trip_id"),
                    () -> optionalIntIn(r, "direction_id", 0, 1));
            case "stop_times.txt" -> firstOf(
                    () -> required(r, "trip_id", "stop_id", "stop_sequence"),
                    () -> intAtLeast(r, "stop_sequence", 0),
                    () -> optionalTime(r, "arrival_time"), () -> optionalTime(r, "departure_time"),
                    () -> !blank(r, "arrival_time") && !blank(r, "departure_time")
                            && seconds(r.get("departure_time")) < seconds(r.get("arrival_time"))
                            ? problem("HORA_INVALIDA", "departure_time é anterior a arrival_time") : Optional.empty(),
                    () -> optionalIntIn(r, "timepoint", 0, 1),
                    () -> optionalIntIn(r, "pickup_type", 0, 3), () -> optionalIntIn(r, "drop_off_type", 0, 3));
            case "frequencies.txt" -> firstOf(
                    () -> required(r, "trip_id", "start_time", "end_time", "headway_secs"),
                    () -> optionalTime(r, "start_time"), () -> optionalTime(r, "end_time"),
                    () -> intAtLeast(r, "headway_secs", 1),
                    () -> seconds(r.get("end_time")) <= seconds(r.get("start_time"))
                            ? problem("HORA_INVALIDA", "end_time tem de ser depois de start_time") : Optional.empty());
            default -> Optional.empty();
        };
    }

    /** Corre as verificações por ordem e pára na primeira que falha (as seguintes podem depender das anteriores). */
    @SafeVarargs
    private static Optional<Problem> firstOf(Supplier<Optional<Problem>>... checks) {
        for (Supplier<Optional<Problem>> check : checks) {
            Optional<Problem> p = check.get();
            if (p.isPresent()) return p;
        }
        return Optional.empty();
    }

    private static Optional<Problem> problem(String code, String reason) {
        return Optional.of(new Problem(code, reason));
    }

    static boolean blank(Map<String, String> r, String name) {
        String v = r.get(name);
        return v == null || v.isBlank();
    }

    private static Optional<Problem> required(Map<String, String> r, String... names) {
        for (String name : names) {
            if (blank(r, name)) return problem("CAMPO_OBRIGATORIO_EM_FALTA", "Falta o campo " + name);
        }
        return Optional.empty();
    }

    /** Paragens (0), estações (1) e entradas (2) precisam de nome e coordenadas; nós genéricos (3) e cais (4) não. */
    private static boolean needsPosition(Map<String, String> r) {
        String type = r.getOrDefault("location_type", "").trim();
        return type.isEmpty() || type.startsWith("0") || type.startsWith("1") || type.startsWith("2");
    }

    static Double decimal(String value) {
        try {
            return Double.parseDouble(value.trim().replace(',', '.'));
        } catch (NumberFormatException | NullPointerException e) {
            return null;
        }
    }

    private static Optional<Problem> coordinates(Map<String, String> r) {
        Double lat = decimal(r.get("stop_lat")), lon = decimal(r.get("stop_lon"));
        if (lat == null || lon == null) {
            return problem("COORDENADAS_INVALIDAS", "Coordenadas não numéricas: " + r.get("stop_lat") + ", " + r.get("stop_lon"));
        }
        if (lat < LAT_MIN || lat > LAT_MAX || lon < LON_MIN || lon > LON_MAX) {
            return problem("COORDENADAS_FORA_DA_REGIAO", "Paragem fora de Portugal continental: " + lat + ", " + lon);
        }
        return Optional.empty();
    }

    static Integer integer(String value) {
        Double d = decimal(value);
        return d != null && d == Math.rint(d) ? (int) Math.round(d) : null;
    }

    private static Optional<Problem> optionalIntIn(Map<String, String> r, String name, int min, int max) {
        if (blank(r, name)) return Optional.empty();
        Integer n = integer(r.get(name));
        return n != null && n >= min && n <= max ? Optional.empty()
                : problem("FORMATO_INVALIDO", name + " tem de ser um inteiro entre " + min + " e " + max + ": " + r.get(name));
    }

    private static Optional<Problem> intAtLeast(Map<String, String> r, String name, int min) {
        Integer n = integer(r.get(name));
        return n != null && n >= min ? Optional.empty()
                : problem("FORMATO_INVALIDO", name + " tem de ser um inteiro maior ou igual a " + min + ": " + r.get(name));
    }

    private static Optional<Problem> routeType(Map<String, String> r) {
        Integer t = integer(r.get("route_type"));
        boolean ok = t != null && ((t >= 0 && t <= 12) || (t >= 100 && t <= 1702));
        return ok ? Optional.empty() : problem("FORMATO_INVALIDO", "route_type desconhecido: " + r.get("route_type"));
    }

    private static Optional<Problem> timezone(Map<String, String> r, String name) {
        try {
            ZoneId.of(r.get(name).trim());
            return Optional.empty();
        } catch (DateTimeException e) {
            return problem("FORMATO_INVALIDO", "Fuso horário desconhecido: " + r.get(name));
        }
    }

    /** Hora GTFS: H:MM, HH:MM ou HH:MM:SS (pode passar das 24h nas viagens depois da meia-noite, até 47:59:59). */
    static boolean isTime(String value) {
        if (value == null || !TIME.matcher(value.trim()).matches()) return false;
        String[] p = value.trim().split(":");
        int h = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]), s = p.length > 2 ? Integer.parseInt(p[2]) : 0;
        return h <= 47 && m <= 59 && s <= 59;
    }

    static int seconds(String value) {
        String[] p = value.trim().split(":");
        return Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60 + (p.length > 2 ? Integer.parseInt(p[2]) : 0);
    }

    private static Optional<Problem> optionalTime(Map<String, String> r, String name) {
        if (blank(r, name)) return Optional.empty();
        return isTime(r.get(name)) ? Optional.empty()
                : problem("HORA_INVALIDA", name + " não é uma hora válida: " + r.get(name));
    }

    /** Datas GTFS: AAAAMMDD (também aceita AAAA-MM-DD, que a Normalização converte). */
    static LocalDate parseDate(String value) {
        String v = value == null ? "" : value.trim();
        try {
            if (DATE_BASIC.matcher(v).matches()) return LocalDate.parse(v, DateTimeFormatter.BASIC_ISO_DATE);
            if (DATE_ISO.matcher(v).matches()) return LocalDate.parse(v);
        } catch (DateTimeException ignored) {
            // cai no null
        }
        return null;
    }

    private static Optional<Problem> date(Map<String, String> r, String name) {
        return parseDate(r.get(name)) != null ? Optional.empty()
                : problem("DATA_INVALIDA", name + " não é uma data AAAAMMDD válida: " + r.get(name));
    }

    private static Optional<Problem> weekDays(Map<String, String> r) {
        for (String day : DAYS) {
            Integer n = integer(r.getOrDefault(day, ""));
            if (n == null || (n != 0 && n != 1)) return problem("FORMATO_INVALIDO", day + " tem de ser 0 ou 1: " + r.get(day));
        }
        return Optional.empty();
    }
}
