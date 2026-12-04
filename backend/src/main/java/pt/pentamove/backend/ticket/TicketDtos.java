package pt.pentamove.backend.ticket;

import pt.pentamove.backend.reservation.Reservation;

import java.math.BigDecimal;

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
            String issuedAt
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
                    ticket.getIssuedAt().toString()
            );
        }
    }
}
