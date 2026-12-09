package pt.pentamove.pipeline;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Filter Normalização de Dados: põe cada registo (já válido) no formato canónico do GTFS, para o motor
 * de rotas o ler sem surpresas. São as correções que antes se faziam à mão nos ZIPs:
 *   HORA_NORMALIZADA        6:50:00 -> 06:50:00 ; 7:05 -> 07:05:00
 *   COORDENADA_NORMALIZADA  41,5503 -> 41.5503
 *   INTEIRO_NORMALIZADO     timepoint 1.0 -> 1 (e outros campos inteiros)
 *   DATA_NORMALIZADA        2026-12-09 -> 20261209
 *   COR_NORMALIZADA         #ff0000 -> FF0000
 *   AGENCIA_PREENCHIDA      routes.agency_id vazio num feed com um só operador -> id desse operador
 * Cada correção é contada no lote (campo corrections), para se saber o que foi alterado.
 */
public final class Normalizer {

    private static final Set<String> TIME_COLUMNS = Set.of("arrival_time", "departure_time", "start_time", "end_time");
    private static final Set<String> DECIMAL_COLUMNS = Set.of("stop_lat", "stop_lon");
    private static final Set<String> DATE_COLUMNS = Set.of("start_date", "end_date", "date");
    private static final Set<String> COLOR_COLUMNS = Set.of("route_color", "route_text_color");
    private static final Set<String> INTEGER_COLUMNS = Set.of("timepoint", "direction_id", "location_type",
            "wheelchair_boarding", "wheelchair_accessible", "bikes_allowed", "route_type", "pickup_type",
            "drop_off_type", "continuous_pickup", "continuous_drop_off", "exception_type", "stop_sequence",
            "headway_secs", "exact_times", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday");

    private Normalizer() {
    }

    /**
     * Normaliza uma linha no sítio (values na ordem de header).
     * @param defaultAgencyId id do único operador do feed, ou null se houver vários (para preencher routes.agency_id)
     * @param corrections     contagem das correções feitas (código -> n)
     */
    public static void normalize(String file, List<String> header, List<String> values, String defaultAgencyId,
                                 Map<String, Integer> corrections) {
        for (int c = 0; c < header.size() && c < values.size(); c++) {
            String column = header.get(c);
            String value = values.get(c);
            if (value == null || value.isEmpty()) {
                if (column.equals("agency_id") && file.equals("routes.txt") && defaultAgencyId != null) {
                    values.set(c, defaultAgencyId);
                    count(corrections, "AGENCIA_PREENCHIDA");
                }
                continue;
            }
            String fixed = value;
            String code = null;
            if (TIME_COLUMNS.contains(column)) {
                fixed = time(value);
                code = "HORA_NORMALIZADA";
            } else if (DECIMAL_COLUMNS.contains(column)) {
                fixed = value.replace(',', '.');
                code = "COORDENADA_NORMALIZADA";
            } else if (INTEGER_COLUMNS.contains(column)) {
                Integer n = Validator.integer(value);
                if (n != null) fixed = Integer.toString(n);
                code = "INTEIRO_NORMALIZADO";
            } else if (DATE_COLUMNS.contains(column)) {
                LocalDate d = Validator.parseDate(value);
                if (d != null) fixed = d.format(DateTimeFormatter.BASIC_ISO_DATE);
                code = "DATA_NORMALIZADA";
            } else if (COLOR_COLUMNS.contains(column)) {
                fixed = value.replace("#", "").toUpperCase();
                code = "COR_NORMALIZADA";
            }
            if (!fixed.equals(value)) {
                values.set(c, fixed);
                count(corrections, code);
            }
        }
    }

    /** 6:50:00 -> 06:50:00 ; 7:05 -> 07:05:00. */
    static String time(String value) {
        String[] p = value.trim().split(":");
        if (p.length < 2) return value;
        String s = p.length > 2 ? p[2] : "00";
        return String.format("%02d:%s:%s", Integer.parseInt(p[0]), p[1], s.length() == 1 ? "0" + s : s);
    }

    private static void count(Map<String, Integer> corrections, String code) {
        corrections.merge(code, 1, Integer::sum);
    }
}
