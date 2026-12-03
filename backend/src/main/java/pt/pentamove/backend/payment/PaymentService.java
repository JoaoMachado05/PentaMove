package pt.pentamove.backend.payment;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.pentamove.backend.common.NotFoundException;
import pt.pentamove.backend.payment.PaymentDtos.PaymentRequest;
import pt.pentamove.backend.payment.PaymentDtos.PaymentResponse;
import pt.pentamove.backend.payment.PaymentDtos.TicketResponse;
import pt.pentamove.backend.reservation.Reservation;
import pt.pentamove.backend.reservation.ReservationService;
import pt.pentamove.backend.reservation.ReservationStatus;
import pt.pentamove.backend.ticket.Ticket;
import pt.pentamove.backend.ticket.TicketRepository;

import java.util.List;

/**
 * {0a.4.2.c} processamento de pagamento e {0a.4.4.c} geração de títulos (Cenário 1).
 * A lógica que estava no PaymentController passou para aqui; o controlador só recebe o pedido HTTP.
 */
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final TicketRepository tickets;
    private final ReservationService reservationService;

    public PaymentService(PaymentRepository payments,
                          TicketRepository tickets,
                          ReservationService reservationService) {
        this.payments = payments;
        this.tickets = tickets;
        this.reservationService = reservationService;
    }

    @Transactional
    public PaymentResponse createPayment(PaymentRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Pedido de pagamento vazio.");
        }

        Reservation reservation = reservationService.findReservation(request.reservationId());

        if (reservation.getStatus() != ReservationStatus.PENDENTE) {
            throw new IllegalStateException("Esta reserva já foi paga ou cancelada.");
        }

        if (request.method() == null || !request.method().equalsIgnoreCase("MB_WAY")) {
            throw new IllegalArgumentException("Método de pagamento não suportado.");
        }

        if (request.phoneNumber() == null || !request.phoneNumber().matches("[0-9]{9}")) {
            throw new IllegalArgumentException("O número de telemóvel deve ter 9 dígitos.");
        }

        if (reservation.getSegments().isEmpty()) {
            throw new IllegalStateException("A reserva não tem troços.");
        }

        Payment payment = new Payment(reservation, "MB_WAY", request.phoneNumber());
        payments.save(payment);

        return PaymentResponse.from(payment);
    }

    /**
     * Para já, a confirmação é pedida pelo frontend. Quando houver um gateway de pagamento
     * simulado, é ele que chama este método (Cenário 1, passo 4).
     */
    @Transactional
    public PaymentResponse confirmPayment(String paymentId) {
        Payment payment = findPayment(paymentId);

        if (payment.isConfirmed()) {
            return PaymentResponse.from(payment);
        }

        if (payment.getStatus() != PaymentStatus.PEDIDO_RECEBIDO) {
            throw new IllegalStateException("O pagamento não pode ser confirmado neste estado.");
        }

        payment.confirm();

        return PaymentResponse.from(payment);
    }

    /**
     * Emite um título por troço. É idempotente: se já houver títulos para este pagamento,
     * devolve os mesmos em vez de emitir novos.
     */
    @Transactional
    public List<TicketResponse> issueTickets(String paymentId) {
        Payment payment = findPayment(paymentId);

        if (!payment.isConfirmed()) {
            throw new IllegalStateException("Não é possível emitir bilhetes sem pagamento confirmado.");
        }

        List<Ticket> existing = tickets.findByPaymentIdOrderBySegmentSeqAsc(paymentId);
        if (!existing.isEmpty()) {
            return existing.stream().map(TicketResponse::from).toList();
        }

        List<Ticket> issued = payment.getReservation().getSegments().stream()
                .map(segment -> new Ticket(payment, segment))
                .toList();

        return tickets.saveAll(issued).stream().map(TicketResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPayment(String paymentId) {
        return PaymentResponse.from(findPayment(paymentId));
    }

    private Payment findPayment(String paymentId) {
        return payments.findById(paymentId)
                .orElseThrow(() -> new NotFoundException("Pagamento não encontrado."));
    }
}
