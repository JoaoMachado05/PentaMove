package pt.pentamove.backend.ticket;

import pt.pentamove.backend.reservation.Reservation;

import java.math.BigDecimal;
import java.util.List;

/** Respostas da API de bilhetes (página "Bilhetes e viagens"). */
public final class TicketDtos {

    private TicketDtos() {
    }

    public record PassengerTicket(
            String ticketId,
            Long reservationId,
            String reservationOrigin,
            String reservationDestination,
            String reservationStatus,
            BigDecimal reservationTotal,
            String departureAt,
            int seq,
            String operator,
            String operatorName,
            String transport,
            String origin,
            String destination,
            BigDecimal amount,
            String currency,
            String qrCode,
            String status,
            String issuedAt,
            String usedAt
    ) {
        static PassengerTicket from(Ticket ticket) {
            Reservation reservation = ticket.getPayment().getReservation();
            return new PassengerTicket(
                    ticket.getId(),
                    reservation.getId(),
                    reservation.getOrigin(),
                    reservation.getDestination(),
                    reservation.getStatus().name(),
                    reservation.getTotal(),
                    reservation.getDepartureAt() == null ? null : reservation.getDepartureAt().toString(),
                    ticket.getSegment().getSeq(),
                    ticket.getOperator().getCode(),
                    ticket.getOperator().getName(),
                    ticket.getOperator().getTransport(),
                    ticket.getOrigin(),
                    ticket.getDestination(),
                    ticket.getAmount(),
                    ticket.getCurrency(),
                    ticket.getQrCode(),
                    ticket.getStatus().name(),
                    ticket.getIssuedAt().toString(),
                    ticket.getUsedAt() == null ? null : ticket.getUsedAt().toString()
            );
        }
    }

    /** Resposta ao cancelamento de uma viagem: a devolução do dinheiro é simulada. */
    public record CancellationResponse(
            Long reservationId,
            String reservationStatus,
            BigDecimal refundedAmount,
            String currency,
            List<PassengerTicket> tickets
    ) {
    }
}
