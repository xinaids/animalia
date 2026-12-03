package ifrs.ibiruba.animalia.service;

import ifrs.ibiruba.animalia.model.Tutor;
import ifrs.ibiruba.animalia.repository.TutorRepository;
import ifrs.ibiruba.animalia.util.ValidacaoUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class TutorService {

    static final int NOME_MAX  = 255;
    static final int EMAIL_MAX = 255;

    private final TutorRepository tutorRepository;

    public TutorService(TutorRepository tutorRepository) {
        this.tutorRepository = tutorRepository;
    }

    public List<Tutor> listar() {
        return tutorRepository.listarOrdenadoPorNome();
    }

    /** id do tutor → quantidade de pets (tutores sem pets não aparecem). */
    public Map<Long, Long> contarPetsPorTutor() {
        return tutorRepository.contarPetsPorTutor();
    }

    /**
     * Valida e salva um tutor (novo se {@code id} for null, edição caso contrário).
     * Nome e CPF são obrigatórios; é preciso informar telefone ou e-mail.
     * CPF e telefone são aceitos em qualquer formato e gravados formatados.
     *
     * @throws IllegalArgumentException com todas as mensagens de validação.
     */
    public Tutor salvar(Long id, String nome, String cpf, String telefone, String email) {
        List<String> erros = new ArrayList<>();

        String nomeLimpo     = limpar(nome);
        String cpfLimpo      = limpar(cpf);
        String telefoneLimpo = limpar(telefone);
        String emailLimpo    = limpar(email);

        if (nomeLimpo == null) {
            erros.add("O nome é obrigatório.");
        } else if (nomeLimpo.length() > NOME_MAX) {
            erros.add("O nome deve ter no máximo " + NOME_MAX + " caracteres.");
        }

        if (cpfLimpo == null) {
            erros.add("O CPF é obrigatório.");
        } else if (!ValidacaoUtil.cpfValido(cpfLimpo)) {
            erros.add("Informe um CPF válido.");
        } else if (tutorRepository.existePorCpf(cpfLimpo, id)) {
            erros.add("Já existe um tutor com este CPF.");
        }

        if (telefoneLimpo == null && emailLimpo == null) {
            erros.add("Informe pelo menos um contato: telefone ou e-mail.");
        }
        if (telefoneLimpo != null && !ValidacaoUtil.telefoneValido(telefoneLimpo)) {
            erros.add("Informe o telefone com DDD (ex.: (51) 99999-0001).");
        }
        if (emailLimpo != null && (!ValidacaoUtil.emailValido(emailLimpo) || emailLimpo.length() > EMAIL_MAX)) {
            erros.add("Informe um e-mail válido.");
        }

        if (!erros.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", erros));
        }

        // Na edição, parte da entidade do banco e altera só os campos do formulário.
        Tutor tutor = (id == null)
            ? new Tutor()
            : tutorRepository.buscarPorId(id)
                .orElseThrow(() -> new IllegalArgumentException("Tutor não encontrado. Ele pode ter sido excluído."));

        tutor.setNome(nomeLimpo);
        tutor.setCpf(ValidacaoUtil.formatarCpf(cpfLimpo));
        tutor.setTelefone(telefoneLimpo == null ? null : ValidacaoUtil.formatarTelefone(telefoneLimpo));
        tutor.setEmail(emailLimpo == null ? null : emailLimpo.toLowerCase());

        return tutorRepository.salvar(tutor);
    }

    private static String limpar(String texto) {
        return (texto == null || texto.isBlank()) ? null : texto.trim();
    }
}
