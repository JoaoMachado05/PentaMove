package pt.pentamove.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lógica do filter "Uniformizar nomes de paragens" (sem Camel): os nomes escritos todos em maiúsculas
 * (ex.: "CONS TORRES ALMEIDA (PÓPULO)") passam a "Cons Torres Almeida (Pópulo)". Nomes que já têm minúsculas
 * ficam como estão. Message Translator: muda a forma da mensagem, não o seu significado.
 */
public final class NomesParagens {

    private static final Locale PT = Locale.forLanguageTag("pt-PT");
    private static final Set<String> SMALL = Set.of("de", "da", "do", "das", "dos", "e", "a", "o", "em", "na", "no");
    private static final Pattern ROMAN = Pattern.compile("^(I|II|III|IV|V|VI|VII|VIII|IX|X)$");
    private static final Pattern WORD = Pattern.compile("\\p{L}+");

    private NomesParagens() {
    }

    static String uniformizar(String name) {
        if (name == null || name.isBlank() || !name.equals(name.toUpperCase(PT)) || name.equals(name.toLowerCase(PT))) {
            return name; // já tem minúsculas, ou não tem letras
        }
        Matcher m = WORD.matcher(name);
        StringBuilder out = new StringBuilder();
        boolean first = true;
        while (m.find()) {
            String word = m.group();
            String lower = word.toLowerCase(PT);
            String fixed;
            if (ROMAN.matcher(word).matches()) fixed = word;                      // VENTOSA I
            else if (!first && SMALL.contains(lower)) fixed = lower;              // de, da, do...
            else fixed = lower.substring(0, 1).toUpperCase(PT) + lower.substring(1);
            m.appendReplacement(out, Matcher.quoteReplacement(fixed));
            first = false;
        }
        m.appendTail(out);
        return out.toString();
    }

    /** Novo lote com os stop_name uniformizados; as alterações somam-se a corrections (NOME_UNIFORMIZADO). */
    public static ObjectNode apply(ObjectNode batch) {
        ObjectNode out = batch.deepCopy();
        if (!"stops.txt".equals(batch.path("file").asText())) return out;
        List<String> header = Batches.header(batch);
        int idx = header.indexOf("stop_name");
        if (idx < 0) return out;
        int changed = 0;
        for (JsonNode row : (ArrayNode) out.path("rows")) {
            String name = row.path(idx).asText("");
            String fixed = uniformizar(name);
            if (!fixed.equals(name)) {
                ((ArrayNode) row).set(idx, fixed);
                changed++;
            }
        }
        if (changed > 0) {
            ObjectNode corrections = out.has("corrections") ? (ObjectNode) out.get("corrections") : out.putObject("corrections");
            corrections.put("NOME_UNIFORMIZADO", corrections.path("NOME_UNIFORMIZADO").asInt(0) + changed);
        }
        return out;
    }
}
