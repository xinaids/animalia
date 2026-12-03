package ifrs.ibiruba.animalia.util;

import java.text.Collator;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.Locale;

/**
 * Tratamento de texto com regras do português.
 * Necessário porque o lower() do SQLite só converte letras ASCII ("Ê" ≠ "ê").
 */
public final class TextoUtil {

    public static final Locale PT_BR = Locale.of("pt", "BR");

    private TextoUtil() {}

    /** Ordem alfabética do português, ignorando maiúsculas e acentos. */
    public static Comparator<String> comparadorNomes() {
        Collator collator = Collator.getInstance(PT_BR);
        collator.setStrength(Collator.SECONDARY);
        return (a, b) -> collator.compare(a == null ? "" : a, b == null ? "" : b);
    }

    /** Minúsculas com regras do português (inclui letras acentuadas). */
    public static String minusculas(String texto) {
        return texto == null ? "" : texto.trim().toLowerCase(PT_BR);
    }

    /** Forma para busca: minúsculas e sem acentos ("João" → "joao"). */
    public static String paraBusca(String texto) {
        if (texto == null) return "";
        String semAcentos = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcentos.trim().toLowerCase(PT_BR);
    }

    /** Mantém apenas os dígitos ("529.982.247-25" → "52998224725"). */
    public static String somenteDigitos(String texto) {
        return texto == null ? "" : texto.replaceAll("\\D", "");
    }
}
