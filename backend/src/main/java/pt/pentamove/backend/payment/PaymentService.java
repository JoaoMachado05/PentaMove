package pt.pentamove.backend.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.pentamove.backend.common.NotFoundException;
import pt.pentamove.backend.outbox.EventTopics;
import pt.pentamove.backend.outbox.OutboxWriter;
import pt.pentamove.backend.outbox.PaymentConfirmedEvent;
import pt.pentamove.backend.outbox.PurchaseCancelledEvent;
import pt.pentamove.backend.outbox.TicketIssuanceFailedEvent;
import pt.pentamove.backend.outbox.TicketIssuedEvent;
import pt.pentamove.backend.payment.PaymentDtos.PaymentRequest;
import pt.pentamove.backend.payment.PaymentDtos.PaymentResponse;
import pt.pentamove.backend.payment.PaymentDtos.SegmentToIssue;
import pt.pentamove.backend.payment.PaymentDtos.TicketResponse;
import pt.pentamove.backend.reservation.Reservation;
import pt.pentamove.backend.reservation.ReservationService;
import pt.pentamove.backend.reservation.ReservationStatus;
import pt.pentamove.backend.ticket.Ticket;
import pt.pentamove.backend.ticket.TicketRepository;
import pt.pentamove.backend.ticket.TicketStatus;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {0a.4.2.c} processamento de pagamento (UC 4.2).
 *
 * Os passos síncronos (pedir e confirmar o pagamento) respondem logo ao passageiro e ao gateway.
 * O resto do Cenário 1 é assíncrono, por mensagens Kafka registadas na outbox na mesma transação:
 * confirmar publica pagamentoConfirmado; a geração de títulos chama issueTickets ou registerIssuanceFailure;
 * uma falha de emissão chega a compensate, que anula a reserva e devolve o valor (UC 4.2 FA4).
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final TicketRepository tickets;
    private final ReservationService reservationService;
    private final OutboxWriter outbox;

    public PaymentService(
            PaymentRepository payments,
            TicketRepository tickets,
            ReservationService reservationService,
            OutboxWriter outbox
    ) {
        this.payments = payments;
        this.tickets = tickets;
        this.reservationService = reservationService;
        this.outbox = outbox;
    }

    /** Passo 3 do Cenário 1: o pedido é aceite de imediato ("pedido recebido", HTTP 202). */
    @Transactional
    public PaymentResponse createPayment(PaymentRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Pedido de pagamento vazio.");
        }

        Reservation reservation =
                reservationService.findReservation(request.reservationId());

        if (reservation.getStatus() != ReservationStatus.PENDENTE) {
            throw new IllegalStateException(
                    "Esta reserva já foi paga ou cancelada."
            );
        }

        if (request.method() == null
                || !request.method().equalsIgnoreCase("MB_WAY")) {
            throw new IllegalArgumentException(
                    "Método de pagamento não suportado."
            );
        }

        if (request.phoneNumber() == null
                || !request.phoneNumber().matches("[0-9]{9}")) {
            throw new IllegalArgumentException(
                    "O número de telemóvel deve ter 9 dígitos."
            );
        }

        if (reservation.getSegments().isEmpty()) {
            throw new IllegalStateException("A reserva não tem troços.");
        }

        Payment payment =
                new Payment(reservation, "MB_WAY", request.phoneNumber());

        payments.save(payment);

        return PaymentResponse.from(payment);
    }

    /**
     * Passo 4: o gateway confirma o pagamento (simulado pelo botão no frontend).
     * Grava a confirmação e a mensagem pagamentoConfirmado na mesma transação; a emissão dos
     * títulos acontece depois, de forma assíncrona (TicketIssuanceService).
     */
    @Transactional
    public PaymentResponse confirmPayment(String paymentId) {
        Payment payment = findPayment(paymentId);

        if (payment.getStatus() == PaymentStatus.PEDIDO_RECEBIDO) {
            payment.confirm();
            outbox.add(EventTopics.PAGAMENTOS_CONFIRMADOS, PaymentConfirmedEvent.of(
                    payment.getId(),
                    payment.getReservation().getId(),
                    payment.getAmount(),
                    payment.getCurrency(),
                    payment.getConfirmedAt().toString()));
        } else if (payment.getStatus() == PaymentStatus.PAGAMENTO_RECUSADO) {
            throw new IllegalStateException("O pagamento não pode ser confirmado neste estado.");
        }
        // Já confirmado (ou já devolvido): repetir o pedido não faz nada e devolve o estado atual.

        return PaymentResponse.from(payment);
    }

    /**
     * Troços que ainda precisam de título. Vazio se o pagamento não existir, não estiver confirmado
     * ou os títulos já tiverem sido emitidos (a mesma mensagem Kafka pode chegar duas vezes).
     */
    @Transactional(readOnly = true)
    public List<SegmentToIssue> segmentsToIssue(String paymentId) {
        Optional<Payment> found = payments.findById(paymentId);
        if (found.isEmpty()) {
            log.warn("Pagamento {} não existe: nada a emitir.", paymentId);
            return List.of();
        }
        Payment payment = found.get();
        if (!payment.isConfirmed() || !tickets.findByPaymentIdOrderBySegmentSeqAsc(paymentId).isEmpty()) {
            return List.of();
        }
        return payment.getReservation().getSegments().stream()
                .map(segment -> new SegmentToIssue(
                        segment.getId(),
                        segment.getSeq(),
                        segment.getOperator().getCode(),
                        segment.getOrigin(),
                        segment.getDestination()))
                .toList();
    }

    /**
     * Passos 6 a 9: todos os operadores emitiram o seu título. Grava um título por troço e a mensagem
     * bilhetes.emitidos (para a notificação) na mesma transação. Idempotente.
     *
     * @param operatorRefs identificador devolvido por cada operador, por id do troço
     */
    @Transactional
    public List<TicketResponse> issueTickets(String paymentId, Map<Long, String> operatorRefs) {
        Payment payment = findPayment(paymentId);

        if (!payment.isConfirmed()) {
            throw new IllegalStateException(
                    "Não é possível emitir bilhetes sem pagamento confirmado."
            );
        }

        List<Ticket> existing =
                tickets.findByPaymentIdOrderBySegmentSeqAsc(paymentId);

        if (!existing.isEmpty()) {
            return existing.stream()
                    .map(TicketResponse::from)
                    .toList();
        }

        List<Ticket> issued = payment.getReservation()
                .getSegments()
                .stream()
                .map(segment -> new Ticket(payment, segment, operatorRefs.get(segment.getId())))
                .toList();

        List<TicketResponse> responses = tickets.saveAll(issued).stream()
                .map(TicketResponse::from)
                .toList();

        outbox.add(EventTopics.BILHETES_EMITIDOS, new TicketIssuedEvent(
                payment.getId(),
                payment.getReservation().getId(),
                responses
        ));

        return responses;
    }

    /** Exceção do passo 7: um operador não respondeu. Publica emissãoFalhada para a compensação. */
    @Transactional
    public void registerIssuanceFailure(String paymentId, String operatorCode, String reason) {
        Payment payment = findPayment(paymentId);
        outbox.add(EventTopics.EMISSAO_FALHADA, TicketIssuanceFailedEvent.of(
                payment.getId(), payment.getReservation().getId(), operatorCode, reason));
    }

    /**
     * Compensação (UC 4.2 FA4): anula a reserva, anula os títulos que existam, devolve o valor (simulado)
     * e publica compras.anuladas para notificar o passageiro. Idempotente.
     */
    @Transactional
    public PaymentResponse compensate(String paymentId, String reason) {
        Payment payment = findPayment(paymentId);

        if (payment.getStatus() == PaymentStatus.PAGAMENTO_REEMBOLSADO) {
            return PaymentResponse.from(payment);
        }

        Reservation reservation = payment.getReservation();

        tickets.findByPaymentIdOrderBySegmentSeqAsc(paymentId).stream()
                .filter(ticket -> ticket.getStatus() == TicketStatus.VALIDO)
                .forEach(Ticket::annul);

        if (reservation.getStatus() == ReservationStatus.PAGA) {
            reservation.cancel();
        }

        payment.refund(reason);

        outbox.add(EventTopics.COMPRAS_ANULADAS, PurchaseCancelledEvent.of(
                payment.getId(),
                reservation.getId(),
                reservation.getOrigin(),
                reservation.getDestination(),
                payment.getAmount(),
                payment.getCurrency(),
                reason));

        log.info("Compensação do pagamento {}: reserva {} anulada e {} {} devolvidos.",
                paymentId, reservation.getId(), payment.getAmount(), payment.getCurrency());

        return PaymentResponse.from(payment);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPayment(String paymentId) {
        return PaymentResponse.from(findPayment(paymentId));
    }

    /** Bilhetes de um pagamento (lista vazia enquanto a emissão não terminar). */
    @Transactional(readOnly = true)
    public List<TicketResponse> getTickets(String paymentId) {
        findPayment(paymentId);
        return tickets.findByPaymentIdOrderBySegmentSeqAsc(paymentId).stream()
                .map(TicketResponse::from)
                .toList();
    }

    private Payment findPayment(String paymentId) {
        return payments.findById(paymentId)
                .orElseThrow(() ->
                        new NotFoundException("Pagamento não encontrado."));
    }
}
