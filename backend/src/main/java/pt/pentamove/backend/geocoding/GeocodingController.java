
package pt.pentamove.backend.geocoding;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping("/api/geocoding")
public class GeocodingController {

    private final RestClient restClient;

    public GeocodingController() {
        this.restClient = RestClient.builder()
                .baseUrl("https://nominatim.openstreetmap.org")
                .defaultHeader(
                        "User-Agent",
                        "PentaMove/1.0 (academic transport planning prototype)"
                )
                .build();
    }


@GetMapping("/search")
public List<LocationResponse> search(
        @RequestParam("q") String query) {

    if (query == null || query.isBlank()) {
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Indica um endere├ºo para pesquisar."
        );
    }

    if (query.length() > 200) {
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "O endere├ºo n├úo pode exceder 200 caracteres."
        );
    }

    List<LocationResponse> results = searchNominatim(query);

    if (!results.isEmpty()) {
        return results;
    }

    String simplified = simplifyAddress(query);

    if (!simplified.equalsIgnoreCase(query.trim())) {
        return searchNominatim(simplified);
    }

    return List.of();
}

private List<LocationResponse> searchNominatim(String query) {
    URI uri = UriComponentsBuilder
            .fromUriString("https://nominatim.openstreetmap.org/search")
            .queryParam("q", query)
            .queryParam("format", "jsonv2")
            .queryParam("countrycodes", "pt")
            .queryParam("limit", 5)
            .build()
            .encode()
            .toUri();

    try {
        NominatimResult[] results = restClient.get()
                .uri(uri)
                .retrieve()
                .body(NominatimResult[].class);

        if (results == null) {
            return List.of();
        }

        return java.util.Arrays.stream(results)
                .map(result -> new LocationResponse(
                        result.display_name(),
                        Double.parseDouble(result.lat()),
                        Double.parseDouble(result.lon())
                ))
                .toList();

    } catch (RestClientException | NumberFormatException exception) {
        throw new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "N├úo foi poss├¡vel consultar o servi├ºo de geocodifica├º├úo.",
                exception
        );
    }
}

private String simplifyAddress(String address) {
    String simplified = address.trim();

    // Remove complementos de porta, por exemplo "n.┬║ 368 - B".
    simplified = simplified.replaceAll(
            "(?i)\\s*,?\\s*n\\.?\\s*[┬║o]?\\s*\\d+\\s*(?:-\\s*[A-Za-z0-9]+)?",
            ""
    );

    // Remove n├║meros de porta isolados no endere├ºo.
    simplified = simplified.replaceAll(
            "(?i)\\s+\\d+\\s*(?:-\\s*[A-Za-z])?(?=\\s*,|\\s+-|$)",
            ""
    );

    return simplified.replaceAll("\\s+", " ").trim();
}


    public record LocationResponse(
            String displayName,
            double latitude,
            double longitude
    ) {}

    public record NominatimResult(
            String display_name,
            String lat,
            String lon
    ) {}
}
