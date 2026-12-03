package ifrs.ibiruba.animalia.util;

import java.util.List;
import java.util.stream.Stream;

public final class ValidacaoUtil {

    private static final String REGEX_EMAIL = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";

    private ValidacaoUtil() {}

    /** Retorna true se todos os campos forem não-nulos e não-em-branco. */
    public static boolean todosPreenchidos(String... campos) {
        return Stream.of(campos).allMatch(c -> c != null && !c.isBlank());
    }

    /** Retorna lista de mensagens de erro para o cadastro. Vazia = válido. */
    public static List<String> validarCadastro(
            String nome, String email, String senha, String confirmacao) {

        return Stream.of(
            (nome == null || nome.isBlank())          ? "O nome é obrigatório."                 : null,
            (email == null || !email.matches(REGEX_EMAIL)) ? "Informe um e-mail válido."        : null,
            (senha == null || senha.length() < 8)     ? "A senha deve ter no mínimo 8 caracteres." : null,
            (confirmacao == null || !confirmacao.equals(senha)) ? "As senhas não conferem."     : null
        ).filter(msg -> msg != null).toList();
    }

    /** Retorna lista de mensagens para redefinição de senha. Vazia = válido. */
    public static List<String> validarNovaSenha(String novaSenha, String confirmacao) {
        return Stream.of(
            (novaSenha == null || novaSenha.length() < 8)         ? "A senha deve ter no mínimo 8 caracteres." : null,
            (confirmacao == null || !confirmacao.equals(novaSenha)) ? "As senhas não conferem."                : null
        ).filter(msg -> msg != null).toList();
    }

    public static boolean emailValido(String email) {
        return email != null && email.matches(REGEX_EMAIL);
    }

    /** CPF com 11 dígitos e dígitos verificadores corretos (aceita com ou sem pontuação). */
    public static boolean cpfValido(String cpf) {
        String d = TextoUtil.somenteDigitos(cpf);
        if (cpf == null || !cpf.trim().matches("[\\d.\\-\\s]+") || d.length() != 11 || d.chars().distinct().count() == 1) {
            return false;
        }
        return digitoVerificadorCpf(d, 9) == d.charAt(9) - '0'
            && digitoVerificadorCpf(d, 10) == d.charAt(10) - '0';
    }

    private static int digitoVerificadorCpf(String digitos, int quantidade) {
        int soma = 0;
        for (int i = 0; i < quantidade; i++) {
            soma += (digitos.charAt(i) - '0') * (quantidade + 1 - i);
        }
        int resto = (soma * 10) % 11;
        return resto == 10 ? 0 : resto;
    }

    /** "52998224725" → "529.982.247-25". Pressupõe CPF válido. */
    public static String formatarCpf(String cpf) {
        String d = TextoUtil.somenteDigitos(cpf);
        return d.substring(0, 3) + "." + d.substring(3, 6) + "." + d.substring(6, 9) + "-" + d.substring(9);
    }

    /** Telefone brasileiro com DDD: 10 dígitos (fixo) ou 11 (celular). */
    public static boolean telefoneValido(String telefone) {
        if (telefone == null || !telefone.trim().matches("[\\d()\\-\\s+]+")) return false;
        int tamanho = TextoUtil.somenteDigitos(telefone).length();
        return tamanho == 10 || tamanho == 11;
    }

    /** "51999990001" → "(51) 99999-0001"; "5133330001" → "(51) 3333-0001". Pressupõe telefone válido. */
    public static String formatarTelefone(String telefone) {
        String d = TextoUtil.somenteDigitos(telefone);
        int meio = d.length() == 11 ? 7 : 6;
        return "(" + d.substring(0, 2) + ") " + d.substring(2, meio) + "-" + d.substring(meio);
    }
}
