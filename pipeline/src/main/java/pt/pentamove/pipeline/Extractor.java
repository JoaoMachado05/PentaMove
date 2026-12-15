package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Filter Extração de Dados: parte um feed GTFS (ZIP) em lotes de registos (BATCH, até {@link #BATCH_SIZE}
 * linhas do mesmo ficheiro), pela ordem das dependências, e acaba com FEED_END (contagens por ficheiro).
 * Lê o ZIP aos poucos: um feed grande nunca está todo em memória. Sem Camel, para se poder testar sozinho.
 */
public final class Extractor implements Iterator<ObjectNode>, Closeable {

    public static final int BATCH_SIZE = 500;

    private final ObjectNode raw;
    private final String feedId;
    private final String source;
    private final ZipFile zip;
    private final Map<String, ZipEntry> entries = new LinkedHashMap<>();
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private final Iterator<GtfsFiles.Spec> files;

    private GtfsFiles.Spec currentSpec;
    private GtfsCsv csv;
    private BufferedReader reader;
    private List<String> header;
    private List<String> headerFixes;
    private int batchSeq;
    private ObjectNode next;
    private boolean ended;
    /** ids dos operadores do feed (agency.txt), para a Normalização preencher routes.agency_id. */
    private final List<String> agencyIds = new ArrayList<>();

    /** @param raw a mensagem de map.gtfs.raw (feedId, source, zipPath, sha256, feedDate) */
    public Extractor(ObjectNode raw) {
        this.raw = raw;
        this.feedId = raw.path("feedId").asText();
        this.source = raw.path("source").asText();
        try {
            this.zip = new ZipFile(Path.of(raw.path("zipPath").asText()).toFile(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new PipelineException("FICHEIRO_ILEGIVEL", "Não foi possível abrir o ZIP do feed " + feedId + ": " + e.getMessage());
        }
        zip.stream()
                .filter(e -> !e.isDirectory() && !e.getName().startsWith("__MACOSX"))
                .forEach(e -> entries.putIfAbsent(baseName(e.getName()), e));
        if (entries.isEmpty()) {
            closeQuietly();
            throw new PipelineException("FICHEIRO_ILEGIVEL", "O ZIP do feed " + feedId + " está vazio");
        }
        for (GtfsFiles.Spec spec : GtfsFiles.PROCESSED) {
            if (spec.required() && !entries.containsKey(spec.file())) {
                closeQuietly();
                throw new PipelineException("FICHEIRO_EM_FALTA", "O feed " + feedId + " não tem o ficheiro obrigatório " + spec.file());
            }
        }
        if (!entries.containsKey("calendar.txt") && !entries.containsKey("calendar_dates.txt")) {
            closeQuietly();
            throw new PipelineException("FICHEIRO_EM_FALTA", "O feed " + feedId + " não tem calendar.txt nem calendar_dates.txt");
        }
        this.files = GtfsFiles.PROCESSED.stream().filter(s -> entries.containsKey(s.file())).iterator();
    }

    static String baseName(String name) {
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return name.substring(slash + 1);
    }

    /** Cabeçalho normalizado (sem espaços, minúsculas, sem BOM nem aspas) e a lista das colunas que foram corrigidas. */
    static List<String> normalizeHeader(List<String> rawHeader, List<String> fixes) {
        List<String> out = new ArrayList<>();
        for (String column : rawHeader) {
            String fixed = column.replace("﻿", "").replace("\"", "").trim().toLowerCase(Locale.ROOT);
            if (!fixed.equals(column)) fixes.add(column + " -> " + fixed);
            out.add(fixed);
        }
        return out;
    }

    @Override
    public boolean hasNext() {
        if (next == null) next = advance();
        return next != null;
    }

    @Override
    public ObjectNode next() {
        if (!hasNext()) throw new NoSuchElementException();
        ObjectNode n = next;
        next = null;
        return n;
    }

    private ObjectNode advance() {
        while (true) {
            if (csv == null) {
                if (!files.hasNext()) return ended ? null : feedEnd();
                openNext();
                continue;
            }
            int firstLine = 0;
            ArrayNode rows = Messages.JSON.createArrayNode();
            List<String> row;
            while (rows.size() < BATCH_SIZE && (row = csv.next()) != null) {
                if (firstLine == 0) firstLine = csv.line();
                ArrayNode values = rows.addArray();
                for (int c = 0; c < header.size(); c++) values.add(c < row.size() ? row.get(c).trim() : "");
            }
            if (rows.isEmpty()) {
                closeCurrent();
                continue;
            }
            counts.merge(currentSpec.file(), rows.size(), Integer::sum);
            if (currentSpec.file().equals("agency.txt")) {
                int idx = header.indexOf("agency_id");
                rows.forEach(r -> agencyIds.add(idx >= 0 ? r.get(idx).asText() : ""));
            }
            ObjectNode batch = Messages.envelope(feedId, source);
            Messages.copyTrace(raw, batch);
            batch.put("type", "BATCH");
            batch.put("file", currentSpec.file());
            batch.put("batch", ++batchSeq);
            batch.put("firstLine", firstLine);
            ArrayNode h = batch.putArray("header");
            header.forEach(h::add);
            if (!headerFixes.isEmpty() && counts.get(currentSpec.file()) == rows.size()) {
                ArrayNode fixes = batch.putArray("headerFixes");
                headerFixes.forEach(fixes::add);
            }
            if (currentSpec.file().equals("routes.txt") && agencyIds.size() == 1 && !agencyIds.get(0).isBlank()) {
                batch.put("defaultAgencyId", agencyIds.get(0));
            }
            batch.set("rows", rows);
            return batch;
        }
    }

    private void openNext() {
        currentSpec = files.next();
        try {
            reader = new BufferedReader(new InputStreamReader(zip.getInputStream(entries.get(currentSpec.file())), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new PipelineException("FICHEIRO_ILEGIVEL", "Não foi possível ler " + currentSpec.file() + ": " + e.getMessage());
        }
        csv = new GtfsCsv(reader);
        List<String> rawHeader = csv.next();
        headerFixes = new ArrayList<>();
        if (rawHeader == null) {
            header = List.of();
            closeCurrent();
            counts.put(currentSpec.file(), 0);
            return;
        }
        header = normalizeHeader(rawHeader, headerFixes);
        counts.put(currentSpec.file(), 0);
    }

    private void closeCurrent() {
        try {
            if (reader != null) reader.close();
        } catch (IOException ignored) {
            // nada a fazer
        }
        reader = null;
        csv = null;
    }

    private ObjectNode feedEnd() {
        ended = true;
        ObjectNode end = Messages.envelope(feedId, source);
        Messages.copyTrace(raw, end);
        end.put("type", "FEED_END");
        end.put("feedDate", raw.path("feedDate").asText());
        end.put("sha256", raw.path("sha256").asText());
        end.put("zipPath", raw.path("zipPath").asText());
        end.put("batches", batchSeq);
        ObjectNode c = end.putObject("counts");
        counts.forEach(c::put);
        ArrayNode pass = end.putArray("passThrough");
        entries.keySet().stream().filter(f -> !GtfsFiles.isProcessed(f)).sorted().forEach(pass::add);
        closeQuietly();
        return end;
    }

    private void closeQuietly() {
        closeCurrent();
        try {
            zip.close();
        } catch (IOException ignored) {
            // nada a fazer
        }
    }

    @Override
    public void close() {
        closeQuietly();
    }
}
