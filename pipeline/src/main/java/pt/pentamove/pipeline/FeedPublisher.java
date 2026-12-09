package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Data sink "Publicação no Motor de Rotas" (rota publicacao-gtfs), sem Camel.
 * Junta os lotes normalizados de cada feed numa pasta à parte (staging). Quando chega o FEED_END:
 *  1. confirma que chegaram todos os registos (contagens do FEED_END)  -> senão FEED_INCOMPLETO;
 *  2. verifica as referências entre ficheiros (viagens sem linha, horários sem paragem, ...) e retira as órfãs;
 *  3. se mais de 5 % dos registos ficaram de fora                       -> MAIS_DE_5_POR_CENTO_INVALIDOS;
 *  4. monta o ZIP final (ficheiros validados + os que seguem intactos) e troca-o de uma vez (move atómico)
 *     na pasta do motor de rotas, atualizando manifesto-gtfs.json e build-config.json.
 * Se o feed for recusado, o ZIP anterior fica como estava: o motor continua a funcionar com o feed antigo.
 */
public final class FeedPublisher {

    public static final double MAX_INVALID_RATIO = 0.05;
    static final int MAX_REFERENCE_REJECTIONS = 50;

    public enum Status { ACTIVE, REJECTED, INCOMPLETE }

    /** Resultado de um feed. rejections: registos retirados na verificação de referências (no máximo 50 + resumo). */
    public record Result(String feedId, String source, Status status, String reasonCode, String message,
                         int records, int invalid, int corrected, Map<String, Integer> corrections,
                         String publishedFile, List<ObjectNode> rejections) {
    }

    private static final class FeedState {
        final Instant startedAt = Instant.now();
        final Map<String, List<String>> headers = new LinkedHashMap<>();
        final Map<String, Integer> valid = new LinkedHashMap<>();
        final Map<String, Integer> invalid = new LinkedHashMap<>();
        final Map<String, Integer> corrections = new LinkedHashMap<>();
        String source;
    }

    private final Path stagingDir;
    private final Path otpDataDir;
    private final Map<String, FeedState> feeds = new ConcurrentHashMap<>();

    public FeedPublisher(Path stagingDir, Path otpDataDir) {
        this.stagingDir = stagingDir;
        this.otpDataDir = otpDataDir;
    }

