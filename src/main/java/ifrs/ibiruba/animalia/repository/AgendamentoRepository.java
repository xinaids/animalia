package ifrs.ibiruba.animalia.repository;

import ifrs.ibiruba.animalia.model.Agendamento;
import ifrs.ibiruba.animalia.model.StatusAgendamento;
import jakarta.persistence.EntityManager;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public class AgendamentoRepository extends BaseRepository<Agendamento, Long> {

    /** Carrega pet, tutor, itens e serviços em uma consulta (as telas usam tudo fora da sessão). */
    private static final String CONSULTA_COMPLETA =
        "select distinct a from Agendamento a " +
        "join fetch a.pet p join fetch p.tutor " +
        "left join fetch a.itens i left join fetch i.servico ";

    public AgendamentoRepository() {
        super(Agendamento.class);
    }

    /** Conta agendamentos com status AGENDADO cuja dataHora seja no dia informado. */
    public long contarAgendadosHoje() {
        LocalDate hoje = LocalDate.now();
        LocalDateTime inicio = hoje.atStartOfDay();
        LocalDateTime fim    = hoje.plusDays(1).atStartOfDay();

        EntityManager em = abrirEm();
        try {
            return em.createQuery(
                    "select count(a) from Agendamento a " +
                    "where a.status = :status and a.dataHora >= :inicio and a.dataHora < :fim",
                    Long.class)
                .setParameter("status", StatusAgendamento.AGENDADO)
                .setParameter("inicio", inicio)
                .setParameter("fim", fim)
                .getSingleResult();
        } finally {
            em.close();
        }
    }

    /** Todos os agendamentos com pet, tutor, itens e serviços carregados, por data/hora. */
    public List<Agendamento> listarCompletos() {
        EntityManager em = abrirEm();
        try {
            return em.createQuery(CONSULTA_COMPLETA + "order by a.dataHora", Agendamento.class)
                     .getResultList();
        } finally {
            em.close();
        }
    }

    /** Um agendamento com pet, tutor, itens e serviços carregados. */
    public Optional<Agendamento> buscarCompleto(Long id) {
        EntityManager em = abrirEm();
        try {
            return em.createQuery(CONSULTA_COMPLETA + "where a.id = :id", Agendamento.class)
                     .setParameter("id", id)
                     .getResultStream()
                     .findFirst();
        } finally {
            em.close();
        }
    }

    /** Agendamentos ainda em aberto (AGENDADO) de um pet, com itens e serviços, para checar conflitos. */
    public List<Agendamento> listarAgendadosDoPet(Long petId) {
        EntityManager em = abrirEm();
        try {
            return em.createQuery(CONSULTA_COMPLETA + "where p.id = :petId and a.status = :status " +
                                  "order by a.dataHora", Agendamento.class)
                     .setParameter("petId", petId)
                     .setParameter("status", StatusAgendamento.AGENDADO)
                     .getResultList();
        } finally {
            em.close();
        }
    }
}
