package pt.pentamove.backend.payment;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.pentamove.backend.payment.PaymentDtos.PaymentRequest;
import pt.pentamove.backend.payment.PaymentDtos.PaymentResponse;
import pt.pentamove.backend.payment.PaymentDtos.TicketResponse;

import java.util.List;

/**
 * Camada de apresentação: só recebe o pedido HTTP e chama o serviço.
 * A emissão dos bilhetes já não é pedida pelo frontend: acontece por Kafka depois da confirmação.
 */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PaymentResponse createPayment(@RequestBody PaymentRequest request) {
        return paymentService.createPayment(request);
    }

    /** Simula o gateway de pagamento a confirmar (webhook). */
    @PostMapping("/{paymentId}/confirm")
    public PaymentResponse confirmPayment(@PathVariable String paymentId) {
        return paymentService.confirmPayment(paymentId);
    }

    @GetMapping("/{paymentId}")
    public PaymentResponse getPayment(@PathVariable String paymentId) {
        return paymentService.getPayment(paymentId);
    }

    /** Bilhetes do pagamento: lista vazia enquanto a emissão assíncrona não terminar. */
    @GetMapping("/{paymentId}/tickets")
    public List<TicketResponse> getTickets(@PathVariable String paymentId) {
        return paymentService.getTickets(paymentId);
    }
}