    /** Guarda um lote normalizado no staging do seu feed. */
    public void receive(ObjectNode batch) {
        String feedId = batch.path("feedId").asText();
        String file = batch.path("file").asText();
        FeedState state = feeds.computeIfAbsent(feedId, id -> {
            deleteRecursively(stagingDir.resolve(id)); // restos de uma tentativa anterior
            return new FeedState();
        });
        state.source = batch.path("source").asText();
        List<String> header = Batches.header(batch);
        boolean first = !state.headers.containsKey(file);
        List<String> fileHeader = state.headers.computeIfAbsent(file, f -> header);
        try {
            Path dir = Files.createDirectories(stagingDir.resolve(feedId));
            try (BufferedWriter out = Files.newBufferedWriter(dir.resolve(file), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                if (first) {
                    out.write(GtfsCsv.format(fileHeader));
                    out.write('\n');
                }
                for (JsonNode row : batch.path("rows")) {
                    List<String> values = new ArrayList<>(fileHeader.size());
                    for (String column : fileHeader) {
                        int idx = header.indexOf(column);
                        values.add(idx >= 0 ? row.path(idx).asText("") : "");
                    }
                    out.write(GtfsCsv.format(values));
                    out.write('\n');
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        state.valid.merge(file, batch.path("rows").size(), Integer::sum);
        state.invalid.merge(file, batch.path("invalid").asInt(0), Integer::sum);
        batch.path("corrections").fields().forEachRemaining(c -> state.corrections.merge(c.getKey(), c.getValue().asInt(), Integer::sum));
    }

    /** Fecha o feed (FEED_END): verifica, monta e publica, ou recusa. */
    public Result finish(ObjectNode end) {
        String feedId = end.path("feedId").asText();
        String source = end.path("source").asText();
        FeedState state = feeds.remove(feedId);
        if (state == null) state = new FeedState();
        Path dir = stagingDir.resolve(feedId);
        try {
            int records = 0;
            int invalid = 0;
            // 1. chegaram todos os registos?
            for (var count : iterable(end.path("counts"))) {
                String file = count.getKey();
                int expected = count.getValue().asInt();
                int got = state.valid.getOrDefault(file, 0) + state.invalid.getOrDefault(file, 0);
                if (got != expected) {
                    return result(feedId, source, Status.INCOMPLETE, "FEED_INCOMPLETO",
                            file + ": chegaram " + got + " de " + expected + " registos", state, 0, 0, null, List.of());
                }
                records += expected;
                invalid += state.invalid.getOrDefault(file, 0);
            }
            if (records == 0) {
                return result(feedId, source, Status.REJECTED, "FEED_VAZIO", "O feed não tem registos", state, 0, 0, null, List.of());
            }

            // 2. referências entre ficheiros
            List<ObjectNode> rejections = new ArrayList<>();
            int orphans = checkReferences(feedId, source, dir, rejections);
            int out = invalid + orphans;

            // 3. regra dos 5 %
            if (out > records * MAX_INVALID_RATIO) {
                return result(feedId, source, Status.REJECTED, "MAIS_DE_5_POR_CENTO_INVALIDOS",
                        String.format("%d de %d registos inválidos ou órfãos (%.1f %%, máximo 5 %%). O motor continua com o feed anterior.",
                                out, records, 100.0 * out / records), state, records, out, null, rejections);
            }

            // 4. montar e publicar
            String published = publish(source, dir, Path.of(end.path("zipPath").asText()), end.path("passThrough"));
            return result(feedId, source, Status.ACTIVE, null,
                    String.format("Publicado em %s: %d registos, %d retirados, %d correções. Reconstruir o grafo do OTP2 para usar.",
                            published, records, out, state.corrections.values().stream().mapToInt(Integer::intValue).sum()),
                    state, records, out, published, rejections);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteRecursively(dir);
        }
    }

    /** Feeds a meio há mais do que {@code maxAge}: são abandonados (o chamador regista FEED_INCOMPLETO). */
    public List<String> expire(Duration maxAge) {
        Instant limit = Instant.now().minus(maxAge);
        List<String> expired = new ArrayList<>();
        feeds.forEach((id, state) -> {
            if (state.startedAt.isBefore(limit)) expired.add(id);
        });
        expired.forEach(id -> {
            feeds.remove(id);
            deleteRecursively(stagingDir.resolve(id));
        });
        return expired;
    }

    private Result result(String feedId, String source, Status status, String code, String message, FeedState state,
                          int records, int invalid, String published, List<ObjectNode> rejections) {
        int corrected = state.corrections.values().stream().mapToInt(Integer::intValue).sum();
        return new Result(feedId, source, status, code, message, records, invalid, corrected,
                Map.copyOf(state.corrections), published, rejections);
    }

    // ---------------------------------------------------------------- referências

    private int checkReferences(String feedId, String source, Path dir, List<ObjectNode> rejections) throws IOException {
        Set<String> stops = ids(dir, "stops.txt", "stop_id");
        Set<String> routes = ids(dir, "routes.txt", "route_id");
        Set<String> services = ids(dir, "calendar.txt", "service_id");
        services.addAll(ids(dir, "calendar_dates.txt", "service_id"));

        int[] orphans = {0};
        Set<String> trips = new HashSet<>();
        filter(dir, "trips.txt", r -> {
            String problem = !routes.contains(r.get("route_id")) ? "linha " + r.get("route_id") + " não existe"
                    : !services.contains(r.get("service_id")) ? "calendário " + r.get("service_id") + " não existe" : null;
            if (problem == null) {
                trips.add(r.get("trip_id"));
                return true;
            }
            reject(feedId, source, "trips.txt", r, problem, rejections, orphans);
            return false;
        });
        filter(dir, "stop_times.txt", r -> {
            String problem = !trips.contains(r.get("trip_id")) ? "viagem " + r.get("trip_id") + " não existe"
                    : !stops.contains(r.get("stop_id")) ? "paragem " + r.get("stop_id") + " não existe" : null;
            if (problem == null) return true;
            reject(feedId, source, "stop_times.txt", r, problem, rejections, orphans);
            return false;
        });
        filter(dir, "frequencies.txt", r -> {
            if (trips.contains(r.get("trip_id"))) return true;
            reject(feedId, source, "frequencies.txt", r, "viagem " + r.get("trip_id") + " não existe", rejections, orphans);
            return false;
        });
        if (orphans[0] > MAX_REFERENCE_REJECTIONS) {
            rejections.add(Messages.rejection(feedId, source, "publicacao-gtfs", Topics.NORMALIZED, null, 0, null, null,
                    "REFERENCIA_INEXISTENTE", "No total, " + orphans[0] + " registos referem dados que não existem (só os primeiros "
                            + MAX_REFERENCE_REJECTIONS + " ficaram registados um a um)"));
        }
        return orphans[0];
    }

    private static void reject(String feedId, String source, String file, Map<String, String> r, String problem,
                               List<ObjectNode> rejections, int[] orphans) {
        if (++orphans[0] <= MAX_REFERENCE_REJECTIONS) {
            rejections.add(Messages.rejection(feedId, source, "publicacao-gtfs", Topics.NORMALIZED, file, 0,
                    Batches.recordId(file, r), r, "REFERENCIA_INEXISTENTE", "Registo retirado: " + problem));
        }
    }

    private static Set<String> ids(Path dir, String file, String column) throws IOException {
        Set<String> ids = new HashSet<>();
        Path path = dir.resolve(file);
        if (!Files.exists(path)) return ids;
        try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            GtfsCsv csv = new GtfsCsv(in);
            List<String> header = csv.next();
            int idx = header == null ? -1 : header.indexOf(column);
            List<String> row;
            while (idx >= 0 && (row = csv.next()) != null) {
                if (idx < row.size()) ids.add(row.get(idx));
            }
        }
        return ids;
    }

    /** Reescreve o ficheiro só com as linhas que passam no teste (se nenhuma sai, fica igual). */
    private static void filter(Path dir, String file, Predicate<Map<String, String>> keep) throws IOException {
        Path path = dir.resolve(file);
        if (!Files.exists(path)) return;
        Path tmp = dir.resolve(file + ".tmp");
        int dropped = 0;
        try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8);
             BufferedWriter out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            GtfsCsv csv = new GtfsCsv(in);
            List<String> header = csv.next();
            if (header == null) return;
            out.write(GtfsCsv.format(header));
            out.write('\n');
            List<String> row;
            while ((row = csv.next()) != null) {
                Map<String, String> record = new LinkedHashMap<>();
                for (int c = 0; c < header.size(); c++) record.put(header.get(c), c < row.size() ? row.get(c) : "");
                if (keep.test(record)) {
                    out.write(GtfsCsv.format(row));
                    out.write('\n');
                } else {
                    dropped++;
                }
            }
        }
        if (dropped > 0) Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        else Files.deleteIfExists(tmp);
    }

    // ---------------------------------------------------------------- publicação

    private String publish(String source, Path dir, Path rawZip, JsonNode passThrough) throws IOException {
        Files.createDirectories(otpDataDir);
        String target = targetName(source);
        Path tmp = otpDataDir.resolve("." + target + ".a-publicar");
        try (OutputStream os = Files.newOutputStream(tmp); ZipOutputStream zip = new ZipOutputStream(os)) {
            for (GtfsFiles.Spec spec : GtfsFiles.PROCESSED) {
                Path staged = dir.resolve(spec.file());
                if (!Files.exists(staged)) continue;
                zip.putNextEntry(new ZipEntry(spec.file()));
                Files.copy(staged, zip);
                zip.closeEntry();
            }
            if (passThrough.size() > 0) {
                try (ZipFile raw = new ZipFile(rawZip.toFile(), StandardCharsets.UTF_8)) {
                    for (JsonNode name : passThrough) {
                        ZipEntry entry = raw.stream()
                                .filter(e -> !e.isDirectory() && Extractor.baseName(e.getName()).equals(name.asText()))
                                .findFirst().orElse(null);
                        if (entry == null) continue;
                        zip.putNextEntry(new ZipEntry(name.asText()));
                        try (InputStream in = raw.getInputStream(entry)) {
                            in.transferTo(zip);
                        }
                        zip.closeEntry();
                    }
                }
            }
        }
        Path finalPath = otpDataDir.resolve(target);
        try {
            Files.move(tmp, finalPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, finalPath, StandardCopyOption.REPLACE_EXISTING);
        }
        updateManifest(source, target, finalPath);
        updateBuildConfig(source, target);
        return target;
    }

    /** O nome que o motor de rotas já usa para esta fonte (manifesto-gtfs.json ou build-config.json), ou gtfs_FONTE.zip. */
    String targetName(String source) throws IOException {
        for (Path candidate : List.of(otpDataDir.resolve("manifesto-gtfs.json"), otpDataDir.resolve("../manifesto-gtfs.json"))) {
            if (!Files.exists(candidate)) continue;
            for (JsonNode feed : Messages.JSON.readTree(candidate.toFile())) {
                if (source.equals(feed.path("feedId").asText())) return feed.path("filename").asText();
            }
        }
        Path build = otpDataDir.resolve("build-config.json");
        if (Files.exists(build)) {
            for (JsonNode feed : Messages.JSON.readTree(build.toFile()).path("transitFeeds")) {
                if (source.equals(feed.path("feedId").asText())) return feed.path("source").asText();
            }
        }
        return "gtfs_" + source + ".zip";
    }

    private void updateManifest(String source, String target, Path zip) throws IOException {
        Path manifest = Files.exists(otpDataDir.resolve("../manifesto-gtfs.json"))
                ? otpDataDir.resolve("../manifesto-gtfs.json") : otpDataDir.resolve("manifesto-gtfs.json");
        ArrayNode feeds = Files.exists(manifest) ? (ArrayNode) Messages.JSON.readTree(manifest.toFile()) : Messages.JSON.createArrayNode();
        ObjectNode entry = null;
        for (JsonNode f : feeds) {
            if (source.equals(f.path("feedId").asText())) entry = (ObjectNode) f;
        }
        if (entry == null) entry = feeds.addObject();
        entry.put("feedId", source);
        entry.put("filename", target);
        entry.put("bytes", Files.size(zip));
        entry.put("sha256", sha256(zip));
        entry.put("publishedBy", "pipeline PentaMove");
        entry.put("publishedAt", Instant.now().toString());
        Messages.JSON.writerWithDefaultPrettyPrinter().writeValue(manifest.toFile(), feeds);
    }

    private void updateBuildConfig(String source, String target) throws IOException {
        Path build = otpDataDir.resolve("build-config.json");
        if (!Files.exists(build)) return; // pasta de saída à parte: só o ZIP e o manifesto
        ObjectNode config = (ObjectNode) Messages.JSON.readTree(build.toFile());
        ArrayNode transit = config.has("transitFeeds") ? (ArrayNode) config.get("transitFeeds") : config.putArray("transitFeeds");
        for (JsonNode f : transit) {
            if (source.equals(f.path("feedId").asText())) return; // já lá está
        }
        ObjectNode feed = transit.addObject();
        feed.put("type", "gtfs");
        feed.put("feedId", source);
        feed.put("source", target);
        Messages.JSON.writerWithDefaultPrettyPrinter().writeValue(build.toFile(), config);
    }

    // ---------------------------------------------------------------- auxiliares

    private static Iterable<Map.Entry<String, JsonNode>> iterable(JsonNode node) {
        List<Map.Entry<String, JsonNode>> list = new ArrayList<>();
        node.fields().forEachRemaining(list::add);
        return list;
    }

    public static String sha256(Path file) throws IOException {
        try (InputStream in = new java.security.DigestInputStream(Files.newInputStream(file),
                java.security.MessageDigest.getInstance("SHA-256"))) {
            java.security.MessageDigest digest = ((java.security.DigestInputStream) in).getMessageDigest();
            in.transferTo(OutputStream.nullOutputStream());
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static void deleteRecursively(Path dir) {
        if (!Files.exists(dir)) return;
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // fica para a próxima
                }
            });
        } catch (IOException ignored) {
            // fica para a próxima
        }
    }
}
