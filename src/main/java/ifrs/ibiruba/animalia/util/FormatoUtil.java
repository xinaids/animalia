package ifrs.ibiruba.animalia.util;

import javafx.scene.control.DatePicker;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/** Formatos de exibição e leitura usados nas telas (padrão brasileiro). */
public final class FormatoUtil {

    public static final DateTimeFormatter DATA =
        DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    public static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    public static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm");

    private FormatoUtil() {}

    public static String moeda(BigDecimal valor) {
        return valor == null ? "" : NumberFormat.getCurrencyInstance(TextoUtil.PT_BR).format(valor);
    }

    /** 45 → "45 min"; 60 → "1h"; 90 → "1h 30min". */
    public static String duracao(int minutos) {
        if (minutos < 60) return minutos + " min";
        int h = minutos / 60, m = minutos % 60;
        return m == 0 ? h + "h" : h + "h " + m + "min";
    }

    public static String dataHora(LocalDateTime dataHora) {
        return dataHora == null ? "" : DATA_HORA.format(dataHora);
    }

    /**
     * Lê uma hora digitada: "9", "09", "9:30", "09:30" ou "0930".
     *
     * @return a hora ou null se o texto for inválido
     */
    public static LocalTime lerHora(String texto) {
        if (texto == null) return null;
        String t = texto.trim();
        var m = java.util.regex.Pattern.compile("(\\d{1,2})(?::?(\\d{2}))?").matcher(t);
        if (!m.matches()) return null;
        int h = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        return (h > 23 || min > 59) ? null : LocalTime.of(h, min);
    }

    /** Configura o DatePicker para exibir e aceitar datas no formato dd/mm/aaaa. */
    public static void configurarDatePicker(DatePicker picker) {
        picker.setConverter(new StringConverter<>() {
            @Override public String toString(LocalDate d) {
                return d == null ? "" : DATA.format(d);
            }
            @Override public LocalDate fromString(String s) {
                try {
                    return (s == null || s.isBlank()) ? null : LocalDate.parse(s.trim(), DATA);
                } catch (DateTimeParseException e) {
                    return null; // texto inválido é tratado em lerData
                }
            }
        });
        picker.setPromptText("dd/mm/aaaa");
    }

    /**
     * Lê a data digitada (ou escolhida no calendário) de um DatePicker.
     * O texto digitado só vira valor do DatePicker ao pressionar Enter, por isso é lido aqui.
     *
     * @return a data, ou null se o campo estiver vazio
     * @throws IllegalArgumentException se o texto não for uma data válida
     */
    public static LocalDate lerData(DatePicker picker, String nomeCampo) {
        String texto = picker.getEditor().getText();
        if (texto == null || texto.isBlank()) {
            return picker.getValue();
        }
        try {
            return LocalDate.parse(texto.trim(), DATA);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(nomeCampo + " inválida. Use o formato dd/mm/aaaa.");
        }
    }
}
