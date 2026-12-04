package pt.pentamove.backend.reservation;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.pentamove.backend.common.BusinessRuleException;
import pt.pentamove.backend.common.NotFoundException;
import pt.pentamove.backend.operator.Operator;
import pt.pentamove.backend.operator.OperatorRepository;
import pt.pentamove.backend.passenger.Passenger;
import pt.pentamove.backend.passenger.PassengerRepository;
import pt.pentamove.backend.reservation.ReservationDtos.CreateReservationRequest;
import pt.pentamove.backend.reservation.ReservationDtos.NewLeg;
import pt.pentamove.backend.reservation.ReservationDtos.ReservationResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class ReservationService {

    /** Os dias contam-se na hora de Portugal (um "dia" de viagem vai das 00:00 às 24:00 em Lisboa). */
    private static final ZoneId LOCAL_ZONE = ZoneId.of("Europe/Lisbon");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");

    private final ReservationRepository reservations;
    private final PassengerRepository passengers;
    private final OperatorRepository operators;

    public ReservationService(ReservationRepository reservations,
                              PassengerRepository passengers,
                              OperatorRepository operators) {
        this.reservations = reservations;
        this.passengers = passengers;
        this.operators = operators;
    }

    /**
     * Cria uma reserva nova (estado PENDENTE) com o percurso escolhido na pesquisa (UC 4.1).
     * Assim o passageiro pode marcar várias viagens: outro dia, ou o regresso no mesmo dia.
     */
    @Transactional
    public ReservationResponse createReservation(CreateReservationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Pedido de reserva vazio.");
        }
        if (request.passengerId() == null) {
            throw new IllegalArgumentException("O passageiro é obrigatório.");
        }
        if (isBlank(request.origin()) || isBlank(request.destination())) {
            throw new IllegalArgumentException("Indica a origem e o destino.");
        }
        if (request.origin().trim().equalsIgnoreCase(request.destination().trim())) {
            throw new IllegalArgumentException("A origem e o destino têm de ser diferentes.");
        }
        if (request.legs() == null || request.legs().isEmpty()) {
            throw new IllegalArgumentException("O percurso tem de ter pelo menos um troço.");
        }

        Passenger passenger = passengers.findById(request.passengerId())
                .orElseThrow(() -> new NotFoundException("Passageiro não encontrado."));

        // Regra de negócio: o bilhete é pessoal (o validador verifica o titular), por isso comprar outra vez
        // o mesmo percurso no mesmo dia é quase sempre um engano. Avisa-se (mesmo que a hora seja outra),
        // mas o passageiro pode confirmar (allowDuplicate). O regresso (origem e destino trocados) não conta.
        if (!Boolean.TRUE.equals(request.allowDuplicate()) && request.departureAt() != null) {
            ZonedDateTime dayStart = request.departureAt().atZone(LOCAL_ZONE).toLocalDate().atStartOfDay(LOCAL_ZONE);
            Instant from = dayStart.toInstant();
            Instant to = dayStart.plusDays(1).toInstant();
            reservations
                    .findFirstByPassengerIdAndOriginIgnoreCaseAndDestinationIgnoreCaseAndStatusAndDepartureAtGreaterThanEqualAndDepartureAtLessThanOrderByDepartureAtAsc(
                            passenger.getId(), request.origin().trim(), request.destination().trim(),
                            ReservationStatus.PAGA, from, to)
                    .ifPresent(existing -> {
                        throw new BusinessRuleException("VIAGEM_DUPLICADA",
                                "Já tens uma viagem " + existing.getOrigin() + " → " + existing.getDestination()
                                        + " neste dia, com partida às "
                                        + existing.getDepartureAt().atZone(LOCAL_ZONE).format(HOUR) + ".");
                    });
        }

        Reservation reservation = new Reservation(
                passenger, request.origin().trim(), request.destination().trim(), request.departureAt());

        int seq = 1;
        for (NewLeg leg : request.legs()) {
            if (leg == null || isBlank(leg.operator()) || isBlank(leg.origin()) || isBlank(leg.destination())) {
                throw new IllegalArgumentException("Há um troço do percurso com dados em falta.");
            }
            if (leg.price() == null || leg.price().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Há um troço do percurso com um preço inválido.");
            }
            Operator operator = operators.findById(leg.operator().trim().toUpperCase())
                    .orElseThrow(() -> new IllegalArgumentException("Operador desconhecido: " + leg.operator()));
            if (!operator.isActive()) {
                throw new IllegalStateException("O operador " + operator.getName() + " está indisponível.");
            }
            reservation.addSegment(new ReservationSegment(
                    seq++, operator, leg.origin().trim(), leg.destination().trim(),
                    leg.price(), leg.name(), leg.description()));
        }

        return ReservationResponse.from(reservations.save(reservation));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @Transactional(readOnly = true)
    public ReservationResponse getReservation(Long id) {
        return ReservationResponse.from(findReservation(id));
    }

    @Transactional(readOnly = true)
    public List<ReservationResponse> getPassengerReservations(Long passengerId) {
        return reservations.findByPassengerIdOrderByCreatedAtDesc(passengerId).stream()
                .map(ReservationResponse::from)
                .toList();
    }

    /** Usado por outros serviços (ex.: pagamentos) dentro da mesma transação. */
    public Reservation findReservation(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("A reserva é obrigatória.");
        }
        return reservations.findById(id)
                .orElseThrow(() -> new NotFoundException("Reserva não encontrada."));
    }
}
