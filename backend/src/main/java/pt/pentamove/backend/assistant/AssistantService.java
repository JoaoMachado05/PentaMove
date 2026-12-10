package pt.pentamove.backend.assistant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.boot.json.JsonWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import pt.pentamove.backend.assistant.AssistantDtos.SuggestedPlace;
import pt.pentamove.backend.assistant.AssistantDtos.TripPlanRequest;
import pt.pentamove.backend.assistant.AssistantDtos.TripPlanResponse;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Assistente de viagem (depois da compra): se a viagem é de passeio, sugere sítios no destino.
 *  - A IA só pode escolher sítios da tabela places (lista verificada): os ids que não existem são descartados.
 *  - Se a IA não estiver configurada ou falhar, responde com a lista base (mesmo formato, aiUsed = false).
 *  - Viagem de trabalho: não sugere nada, só deseja boa viagem.
 */
@Service
public class AssistantService {

    private static final Logger LOG = LoggerFactory.getLogger(AssistantService.class);

    /** Centro de cada cidade (o mesmo do frontend), de onde se conta o tempo a pé. */
    static final Map<String, double[]> CITY_CENTRES = Map.of(
            "Braga", new double[] {41.5510583, -8.4280045},
            "Barcelos", new double[] {41.5314496, -8.6192306},
            "Guimarães", new double[] {41.4417677, -8.2955712},
            "Vila Nova de Famalicão", new double[] {41.4087313, -8.4927761},
            "Viana do Castelo", new double[] {41.6935131, -8.828277});

    static final Set<String> LANGUAGES = Set.of("pt", "en", "es", "fr");

    private static final Map<String, String> LANGUAGE_NAMES = Map.of(
            "pt", "português de Portugal", "en", "English", "es", "español", "fr", "français");

    private static final Map<String, String> WORK_MESSAGE = Map.of(
            "pt", "Boa viagem e bom trabalho! Os teus bilhetes ficam em \"Bilhetes\", também sem rede.",
            "en", "Have a good trip and a productive day! Your tickets are in \"Tickets\", even offline.",
            "es", "¡Buen viaje y buen trabajo! Tus billetes están en \"Billetes\", también sin conexión.",
            "fr", "Bon voyage et bonne journée de travail ! Tes billets sont dans « Billets », même hors ligne.");

    private static final Map<String, String> BASE_INTRO = Map.of(
            "pt", "Alguns sítios a não perder em %s, com o tempo a pé desde o centro:",
            "en", "A few places not to miss in %s, with walking time from the centre:",
            "es", "Algunos sitios que no te puedes perder en %s, con el tiempo a pie desde el centro:",
            "fr", "Quelques lieux à ne pas manquer à %s, avec le temps à pied depuis le centre :");

    private final JdbcTemplate jdbc;
    private final ClaudeClient claude;

    public AssistantService(JdbcTemplate jdbc, ClaudeClient claude) {
        this.jdbc = jdbc;
        this.claude = claude;
    }

    public record Place(long id, String name, String category, String descriptionPt, String descriptionEn,
                 String tipPt, String tipEn, double lat, double lon, int visitMinutes, int walkMinutes) {

        public String description(String language) {
            return "pt".equals(language) ? descriptionPt : descriptionEn;
        }

        public String tip(String language) {
            return "pt".equals(language) ? tipPt : tipEn;
        }
    }

    public TripPlanResponse plan(TripPlanRequest request) {
        if (request == null || request.city() == null || !CITY_CENTRES.containsKey(request.city().trim())) {
            throw new IllegalArgumentException("Cidade desconhecida. Usa uma das cinco cidades do Pentágono Urbano.");
        }
        String city = request.city().trim();
        String language = request.language() != null && LANGUAGES.contains(request.language().toLowerCase(Locale.ROOT))
                ? request.language().toLowerCase(Locale.ROOT) : "pt";
        String purpose = "TRABALHO".equalsIgnoreCase(request.purpose()) ? "TRABALHO" : "LAZER";

        if (purpose.equals("TRABALHO")) {
            return new TripPlanResponse(purpose, false, WORK_MESSAGE.get(language), List.of(), null);
        }

        List<Place> places = places(city);
        return askAi(city, language, request, places).orElseGet(() -> baseList(city, language, places));
    }

    public List<Place> places(String city) {
        double[] centre = CITY_CENTRES.get(city);
        return jdbc.query("SELECT id, name, category, description_pt, description_en, tip_pt, tip_en, lat, lon, visit_minutes "
                        + "FROM places WHERE city = ? ORDER BY id",
                (rs, n) -> new Place(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getString(7), rs.getDouble(8), rs.getDouble(9), rs.getInt(10),
                        walkMinutes(centre[0], centre[1], rs.getDouble(8), rs.getDouble(9))),
                city);
    }

