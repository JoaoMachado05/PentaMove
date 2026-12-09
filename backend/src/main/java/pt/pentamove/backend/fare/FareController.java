
package pt.pentamove.backend.fare;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/fares")
public class FareController {

    private final FareCalculationService fareCalculationService;

    public FareController(FareCalculationService fareCalculationService) {
        this.fareCalculationService = fareCalculationService;
    }

    @GetMapping("/quote")
    public FareCalculationService.FareQuote quote(
            @RequestParam String operatorCode,
            @RequestParam String origin,
            @RequestParam String destination,
            @RequestParam(required = false) Integer crowns) {

        try {
            return fareCalculationService.calculate(
                    operatorCode,
                    origin,
                    destination,
                    crowns
            );
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }
    }
}
