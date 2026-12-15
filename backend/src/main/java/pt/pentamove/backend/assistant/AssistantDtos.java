package pt.pentamove.backend.assistant;

import java.util.List;

/** Pedidos e respostas do assistente de viagem. */
public final class AssistantDtos {

    private AssistantDtos() {
    }

    /**
     * @param city        cidade de destino (uma das cinco do Pentágono)
     * @param purpose     LAZER (passeio) ou TRABALHO
     * @param language    pt, en, es ou fr
     * @param arrival     hora de chegada HH:MM (pode faltar)
     * @param date        data da viagem AAAA-MM-DD (pode faltar)
     */
    public record TripPlanRequest(String city, String purpose, String language, String arrival, String date) {
    }

    public record SuggestedPlace(long id, String name, String category, String description, String tip,
                                 String why, int walkMinutes, int visitMinutes, double lat, double lon) {
    }

    /**
     * @param aiUsed           true se o texto foi escrito pela IA; false se é a lista base (IA desligada ou em baixo)
     * @param returnSuggestion hora sugerida para o regresso (HH:MM), ou null
     */
    public record TripPlanResponse(String purpose, boolean aiUsed, String intro, List<SuggestedPlace> places,
                                   String returnSuggestion) {
    }
}