    /** Minutos a pé: distância em linha reta × 1,3 (as ruas não são retas) a 80 m por minuto. */
    static int walkMinutes(double lat1, double lon1, double lat2, double lon2) {
        double r = 6_371_000;
        double dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double meters = 2 * r * Math.asin(Math.sqrt(a));
        return Math.max(1, (int) Math.round(meters * 1.3 / 80));
    }

    /** Lista base sem IA: um sítio de cada categoria, os mais perto primeiro, no máximo 5. */
    TripPlanResponse baseList(String city, String language, List<Place> places) {
        Set<String> categories = new LinkedHashSet<>();
        List<SuggestedPlace> picks = new ArrayList<>();
        for (Place p : places.stream().sorted(Comparator.comparingInt(Place::walkMinutes)).toList()) {
            if (picks.size() < 5 && categories.add(p.category())) picks.add(toSuggested(p, language, null));
        }
        return new TripPlanResponse("LAZER", false, BASE_INTRO.get(language).formatted(city), picks, null);
    }

    private SuggestedPlace toSuggested(Place p, String language, String why) {
        return new SuggestedPlace(p.id(), p.name(), p.category(), p.description(language), p.tip(language), why,
                p.walkMinutes(), p.visitMinutes(), p.lat(), p.lon());
    }

    private Optional<TripPlanResponse> askAi(String city, String language, TripPlanRequest request, List<Place> places) {
        if (!claude.isConfigured() || places.isEmpty()) return Optional.empty();

        List<Map<String, Object>> list = new ArrayList<>();
        for (Place p : places) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.id());
            m.put("nome", p.name());
            m.put("categoria", p.category());
            m.put("descricao", p.descriptionPt());
            if (p.tipPt() != null) m.put("dica", p.tipPt());
            m.put("minutosAPeDesdeOCentro", p.walkMinutes());
            m.put("duracaoDaVisitaMin", p.visitMinutes());
            list.add(m);
        }
        Map<String, Object> trip = new LinkedHashMap<>();
        trip.put("cidade", city);
        trip.put("data", request.date());
        trip.put("horaDeChegada", request.arrival());
        trip.put("locais", list);

        String system = """
                És o assistente de viagem do PentaMove, uma plataforma de transportes no Minho (Portugal).
                O passageiro comprou uma viagem de passeio e vai chegar à cidade indicada.
                Regras obrigatórias:
                - Escolhe entre 3 e 5 locais APENAS da lista recebida, pelo id. Nunca inventes locais, horários ou preços.
                - Tem em conta a hora de chegada, os minutos a pé e a duração de cada visita; ordena por um percurso que faça sentido.
                - Se houver uma dica (ex.: feira só às quintas), respeita-a e menciona-a se for relevante para a data.
                - Inclui pelo menos um sítio para comer ou um doce, se existir na lista.
                - Escreve em %s, num tom simpático e curto.
                - Sugere uma hora para começar o regresso (HH:MM) que deixe tempo para as visitas, ou null se não souberes a hora de chegada.
                Responde só com JSON, sem texto à volta, neste formato:
                {"intro": "uma frase", "picks": [{"id": 1, "why": "uma frase sobre porque vale a pena"}], "returnSuggestion": "17:30"}
                """.formatted(LANGUAGE_NAMES.get(language));

        Optional<String> answer = claude.complete(system, JsonWriter.standard().writeToString(trip), 1500);
        if (answer.isEmpty()) return Optional.empty();
        try {
            String json = answer.get().trim();
            int start = json.indexOf('{'), end = json.lastIndexOf('}');
            Map<String, Object> parsed = JsonParserFactory.getJsonParser().parseMap(json.substring(start, end + 1));
            Map<Long, Place> byId = new LinkedHashMap<>();
            places.forEach(p -> byId.put(p.id(), p));
            List<SuggestedPlace> picks = new ArrayList<>();
            if (parsed.get("picks") instanceof List<?> raw) {
                for (Object o : raw) {
                    if (!(o instanceof Map<?, ?> pick) || !(pick.get("id") instanceof Number id)) continue;
                    Place p = byId.get(id.longValue());
                    if (p == null || picks.stream().anyMatch(s -> s.id() == p.id())) continue; // id inventado ou repetido
                    picks.add(toSuggested(p, language, pick.get("why") == null ? null : pick.get("why").toString()));
                    if (picks.size() == 5) break;
                }
            }
            if (picks.isEmpty()) return Optional.empty();
            Object ret = parsed.get("returnSuggestion");
            String returnSuggestion = ret != null && ret.toString().matches("\\d{1,2}:\\d{2}")
                    ? LocalTime.parse(ret.toString().length() == 4 ? "0" + ret : ret.toString()).toString() : null;
            String intro = parsed.get("intro") == null ? BASE_INTRO.get(language).formatted(city) : parsed.get("intro").toString();
            return Optional.of(new TripPlanResponse("LAZER", true, intro, picks, returnSuggestion));
        } catch (Exception e) {
            LOG.warn("Resposta da IA ilegível, uso a lista base: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
