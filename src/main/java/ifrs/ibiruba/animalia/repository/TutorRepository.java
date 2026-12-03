package ifrs.ibiruba.animalia.repository;

import ifrs.ibiruba.animalia.model.Tutor;
import ifrs.ibiruba.animalia.util.TextoUtil;
import jakarta.persistence.EntityManager;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public class TutorRepository extends BaseRepository<Tutor, Long> {

    public TutorRepository() {
        super(Tutor.class);
    }

    @Override
    protected Optional<String> motivoBloqueioExclusao(EntityManager em, Long id) {
        long pets = contarVinculos(em, "select count(p) from Pet p where p.tutor.id = :id", id);
        if (pets > 0) {
            return Optional.of("Este tutor possui " + pets + (pets == 1 ? " pet vinculado" : " pets vinculados")
                + ". Exclua ou transfira os pets antes de excluir o tutor.");
        }
        return Optional.empty();
    }

    /** Todos os tutores em ordem alfabética (regras do português). */
    public List<Tutor> listarOrdenadoPorNome() {
        List<Tutor> lista = listar();
        lista.sort(Comparator.comparing(Tutor::getNome, TextoUtil.comparadorNomes()));
        return lista;
    }

    /**
     * Quantidade de pets de cada tutor, em uma única consulta
     * (evita carregar a coleção LAZY Tutor.pets fora da sessão).
     * Tutores sem pets não aparecem no mapa.
     */
    public Map<Long, Long> contarPetsPorTutor() {
        EntityManager em = abrirEm();
        try {
            Map<Long, Long> resultado = new HashMap<>();
            em.createQuery("select p.tutor.id, count(p) from Pet p group by p.tutor.id", Object[].class)
              .getResultList()
              .forEach(linha -> resultado.put((Long) linha[0], (Long) linha[1]));
            return resultado;
        } finally {
            em.close();
        }
    }

    /**
     * Verifica se outro tutor já usa o CPF informado, comparando só os dígitos
     * (independe da pontuação gravada).
     *
     * @param idIgnorado id do próprio tutor em edição (ou null em um cadastro novo)
     */
    public boolean existePorCpf(String cpf, Long idIgnorado) {
        String alvo = TextoUtil.somenteDigitos(cpf);
        EntityManager em = abrirEm();
        try {
            return em.createQuery("select t.id, t.cpf from Tutor t where t.cpf is not null", Object[].class)
                     .getResultStream()
                     .anyMatch(linha -> !Objects.equals(linha[0], idIgnorado)
                                     && TextoUtil.somenteDigitos((String) linha[1]).equals(alvo));
        } finally {
            em.close();
        }
    }
}
