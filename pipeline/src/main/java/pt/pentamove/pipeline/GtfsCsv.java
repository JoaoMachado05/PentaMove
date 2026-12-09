package pt.pentamove.pipeline;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV do GTFS (RFC 4180: campos entre aspas, aspas duplicadas, vírgulas e mudanças de linha dentro de aspas).
 * Lê linha a linha, para não ter o ficheiro inteiro em memória (stop_times.txt pode ser grande).
 */
public final class GtfsCsv {

    private final BufferedReader reader;
    private int line;

    public GtfsCsv(BufferedReader reader) {
        this.reader = reader;
    }

    /** Número da linha do último registo lido (o cabeçalho é a linha 1). */
    public int line() {
        return line;
    }

    /** Próximo registo, ou null no fim do ficheiro. Linhas vazias são saltadas. */
    public List<String> next() {
        try {
            String text;
            do {
                text = reader.readLine();
                if (text == null) return null;
                line++;
                if (line == 1 && !text.isEmpty() && text.charAt(0) == '﻿') text = text.substring(1);
            } while (text.isBlank());

            List<String> fields = new ArrayList<>();
            StringBuilder field = new StringBuilder();
            boolean quoted = false;
            while (true) {
                for (int i = 0; i < text.length(); i++) {
                    char ch = text.charAt(i);
                    if (quoted) {
                        if (ch == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                            field.append('"');
                            i++;
                        } else if (ch == '"') {
                            quoted = false;
                        } else {
                            field.append(ch);
                        }
                    } else if (ch == '"') {
                        quoted = true;
                    } else if (ch == ',') {
                        fields.add(field.toString());
                        field.setLength(0);
                    } else {
                        field.append(ch);
                    }
                }
                if (!quoted) break;
                // campo entre aspas com mudança de linha: continua na linha seguinte
                String more = reader.readLine();
                if (more == null) break;
                field.append('\n');
                text = more;
            }
            fields.add(field.toString());
            return fields;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Uma linha CSV, com aspas só quando é preciso. */
    public static String format(List<String> values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) sb.append(',');
            String v = values.get(i) == null ? "" : values.get(i);
            if (v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
                sb.append('"').append(v.replace("\"", "\"\"")).append('"');
            } else {
                sb.append(v);
            }
        }
        return sb.toString();
    }
}
