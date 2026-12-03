package ifrs.ibiruba.animalia.service;

import ifrs.ibiruba.animalia.model.Pet;
import ifrs.ibiruba.animalia.model.Tutor;
import ifrs.ibiruba.animalia.repository.PetRepository;
import ifrs.ibiruba.animalia.repository.TutorRepository;
import ifrs.ibiruba.animalia.util.TextoUtil;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;

public class PetService {

    /** Sugestões exibidas no campo Espécie; outros valores também são aceitos. */
    public static final List<String> ESPECIES =
        List.of("Cachorro", "Gato", "Ave", "Coelho", "Roedor", "Réptil", "Peixe", "Outro");

    static final int NOME_MAX        = 255;
    static final int ESPECIE_MAX     = 100;
    static final int RACA_MAX        = 100;
    static final int IDADE_MAX_ANOS  = 40;

    private final PetRepository   petRepository;
    private final TutorRepository tutorRepository;

    public PetService(PetRepository petRepository, TutorRepository tutorRepository) {
        this.petRepository = petRepository;
        this.tutorRepository = tutorRepository;
    }

    /** Pets com tutor carregado, em ordem alfabética. */
    public List<Pet> listar() {
        return petRepository.listarComTutor();
    }

    /** Tutores para o campo de seleção, em ordem alfabética. */
    public List<Tutor> listarTutores() {
        return tutorRepository.listarOrdenadoPorNome();
    }

    /**
     * Valida e salva um pet (novo se {@code id} for null, edição caso contrário).
     * Na edição, trocar o tutor transfere o pet.
     *
     * @throws IllegalArgumentException com todas as mensagens de validação.
     */
    public Pet salvar(Long id, String nome, String especie, String raca,
                      LocalDate dataNascimento, Long tutorId) {
        LocalDate hoje = LocalDate.now();
        List<String> erros = new ArrayList<>();

        String nomeLimpo    = limpar(nome);
        String especieLimpa = normalizarEspecie(especie);
        String racaLimpa    = limpar(raca);

        if (nomeLimpo == null) {
            erros.add("O nome é obrigatório.");
        } else if (nomeLimpo.length() > NOME_MAX) {
            erros.add("O nome deve ter no máximo " + NOME_MAX + " caracteres.");
        }

        if (especieLimpa == null) {
            erros.add("A espécie é obrigatória.");
        } else if (especieLimpa.length() > ESPECIE_MAX) {
            erros.add("A espécie deve ter no máximo " + ESPECIE_MAX + " caracteres.");
        }

        if (racaLimpa != null && racaLimpa.length() > RACA_MAX) {
            erros.add("A raça deve ter no máximo " + RACA_MAX + " caracteres.");
        }

        if (dataNascimento != null) {
            if (dataNascimento.isAfter(hoje)) {
                erros.add("A data de nascimento não pode estar no futuro.");
            } else if (dataNascimento.isBefore(hoje.minusYears(IDADE_MAX_ANOS))) {
                erros.add("A data de nascimento é muito antiga (máximo " + IDADE_MAX_ANOS + " anos).");
            }
        }

        Tutor tutor = null;
        if (tutorId == null) {
            erros.add("Selecione o tutor.");
        } else {
            tutor = tutorRepository.buscarPorId(tutorId).orElse(null);
            if (tutor == null) {
                erros.add("O tutor selecionado não existe mais.");
            } else if (nomeLimpo != null && petRepository.existePorNomeETutor(nomeLimpo, tutorId, id)) {
                erros.add("Este tutor já possui um pet chamado \"" + nomeLimpo + "\".");
            }
        }

        if (!erros.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", erros));
        }

        // Na edição, parte da entidade do banco e altera só os campos do formulário.
        Pet pet = (id == null)
            ? new Pet()
            : petRepository.buscarPorId(id)
                .orElseThrow(() -> new IllegalArgumentException("Pet não encontrado. Ele pode ter sido excluído."));

        pet.setNome(nomeLimpo);
        pet.setEspecie(especieLimpa);
        pet.setRaca(racaLimpa);
        pet.setDataNascimento(dataNascimento);
        pet.setTutor(tutor);

        return petRepository.salvar(pet);
    }

    /** Usa a grafia da lista de sugestões quando coincide ("gato" → "Gato", "reptil" → "Réptil"). */
    public static String normalizarEspecie(String especie) {
        String limpa = limpar(especie);
        if (limpa == null) return null;
        String busca = TextoUtil.paraBusca(limpa);
        return ESPECIES.stream()
            .filter(e -> TextoUtil.paraBusca(e).equals(busca))
            .findFirst()
            .orElse(limpa);
    }

    /** Idade legível: "3 anos", "1 ano e 2 meses", "5 meses", "menos de 1 mês"; vazio se sem data. */
    public static String formatarIdade(LocalDate nascimento, LocalDate hoje) {
        if (nascimento == null || nascimento.isAfter(hoje)) return "";
        Period p = Period.between(nascimento, hoje);
        String anos  = p.getYears()  + (p.getYears()  == 1 ? " ano" : " anos");
        String meses = p.getMonths() + (p.getMonths() == 1 ? " mês" : " meses");
        if (p.getYears() > 0) {
            return p.getMonths() > 0 && p.getYears() < 2 ? anos + " e " + meses : anos;
        }
        return p.getMonths() > 0 ? meses : "menos de 1 mês";
    }

    private static String limpar(String texto) {
        return (texto == null || texto.isBlank()) ? null : texto.trim();
    }
}
