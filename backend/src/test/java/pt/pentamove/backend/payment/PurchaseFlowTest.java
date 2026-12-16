package pt.pentamove.backend.payment;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import pt.pentamove.backend.operator.OperatorTicketingGateway;
import pt.pentamove.backend.outbox.EventTopics;
import pt.pentamove.backend.outbox.OutboxEvent;
import pt.pentamove.backend.outbox.OutboxEventRepository;
import pt.pentamove.backend.payment.PaymentDtos.PaymentRequest;
import pt.pentamove.backend.payment.PaymentDtos.PaymentResponse;
import pt.pentamove.backend.payment.PaymentDtos.TicketResponse;
import pt.pentamove.backend.reservation.ReservationDtos.CreateReservationRequest;
import pt.pentamove.backend.reservation.ReservationDtos.NewLeg;
import pt.pentamove.backend.reservation.ReservationService;
import pt.pentamove.backend.ticket.TicketIssuanceService;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cenário 1 de ponta a ponta, sem Kafka: chama-se diretamente o que os consumidores Kafka chamam
 * e verifica-se que cada passo deixa na outbox a mensagem que o passo seguinte consome.
 */
@SpringBootTest
class PurchaseFlowTest {

    @Autowired
    ReservationService reservationService;
    @Autowired
    PaymentService paymentService;
    @Autowired
    TicketIssuanceService ticketIssuanceService;
    @Autowired
    OperatorTicketingGateway operators;
    @Autowired
    OutboxEventRepository outboxEvents;

    @AfterEach
    void restoreOperators() {
        operators.setFailing("CP", false);
    }

    @Test
    void confirmedPaymentIssuesOneTicketPerSegmentThroughMessages() {
        String paymentId = payForTubAndCp();

        assertThat(eventsFor(EventTopics.PAGAMENTOS_CONFIRMADOS, paymentId)).hasSize(1);
        assertThat(paymentService.getTickets(paymentId)).isEmpty();

        ticketIssuanceService.issue(paymentId);

        List<TicketResponse> tickets = paymentService.getTickets(paymentId);
        assertThat(tickets).extracting(TicketResponse::operator).containsExactly("TUB", "CP");
        assertThat(tickets).allMatch(ticket -> ticket.status().equals("VALIDO"));
        assertThat(eventsFor(EventTopics.BILHETES_EMITIDOS, paymentId)).hasSize(1);

        // A mesma mensagem pode chegar duas vezes: não se emitem bilhetes a dobrar.
        ticketIssuanceService.issue(paymentId);
        assertThat(paymentService.getTickets(paymentId)).hasSize(2);
        assertThat(eventsFor(EventTopics.BILHETES_EMITIDOS, paymentId)).hasSize(1);

        PaymentResponse payment = paymentService.getPayment(paymentId);
        assertThat(payment.operatorShares())
                .extracting(PaymentDtos.OperatorShare::operator, share -> share.amount().stripTrailingZeros())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("TUB", new BigDecimal("1.75")),
                        org.assertj.core.groups.Tuple.tuple("CP", new BigDecimal("3.1")));
    }

    @Test
    void operatorFailureIsCompensatedWithRefund() {
        operators.setFailing("CP", true);
        String paymentId = payForTubAndCp();

        ticketIssuanceService.issue(paymentId);

        assertThat(paymentService.getTickets(paymentId)).isEmpty();
        assertThat(eventsFor(EventTopics.EMISSAO_FALHADA, paymentId)).hasSize(1);
        assertThat(eventsFor(EventTopics.BILHETES_EMITIDOS, paymentId)).isEmpty();

        PaymentResponse refunded = paymentService.compensate(paymentId, "O operador CP não respondeu.");

        assertThat(refunded.status()).isEqualTo("PAGAMENTO_REEMBOLSADO");
        assertThat(refunded.refundedAt()).isNotNull();
        assertThat(reservationService.getReservation(refunded.reservationId()).status()).isEqualTo("CANCELADA");
        assertThat(eventsFor(EventTopics.COMPRAS_ANULADAS, paymentId)).hasSize(1);

        // Compensar outra vez não muda nada.
        paymentService.compensate(paymentId, "repetido");
        assertThat(eventsFor(EventTopics.COMPRAS_ANULADAS, paymentId)).hasSize(1);
    }

    private String payForTubAndCp() {
        Long reservationId = reservationService.createReservation(new CreateReservationRequest(
                1L, "Braga", "Viana do Castelo", null,
                List.of(
                        new NewLeg("TUB", "Braga", "Braga", new BigDecimal("1.75"), "Autocarro TUB", null),
                        new NewLeg("CP", "Braga", "Viana do Castelo", new BigDecimal("3.10"), "Comboio CP", null)),
                true)).id();

        PaymentResponse created = paymentService.createPayment(
                new PaymentRequest(reservationId, "MB_WAY", "912345678", null));
        assertThat(created.status()).isEqualTo("PEDIDO_RECEBIDO");

        PaymentResponse confirmed = paymentService.confirmPayment(created.paymentId());
        assertThat(confirmed.status()).isEqualTo("PAGAMENTO_CONFIRMADO");
        return created.paymentId();
    }

    private List<OutboxEvent> eventsFor(String topic, String paymentId) {
        return outboxEvents.findAll().stream()
                .filter(event -> event.getTopic().equals(topic))
                .filter(event -> event.getPayload().contains(paymentId))
                .toList();
    }
}
