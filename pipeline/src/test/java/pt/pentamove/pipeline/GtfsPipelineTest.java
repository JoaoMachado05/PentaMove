package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ingestão GTFS sem Kafka: CSV, Validação, Normalização, Extração e Publicação com os feeds de samples/. */
class GtfsPipelineTest {

    @TempDir
    Path tmp;

    static Map<String, String> row(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void csv_le_aspas_virgulas_e_bom() {
        GtfsCsv csv = new GtfsCsv(new BufferedReader(new StringReader("﻿stop_id,stop_name\n1,\"Braga, Centro\"\n\n2,\"Diz \"\"olá\"\"\"\n")));
        assertEquals(List.of("stop_id", "stop_name"), csv.next());
        assertEquals(List.of("1", "Braga, Centro"), csv.next());
        assertEquals(List.of("2", "Diz \"olá\""), csv.next());
        assertEquals(4, csv.line());
        assertEquals("1,\"Braga, Centro\"", GtfsCsv.format(List.of("1", "Braga, Centro")));
    }

    @Test
    void nome_do_feed_tem_a_fonte_do_motor_de_rotas() {
        FeedName f = FeedName.parse("TUB_BRAGA-2026-12-09.zip");
        assertEquals("TUB_BRAGA", f.source());
        assertEquals("TUB_BRAGA-2026-12-09", f.feedId());
        assertEquals("CAV_L1", FeedName.parse("CAV_L1-2026-12-09.zip").source());
        assertThrows(IllegalArgumentException.class, () -> FeedName.parse("feed-sem-nome.zip"));
    }

    @Test
    void validacao_aceita_o_que_tem_conserto_e_recusa_o_que_nao_tem() {
        assertTrue(Validator.validate("stop_times.txt", row("trip_id", "T", "stop_id", "S", "stop_sequence", "1",
                "arrival_time", "6:50:00", "departure_time", "6:50:00", "timepoint", "1.0")).isEmpty());
        assertEquals("HORA_INVALIDA", Validator.validate("stop_times.txt", row("trip_id", "T", "stop_id", "S",
                "stop_sequence", "1", "arrival_time", "25:61:00")).orElseThrow().reasonCode());
        assertEquals("COORDENADAS_FORA_DA_REGIAO", Validator.validate("stops.txt", row("stop_id", "M",
                "stop_name", "Madrid", "stop_lat", "40.4", "stop_lon", "-3.69")).orElseThrow().reasonCode());
        assertTrue(Validator.validate("stops.txt", row("stop_id", "L", "stop_name", "Lisboa",
                "stop_lat", "38,72", "stop_lon", "-9,14")).isEmpty(), "Lisboa está em Portugal (comboios da CP)");
        assertEquals("CAMPO_OBRIGATORIO_EM_FALTA", Validator.validate("stops.txt", row("stop_id", "X",
                "stop_name", "", "stop_lat", "41.5", "stop_lon", "-8.4")).orElseThrow().reasonCode());
        assertEquals("FORMATO_INVALIDO", Validator.validate("frequencies.txt", row("trip_id", "T",
                "start_time", "06:00:00", "end_time", "09:00:00", "headway_secs", "0")).orElseThrow().reasonCode());
    }

    @Test
    void normalizacao_corrige_formatos_e_conta_as_correcoes() {
        List<String> header = List.of("trip_id", "arrival_time", "departure_time", "stop_id", "stop_sequence", "timepoint");
        List<String> values = new ArrayList<>(List.of("T", "6:50:00", "7:05", "S", "1", "1.0"));
        Map<String, Integer> fixes = new HashMap<>();
        Normalizer.normalize("stop_times.txt", header, values, null, fixes);
        assertEquals(List.of("T", "06:50:00", "07:05:00", "S", "1", "1"), values);
        assertEquals(2, fixes.get("HORA_NORMALIZADA"));
        assertEquals(1, fixes.get("INTEIRO_NORMALIZADO"));

        List<String> route = new ArrayList<>(List.of("D1", ""));
        Normalizer.normalize("routes.txt", List.of("route_id", "agency_id"), route, "DEMO", fixes);
        assertEquals("DEMO", route.get(1));
    }

    /** Corre o feed pelos filters, como fariam as rotas Camel, e devolve o resultado da Publicação. */
    private FeedPublisher.Result run(FeedPublisher publisher, String sample, List<ObjectNode> rejections) {
        Path zip = Path.of("samples", sample);
        FeedName name = FeedName.parse(sample);
        ObjectNode raw = Messages.envelope(name.feedId(), name.source());
        raw.put("feedDate", name.feedDate().toString());
        raw.put("zipPath", zip.toAbsolutePath().toString());
        raw.put("sha256", "teste");
        try (Extractor extractor = new Extractor(raw)) {
            while (extractor.hasNext()) {
                ObjectNode msg = extractor.next();
                if ("FEED_END".equals(msg.path("type").asText())) {
                    FeedPublisher.Result r = publisher.finish(msg);
                    rejections.addAll(r.rejections());
                    return r;
                }
                Batches.Validated v = Batches.validate(msg, "validacao-gtfs", Topics.EXTRACTED);
                rejections.addAll(v.rejections());
                publisher.receive(Batches.normalize(v.batch()));
            }
        }
        throw new AssertionError("Sem FEED_END");
    }

    @Test
    void feed_com_defeitos_que_tem_conserto_e_publicado_corrigido() throws Exception {
        FeedPublisher publisher = new FeedPublisher(tmp.resolve("staging"), tmp.resolve("otp"));
        List<ObjectNode> rejections = new ArrayList<>();
        FeedPublisher.Result r = run(publisher, "DEMO-2026-12-05.zip", rejections);

        assertEquals(FeedPublisher.Status.ACTIVE, r.status());
        assertEquals(14, r.records());
        assertTrue(rejections.isEmpty());
        assertEquals(6, r.corrections().get("HORA_NORMALIZADA"));
        assertEquals(1, r.corrections().get("AGENCIA_PREENCHIDA"));
        assertEquals("gtfs_DEMO.zip", r.publishedFile());

        try (ZipFile published = new ZipFile(tmp.resolve("otp/gtfs_DEMO.zip").toFile())) {
            String stopTimes = new String(published.getInputStream(published.getEntry("stop_times.txt")).readAllBytes());
            assertTrue(stopTimes.contains("D1-1,06:50:00,06:50:00,BRG-EST,1,1"));
            String routes = new String(published.getInputStream(published.getEntry("routes.txt")).readAllBytes());
            assertTrue(routes.startsWith("route_id,route_short_name,route_long_name,route_type,route_color,agency_id"));
        }
        assertTrue(Files.readString(tmp.resolve("otp/manifesto-gtfs.json")).contains("\"feedId\" : \"DEMO\""));
        assertFalse(Files.exists(tmp.resolve("staging/DEMO-2026-12-05")), "o staging é apagado no fim");
    }

    @Test
    void feed_com_mais_de_5_por_cento_de_erros_e_recusado_e_o_anterior_fica() throws Exception {
        FeedPublisher publisher = new FeedPublisher(tmp.resolve("staging"), tmp.resolve("otp"));
        run(publisher, "DEMO-2026-12-05.zip", new ArrayList<>());
        byte[] before = Files.readAllBytes(tmp.resolve("otp/gtfs_DEMO.zip"));

        List<ObjectNode> rejections = new ArrayList<>();
        FeedPublisher.Result r = run(publisher, "DEMO-2026-12-06.zip", rejections);

        assertEquals(FeedPublisher.Status.REJECTED, r.status());
        assertEquals("MAIS_DE_5_POR_CENTO_INVALIDOS", r.reasonCode());
        List<String> codes = rejections.stream().map(x -> x.path("reasonCode").asText()).toList();
        assertTrue(codes.contains("COORDENADAS_FORA_DA_REGIAO"));
        assertTrue(codes.contains("HORA_INVALIDA"));
        assertTrue(codes.contains("REFERENCIA_INEXISTENTE"));
        assertTrue(java.util.Arrays.equals(before, Files.readAllBytes(tmp.resolve("otp/gtfs_DEMO.zip"))),
                "o ZIP publicado antes não muda");
    }

    @Test
    void feed_sem_ficheiro_obrigatorio_e_recusado_logo_na_extracao() throws Exception {
        Path zip = tmp.resolve("X-2026-12-09.zip");
        try (var out = new java.util.zip.ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new java.util.zip.ZipEntry("agency.txt"));
            out.write("agency_name,agency_url,agency_timezone\nX,https://x.pt,Europe/Lisbon\n".getBytes());
            out.closeEntry();
        }
        ObjectNode raw = Messages.envelope("X-2026-12-09", "X");
        raw.put("zipPath", zip.toString());
        PipelineException e = assertThrows(PipelineException.class, () -> new Extractor(raw));
        assertEquals("FICHEIRO_EM_FALTA", e.reasonCode());
    }
}
