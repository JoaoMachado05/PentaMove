package pt.pentamove.backend.assistant;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.pentamove.backend.assistant.AssistantDtos.TripPlanRequest;
import pt.pentamove.backend.assistant.AssistantDtos.TripPlanResponse;

import java.util.List;
import java.util.Map;

/**
 * Assistente de viagem.
 *   POST /api/assistant/trip-plan  {city, purpose: LAZER|TRABALHO, language: pt|en|es|fr, arrival: "10:27", date}
 *   GET  /api/assistant/places?city=Viana do Castelo   (a lista verificada de sítios)
 *   GET  /api/assistant/status                          (se a IA está ligada)
 */
@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final AssistantService service;
    private final AiClient ai;

    public AssistantController(AssistantService service, AiClient ai) {
        this.service = service;
        this.ai = ai;
    }

    @PostMapping("/trip-plan")
    public TripPlanResponse tripPlan(@RequestBody TripPlanRequest request) {
        return service.plan(request);
    }

    @GetMapping("/places")
    public List<?> places(@RequestParam String city) {
        if (!AssistantService.CITY_CENTRES.containsKey(city)) {
            throw new IllegalArgumentException("Cidade desconhecida.");
        }
        return service.places(city);
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("aiEnabled", ai.isConfigured(), "provider", "Google Gemini", "model", ai.model());
    }
}
