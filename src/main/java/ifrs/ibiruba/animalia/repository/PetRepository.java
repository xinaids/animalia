package ifrs.ibiruba.animalia.repository;

import ifrs.ibiruba.animalia.model.Pet;
import ifrs.ibiruba.animalia.util.TextoUtil;
import jakarta.persistence.EntityManager;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class PetRepository extends BaseRepository<Pet, Long> {

    public PetRepository() {
        super(Pet.class);
    }

    @Override
    protected Optional<String> motivoBloqueioExclusao(EntityManager em, Long id) {
        long agendamentos = contarVinculos(em,
            "select count(a) from Agendamento a where a.pet.id = :id", id);
        if (agendamentos > 0) {
            return Optional.of("Este pet possui " + agendamentos
                + (agendamentos == 1 ? " agendamento registrado" : " agendamentos registrados")
                + ". O histórico de agendamentos não pode ser apagado.");
        }
        return Optional.empty();
    }

    /**
     * Todos os pets com o tutor já carregado (uma consulta só), em ordem alfabética
     * do nome do pet e, em caso de empate, do nome do tutor.
     */
    public List<Pet> listarComTutor() {
        EntityManager em = abrirEm();
        try {
            List<Pet> lista = em.createQuery("select p from Pet p join fetch p.tutor", Pet.class)
                                .getResultList();
            Comparator<String> nomes = TextoUtil.comparadorNomes();
            lista.sort(Comparator.comparing(Pet::getNome, nomes)
                                 .thenComparing(p -> p.getTutor().getNome(), nomes));
            return lista;
        } finally {
            em.close();
        }
    }

    /**
     * Verifica se o tutor já tem outro pet com este nome (sem diferenciar maiúsculas).
     *
     * @param idIgnorado id do próprio pet em edição (ou null em um cadastro novo)
     */
    public boolean existePorNomeETutor(String nome, Long tutorId, Long idIgnorado) {
        String alvo = TextoUtil.minusculas(nome);
        EntityManager em = abrirEm();
        try {
            return em.createQuery("select p.id, p.nome from Pet p where p.tutor.id = :tutorId", Object[].class)
                     .setParameter("tutorId", tutorId)
                     .getResultStream()
                     .anyMatch(linha -> !Objects.equals(linha[0], idIgnorado)
                                     && TextoUtil.minusculas((String) linha[1]).equals(alvo));
        } finally {
            em.close();
        }
    }
}
