package pt.pentamove.backend.operator;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Set;

/**
 * Só para a demonstração: põe um operador simulado a falhar, para mostrar a exceção do passo 7
 * do Cenário 1 (3 tentativas, emissãoFalhada, reserva anulada e valor devolvido).
 */
@RestController
@RequestMapping("/api/demo/operators")
public class OperatorSimulationController {

    private final OperatorTicketingGateway gateway;

    public OperatorSimulationController(OperatorTicketingGateway gateway) {
        this.gateway = gateway;
    }

    @GetMapping("/failures")
    public Map<String, Set<String>> failing() {
        return Map.of("failing", gateway.failingOperators());
    }

    @PostMapping("/{code}/failure")
    public Map<String, Set<String>> startFailing(@PathVariable String code) {
        gateway.setFailing(code, true);
        return failing();
    }

    @DeleteMapping("/{code}/failure")
    public Map<String, Set<String>> stopFailing(@PathVariable String code) {
        gateway.setFailing(code, false);
        return failing();
    }
}
