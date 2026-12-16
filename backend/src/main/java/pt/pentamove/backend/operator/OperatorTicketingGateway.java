package pt.pentamove.backend.operator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Adaptador para os sistemas de bilhética dos operadores (DA3: um adaptador por operador).
 *
 * É uma SIMULAÇÃO: os operadores reais não têm API (pressuposto P2 do M2). Cada pedido devolve um
 * identificador de título. Para demonstrar a exceção do passo 7 do Cenário 1, um operador pode ser posto
 * "em falha": nesse caso o pedido espera o tempo limite e falha, como se o operador não respondesse.
 * Liga-se a falha com DEMO_FAILING_OPERATORS=CP ou em execução com POST /api/demo/operators/CP/failure.
 */
@Component
public class OperatorTicketingGateway {

    private static final Logger log = LoggerFactory.getLogger(OperatorTicketingGateway.class);

    private final long timeoutMs;
    private final Set<String> failingOperators = ConcurrentHashMap.newKeySet();

    public OperatorTicketingGateway(
            @Value("${app.operators.timeout-ms:2000}") long timeoutMs,
            @Value("${app.demo.failing-operators:}") String failingOperators) {
        this.timeoutMs = timeoutMs;
        Arrays.stream(failingOperators.split(","))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .forEach(code -> setFailing(code, true));
    }

    /** Pede ao operador a emissão do título de um troço e devolve o identificador do título. */
    public String issueTicket(String operatorCode, String paymentId, int seq) {
        if (failingOperators.contains(normalize(operatorCode))) {
            sleep(timeoutMs);
            throw new OperatorUnavailableException(
                    "O operador " + operatorCode + " não respondeu em " + timeoutMs + " ms.");
        }
        String reference = operatorCode + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        log.info("Operador {} emitiu o título {} (pagamento {}, troço {}).", operatorCode, reference, paymentId, seq);
        return reference;
    }

    /** Anula no operador um título já emitido (compensação quando outro troço falha). */
    public void cancelTicket(String operatorRef) {
        log.info("Título {} anulado no operador (compensação).", operatorRef);
    }

    public void setFailing(String operatorCode, boolean failing) {
        String code = normalize(operatorCode);
        if (failing) {
            failingOperators.add(code);
        } else {
            failingOperators.remove(code);
        }
        log.warn("Simulação: o operador {} está {}.", code, failing ? "EM FALHA (não responde)" : "a funcionar");
    }

    public Set<String> failingOperators() {
        return new TreeSet<>(failingOperators);
    }

    private static String normalize(String operatorCode) {
        return operatorCode == null ? "" : operatorCode.trim().toUpperCase(Locale.ROOT);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
