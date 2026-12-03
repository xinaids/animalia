package ifrs.ibiruba.animalia.repository;

import ifrs.ibiruba.animalia.model.Servico;
import ifrs.ibiruba.animalia.util.TextoUtil;
import jakarta.persistence.EntityManager;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class ServicoRepository extends BaseRepository<Servico, Long> {

    public ServicoRepository() {
        super(Servico.class);
    }

    @Override
    protected Optional<String> motivoBloqueioExclusao(EntityManager em, Long id) {
        long usos = contarVinculos(em,
            "select count(i) from ItemAgendamento i where i.servico.id = :id", id);
        if (usos > 0) {
            return Optional.of("Este serviço já foi utilizado em " + usos
                + (usos == 1 ? " agendamento" : " agendamentos")
                + ". Desative o serviço em vez de excluí-lo.");
        }
        return Optional.empty();
    }

    /** Todos os serviços (ativos e inativos), em ordem alfabética. */
    public List<Servico> listarOrdenadoPorNome() {
        List<Servico> lista = listar();
        lista.sort(Comparator.comparing(Servico::getNome, TextoUtil.comparadorNomes()));
        return lista;
    }

    /** Apenas serviços ativos, em ordem alfabética (para seleção em agendamentos). */
    public List<Servico> listarAtivos() {
        List<Servico> lista = listarOrdenadoPorNome();
        lista.removeIf(s -> !s.isAtivo());
        return lista;
    }

    /**
     * Verifica se já existe serviço com o nome informado (sem diferenciar maiúsculas,
     * inclusive em letras acentuadas).
     *
     * @param idIgnorado id do próprio serviço em edição (ou null em um cadastro novo)
     */
    public boolean existePorNome(String nome, Long idIgnorado) {
        String alvo = TextoUtil.minusculas(nome);
        EntityManager em = abrirEm();
        try {
            return em.createQuery("select s.id, s.nome from Servico s", Object[].class)
                     .getResultStream()
                     .anyMatch(linha -> !Objects.equals(linha[0], idIgnorado)
                                     && TextoUtil.minusculas((String) linha[1]).equals(alvo));
        } finally {
            em.close();
        }
    }

    /** Conta apenas os serviços com ativo=true. */
    public long contarAtivos() {
        EntityManager em = abrirEm();
        try {
            return em.createQuery("select count(s) from Servico s where s.ativo = true", Long.class)
                     .getSingleResult();
        } finally {
            em.close();
        }
    }
}
