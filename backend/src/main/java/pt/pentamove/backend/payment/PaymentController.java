
package pt.pentamove.backend.payment;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PaymentResponse createPayment(
            @RequestBody PaymentRequest request) {

        if (request.reservationId() != 1L) {
            throw new IllegalArgumentException("Reserva não encontrada.");
        }

        if (request.method() == null ||
                !request.method().equalsIgnoreCase("MB_WAY")) {
            throw new IllegalArgumentException(
                    "Método de pagamento não suportado.");
        }

        return new PaymentResponse(
                UUID.randomUUID().toString(),
                "PEDIDO_RECEBIDO",
                request.reservationId(),
                new BigDecimal("4.85"),
                "EUR",
                Instant.now().toString()
        );
    }

    public record PaymentRequest(
            Long reservationId,
            String method,
            String phoneNumber
    ) {}

    public record PaymentResponse(
            String paymentId,
            String status,
            Long reservationId,
            BigDecimal amount,
            String currency,
            String receivedAt
    ) {}
}
