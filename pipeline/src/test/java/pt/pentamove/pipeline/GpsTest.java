package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Recolha de GPS: variáveis de ambiente, relógio simulado e validação das posições. */
class GpsTest {
    @Test
    void recolhaVaziaMantemCoberturaERelogio() {
        var instant = LocalDateTime.parse("2026-12-13T08:30");
        var snapshot = GpsPositions.fromSimulator("""
                {"operatorIds":["tub"],"operators":1,"vehicles":[]}
                """, instant).snapshot(5000);
        assertTrue(snapshot.get("vehicles").isEmpty());
        assertEquals("tub", snapshot.get("operatorIds").get(0).asText());
        assertEquals(instant.toString(), snapshot.get("simulatedAt").asText());
        assertTrue(Instant.parse(snapshot.get("collectedAt").asText()).isAfter(Instant.EPOCH));
    }

    @Test
    void variaveis_vazias_usam_os_valores_por_omissao() {
        GpsConfig c = GpsConfig.of(null, "", null, null, null);
        assertEquals("http://localhost:18081", c.simulatorUrl());
        assertEquals(GpsConfig.Mode.LIVE, c.mode());
        assertEquals(5000, c.intervalMs());
        assertEquals(10, c.speed());
    }

    @Test
    void variaveis_do_leandro_sao_lidas() {
        GpsConfig c = GpsConfig.of("http://gps-simulator:8000/", "demo", "2000", "2026-12-04T08:30:00", "10");
        assertEquals("http://gps-simulator:8000", c.simulatorUrl());
        assertEquals(GpsConfig.Mode.DEMO, c.mode());
        assertEquals(LocalDateTime.of(2026, 12, 4, 8, 30), c.start());
    }

    @Test
    void valores_invalidos_sao_recusados_com_mensagem_clara() {
        assertThrows(IllegalArgumentException.class, () -> GpsConfig.of(null, "rapido", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> GpsConfig.of(null, "demo", null, "04/12/2026", null));
        assertThrows(IllegalArgumentException.class, () -> GpsConfig.of(null, "demo", "100", null, null));
        assertThrows(IllegalArgumentException.class, () -> GpsConfig.of(null, "demo", null, null, "0"));
    }

    @Test
    void na_demonstracao_o_relogio_anda_mais_depressa() {
        GpsConfig c = GpsConfig.of(null, "demo", null, "2026-12-04T08:30:00", "10");
        Instant start = Instant.parse("2026-12-09T15:00:00Z");
        SimulatedClock clock = new SimulatedClock(c, start);
        assertEquals(LocalDateTime.of(2026, 12, 4, 8, 30), clock.at(start));
        // 1 minuto real = 10 minutos simulados
        assertEquals(LocalDateTime.of(2026, 12, 4, 8, 40), clock.at(start.plusSeconds(60)));
    }

    @Test
    void em_live_o_relogio_e_a_hora_de_portugal() {
        SimulatedClock clock = new SimulatedClock(GpsConfig.of(null, "live", null, null, null), Instant.now());
        assertEquals(LocalDateTime.of(2026, 12, 9, 15, 0), clock.at(Instant.parse("2026-12-09T15:00:00Z")));
    }

    @Test
    void posicoes_validas_seguem_fora_da_regiao_sao_filtradas_e_avariadas_rejeitadas() {
        String response = """
                {"simulation": true, "vehicles": [
                  {"operator_id":"tub","operator":"TUB","vehicle_id":"tub-20261204-7_1","trip_id":"7_1",
                   "route":"7","route_key":"tub:7","headsign":"Gualtar","lat":41.5503,"lon":-8.4201,
                   "bearing":90.0,"speed_mps":5.0},
                  {"operator_id":"cp","operator":"CP","vehicle_id":"cp-20261204-R1","route":"Minho",
                   "lat":41.6952,"lon":-8.8314,"speed_mps":20.0,"vehicle_type":"train"},
                  {"operator_id":"tub","vehicle_id":"tub-x","lat":38.72,"lon":-9.14},
                  {"operator_id":"tub","vehicle_id":"","lat":41.55,"lon":-8.42},
                  {"operator_id":"tub","vehicle_id":"tub-y","lat":"abc","lon":-8.42}
                ]}""";
        GpsPositions.Batch batch = GpsPositions.fromSimulator(response, LocalDateTime.of(2026, 12, 4, 8, 30));

        assertEquals(2, batch.positions().size());
        ObjectNode bus = batch.positions().get(0);
        assertEquals("tub-20261204-7_1", bus.path("vehicleId").asText());
        assertEquals("bus", bus.path("vehicleType").asText());
        assertEquals(18.0, bus.path("speedKmh").asDouble());
        assertEquals("2026-12-04T08:30", bus.path("simulatedAt").asText());
        assertEquals("train", batch.positions().get(1).path("vehicleType").asText());

        // comboio em Lisboa: não é erro, só fica de fora
        assertEquals(1, batch.outsideRegion());
        assertEquals(2, batch.rejected().size());
        assertEquals("CAMPO_OBRIGATORIO_EM_FALTA", batch.rejected().get(0).path("reasonCode").asText());
        assertEquals("COORDENADAS_INVALIDAS", batch.rejected().get(1).path("reasonCode").asText());
        assertTrue(batch.rejected().get(0).has("original"));
    }

    @Test
    void resposta_sem_lista_de_veiculos_e_erro() {
        assertThrows(IllegalArgumentException.class,
                () -> GpsPositions.fromSimulator("{\"status\":\"ok\"}", LocalDateTime.now()));
    }
}
