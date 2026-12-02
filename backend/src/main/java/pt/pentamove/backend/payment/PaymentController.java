
package pt.pentamove.backend.payment;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@RestController
@RequestMapping("/api/payments")
@CrossOrigin(origins = "http://localhost:5173")
public class PaymentController {

    private static final List<SegmentRequest> DEFAULT_SEGMENTS = List.of(
            new SegmentRequest(
                    "TUB",
                    "Braga",
                    "Braga",
                    new BigDecimal("1.75"),
                    "Autocarro TUB",
                    "Primeiro percurso"
            ),
            new SegmentRequest(
                    "CP",
                    "Braga",
                    "Viana do Castelo",
                    new BigDecimal("3.10"),
                    "Comboio CP",
                    "Segundo percurso"
            )
    );

    private final ConcurrentMap<String, PaymentResponse> payments =
            new ConcurrentHashMap<>();

    private final ConcurrentMap<String, List<TicketResponse>> tickets =
            new ConcurrentHashMap<>();

    private final ConcurrentMap<String, List<SegmentRequest>> paymentSegments =
            new ConcurrentHashMap<>();

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PaymentResponse createPayment(
            @RequestBody PaymentRequest request) {

        if (request == null ||
                !Objects.equals(request.reservationId(), 1L)) {
            throw new IllegalArgumentException(
                    "Reserva não encontrada.");
        }

        if (request.method() == null ||
                !request.method().equalsIgnoreCase("MB_WAY")) {
            throw new IllegalArgumentException(
                    "Método de pagamento não suportado.");
        }

        if (request.phoneNumber() == null ||
                !request.phoneNumber().matches("[0-9]{9}")) {
            throw new IllegalArgumentException(
                    "O número de telemóvel deve ter 9 dígitos.");
        }

        // Compatibilidade temporária com o frontend atual.
        // Quando não são enviadas etapas, utiliza o percurso de demonstração.
        List<SegmentRequest> segments =
                request.segments() == null || request.segments().isEmpty()
                        ? DEFAULT_SEGMENTS
                        : request.segments();

        validateSegments(segments);

        List<SegmentRequest> savedSegments = List.copyOf(segments);

        BigDecimal total = savedSegments.stream()
                .map(SegmentRequest::price)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        String paymentId = UUID.randomUUID().toString();

        PaymentResponse payment = new PaymentResponse(
                paymentId,
                "PEDIDO_RECEBIDO",
                request.reservationId(),
                total,
                "EUR",
                Instant.now().toString(),
                null
        );

        paymentSegments.put(paymentId, savedSegments);
        payments.put(paymentId, payment);

        return payment;
    }

    private void validateSegments(List<SegmentRequest> segments) {
        if (segments == null || segments.isEmpty()) {
            throw new IllegalArgumentException(
                    "O percurso deve conter pelo menos uma etapa.");
        }

        if (segments.size() > 20) {
            throw new IllegalArgumentException(
                    "O percurso não pode conter mais de 20 etapas.");
        }

        for (SegmentRequest segment : segments) {
            if (segment == null ||
                    segment.operator() == null ||
                    segment.operator().isBlank() ||
                    segment.origin() == null ||
                    segment.origin().isBlank() ||
                    segment.destination() == null ||
                    segment.destination().isBlank() ||
                    segment.price() == null ||
                    segment.price().compareTo(BigDecimal.ZERO) <= 0) {

                throw new IllegalArgumentException(
                        "Cada etapa deve ter operador, origem, destino e preço válido.");
            }
        }
    }

    @PostMapping("/{paymentId}/confirm")
    public PaymentResponse confirmPayment(
            @PathVariable String paymentId) {

        PaymentResponse payment = payments.get(paymentId);

        if (payment == null) {
            throw new IllegalArgumentException(
                    "Pagamento não encontrado.");
        }

        if ("PAGAMENTO_CONFIRMADO".equals(payment.status())) {
            return payment;
        }

        if (!"PEDIDO_RECEBIDO".equals(payment.status())) {
            throw new IllegalStateException(
                    "O pagamento não pode ser confirmado neste estado.");
        }

        PaymentResponse confirmedPayment = new PaymentResponse(
                payment.paymentId(),
                "PAGAMENTO_CONFIRMADO",
                payment.reservationId(),
                payment.amount(),
                payment.currency(),
                payment.receivedAt(),
                Instant.now().toString()
        );

        payments.put(paymentId, confirmedPayment);

        return confirmedPayment;
    }

    @PostMapping("/{paymentId}/tickets")
    public List<TicketResponse> issueTickets(
            @PathVariable String paymentId) {

        PaymentResponse payment = payments.get(paymentId);

        if (payment == null) {
            throw new IllegalArgumentException(
                    "Pagamento não encontrado.");
        }

        if (!"PAGAMENTO_CONFIRMADO".equals(payment.status())) {
            throw new IllegalStateException(
                    "Não é possível emitir bilhetes sem pagamento confirmado.");
        }

        List<SegmentRequest> segments = paymentSegments.get(paymentId);

        if (segments == null || segments.isEmpty()) {
            throw new IllegalStateException(
                    "Não foram encontrados os dados do percurso.");
        }

        // Evita emitir novos identificadores em pedidos repetidos.
        return tickets.computeIfAbsent(paymentId, id ->
                segments.stream()
                        .map(segment -> new TicketResponse(
                                UUID.randomUUID().toString(),
                                segment.operator(),
                                segment.origin(),
                                segment.destination(),
                                segment.price(),
                                "EUR",
                                "PENTAMOVE|" + segment.operator() + "|" + id
                        ))
                        .toList()
        );
    }

    @GetMapping("/{paymentId}")
    public PaymentResponse getPayment(
            @PathVariable String paymentId) {

        PaymentResponse payment = payments.get(paymentId);

        if (payment == null) {
            throw new IllegalArgumentException(
                    "Pagamento não encontrado.");
        }

        return payment;
    }

    public record PaymentRequest(
            Long reservationId,
            String method,
            String phoneNumber,
            List<SegmentRequest> segments
    ) {}

    public record SegmentRequest(
            String operator,
            String origin,
            String destination,
            BigDecimal price,
            String name,
            String description
    ) {}

    public record PaymentResponse(
            String paymentId,
            String status,
            Long reservationId,
            BigDecimal amount,
            String currency,
            String receivedAt,
            String confirmedAt
    ) {}

    public record TicketResponse(
            String ticketId,
            String operator,
            String origin,
            String destination,
            BigDecimal amount,
            String currency,
            String qrCode
    ) {}
}
