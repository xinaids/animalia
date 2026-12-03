package ifrs.ibiruba.animalia;

import ifrs.ibiruba.animalia.controller.AgendamentoController;
import ifrs.ibiruba.animalia.controller.AgendamentoController.FiltroStatus;
import ifrs.ibiruba.animalia.controller.AgendamentoController.Periodo;
import ifrs.ibiruba.animalia.model.*;
import ifrs.ibiruba.animalia.persistencia.ExclusaoBloqueadaException;
import ifrs.ibiruba.animalia.persistencia.Persistencia;
import ifrs.ibiruba.animalia.repository.*;
import ifrs.ibiruba.animalia.service.AgendamentoService;
import ifrs.ibiruba.animalia.util.FormatoUtil;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.time.*;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AgendamentoServiceTest {

    /** "Agora" fixo nos testes: 02/12/2026 às 09:00. */
    private static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 2, 9, 0);
    private static final LocalDateTime AMANHA_10H = AGORA.plusDays(1).withHour(10);

    private static Persistencia persistencia;
    private static AgendamentoRepository agendamentoRepo;
    private static PetRepository petRepo;
    private static TutorRepository tutorRepo;
    private static ServicoRepository servicoRepo;
    private static AgendamentoService service;
    private static int sequencia = 0;

    @BeforeAll
    static void configurar() {
        Map<String, Object> props = new HashMap<>();
        props.put("jakarta.persistence.jdbc.url", "jdbc:sqlite::memory:");
        props.put("hibernate.hbm2ddl.auto", "create-drop");
        persistencia = new Persistencia(props);
        setPersistenciaSingleton(persistencia);

        agendamentoRepo = new AgendamentoRepository();
        petRepo = new PetRepository();
        tutorRepo = new TutorRepository();
        servicoRepo = new ServicoRepository();
        Clock relogio = Clock.fixed(AGORA.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        service = new AgendamentoService(agendamentoRepo, petRepo, servicoRepo, relogio);
    }

    @AfterAll
    static void fechar() {
        if (persistencia != null) persistencia.fechar();
        setPersistenciaSingleton(null);
    }

    private static void setPersistenciaSingleton(Persistencia p) {
        try {
            var campo = Persistencia.class.getDeclaredField("instancia");
            campo.setAccessible(true);
            campo.set(null, p);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ─── Dados de teste ────────────────────────────────────────

    private Pet novoPet(String nome) {
        Tutor t = new Tutor();
        t.setNome("Tutor de " + nome);
        t.setCpf(String.format("000.000.%03d-02", ++sequencia));
        t.setTelefone("(51) 99999-0001");
        t = tutorRepo.salvar(t);

        Pet p = new Pet();
        p.setNome(nome);
        p.setEspecie("Cachorro");
        p.setTutor(t);
        return petRepo.salvar(p);
    }

    private Servico novoServico(String preco, int minutos) {
        Servico s = new Servico();
        s.setNome("Serviço " + (++sequencia));
        s.setPreco(new BigDecimal(preco));
        s.setDuracaoMinutos(minutos);
        return servicoRepo.salvar(s);
    }

    private long contarItensNoBanco() {
        EntityManager em = persistencia.getEmf().createEntityManager();
        try {
            return em.createQuery("select count(i) from ItemAgendamento i", Long.class).getSingleResult();
        } finally {
            em.close();
        }
    }

    // ─── Criação ───────────────────────────────────────────────

    @Test
    void criaAgendamentoComItensETotal() {
        Pet pet = novoPet("Rex");
        Servico banho = novoServico("50.00", 60);
        Servico tosa  = novoServico("35.50", 30);

        Agendamento a = service.salvar(null, pet.getId(), AMANHA_10H,
            List.of(banho.getId(), tosa.getId(), banho.getId()), "  Pelo embaraçado  ");

        Agendamento salvo = service.buscar(a.getId()).orElseThrow();
        assertEquals(StatusAgendamento.AGENDADO, salvo.getStatus());
        assertEquals(2, salvo.getItens().size(), "serviço repetido é ignorado");
        assertEquals(new BigDecimal("85.50"), salvo.getValorTotal());
        assertEquals("Pelo embaraçado", salvo.getObservacoes());
        assertEquals(90, AgendamentoService.calcularDuracao(salvo));
        assertEquals(AMANHA_10H.plusMinutes(90), AgendamentoService.termino(salvo));
        assertEquals("Tutor de Rex", salvo.getPet().getTutor().getNome(), "tutor carregado fora da sessão");
    }

    @Test
    void precoCobradoNaoMudaSeOServicoForReajustado() {
        Pet pet = novoPet("Mel");
        Servico banho = novoServico("40.00", 60);
        Agendamento a = service.salvar(null, pet.getId(), AMANHA_10H, List.of(banho.getId()), null);

        banho.setPreco(new BigDecimal("55.00"));
        servicoRepo.salvar(banho);

        Agendamento salvo = service.buscar(a.getId()).orElseThrow();
        assertEquals(new BigDecimal("40.00"), salvo.getItens().get(0).getPrecoCobrado());
        assertEquals(new BigDecimal("40.00"), salvo.getValorTotal());
    }

    @Test
    void exigePetDataEServicoComTodasAsMensagens() {
        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, null, null, List.of(), null));
        assertTrue(ex.getMessage().contains("Selecione o pet"));
        assertTrue(ex.getMessage().contains("data e a hora"));
        assertTrue(ex.getMessage().contains("pelo menos um serviço"));
    }

    @Test
    void rejeitaHorarioNoPassado() {
        Pet pet = novoPet("Nina");
        Long servico = novoServico("30.00", 30).getId();
        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, pet.getId(), AGORA.minusMinutes(1), List.of(servico), null));
        assertTrue(ex.getMessage().contains("no futuro"));
        assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, pet.getId(), AGORA, List.of(servico), null), "o próprio instante atual não vale");
    }

    @Test
    void rejeitaServicoInativoEmNovoAgendamento() {
        Pet pet = novoPet("Bob");
        Servico inativo = novoServico("30.00", 30);
        inativo.setAtivo(false);
        servicoRepo.salvar(inativo);

        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, pet.getId(), AMANHA_10H, List.of(inativo.getId()), null));
        assertTrue(ex.getMessage().contains("está inativo"));
    }

    // ─── Conflito de horário ───────────────────────────────────

    @Test
    void mesmoPetNaoPodeTerHorariosSobrepostos() {
        Pet pet = novoPet("Toby");
        Long hora = novoServico("30.00", 60).getId();
        service.salvar(null, pet.getId(), AMANHA_10H, List.of(hora), null);   // 10:00–11:00

        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, pet.getId(), AMANHA_10H.plusMinutes(30), List.of(hora), null));
        assertTrue(ex.getMessage().contains("Toby já tem agendamento"));
        assertTrue(ex.getMessage().contains("das 10:00 às 11:00"));

        assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, pet.getId(), AMANHA_10H.minusMinutes(30), List.of(hora), null),
            "09:30–10:30 também sobrepõe");
    }

    @Test
    void horariosEncostadosEOutroPetNaoConflitam() {
        Pet pet = novoPet("Fred");
        Long hora = novoServico("30.00", 60).getId();
        service.salvar(null, pet.getId(), AMANHA_10H, List.of(hora), null);   // 10:00–11:00

        assertDoesNotThrow(() -> service.salvar(null, pet.getId(), AMANHA_10H.plusHours(1), List.of(hora), null),
            "11:00 começa quando o anterior termina");
        assertDoesNotThrow(() -> service.salvar(null, novoPet("Outro").getId(), AMANHA_10H, List.of(hora), null),
            "outro pet no mesmo horário");
    }

    @Test
    void agendamentoCanceladoLiberaOHorario() {
        Pet pet = novoPet("Kiko");
        Long hora = novoServico("30.00", 60).getId();
        Agendamento a = service.salvar(null, pet.getId(), AMANHA_10H, List.of(hora), null);
        service.cancelar(a.getId());

        assertDoesNotThrow(() -> service.salvar(null, pet.getId(), AMANHA_10H, List.of(hora), null));
    }

    // ─── Edição ────────────────────────────────────────────────

    @Test
    void edicaoTrocaServicosRemoveItensOrfaosERecalculaTotal() {
        Pet pet = novoPet("Lola");
        Servico banho = novoServico("50.00", 60);
        Servico tosa  = novoServico("30.00", 30);
        Servico unha  = novoServico("15.00", 15);
        Agendamento a = service.salvar(null, pet.getId(), AMANHA_10H, List.of(banho.getId(), tosa.getId()), null);
        long itensAntes = contarItensNoBanco();

        service.salvar(a.getId(), pet.getId(), AMANHA_10H, List.of(banho.getId(), unha.getId()), "editado");

        Agendamento editado = service.buscar(a.getId()).orElseThrow();
        assertEquals(new BigDecimal("65.00"), editado.getValorTotal());
        assertEquals("editado", editado.getObservacoes());
        assertEquals(itensAntes, contarItensNoBanco(), "item da tosa removido e item da unha criado");
        assertTrue(editado.getItens().stream().noneMatch(i -> i.getServico().getId().equals(tosa.getId())));
    }

    @Test
    void edicaoMantemPrecoCobradoDosServicosQueContinuam() {
        Pet pet = novoPet("Max");
        Servico banho = novoServico("40.00", 60);
        Agendamento a = service.salvar(null, pet.getId(), AMANHA_10H, List.of(banho.getId()), null);

        banho.setPreco(new BigDecimal("60.00"));
        servicoRepo.salvar(banho);
        service.salvar(a.getId(), pet.getId(), AMANHA_10H.plusHours(2), List.of(banho.getId()), null);

        assertEquals(new BigDecimal("40.00"), service.buscar(a.getId()).orElseThrow().getValorTotal());
    }

    @Test
    void edicaoNaoAcusaConflitoComOProprioAgendamento() {
        Pet pet = novoPet("Zuca");
        Long hora = novoServico("30.00", 60).getId();
        Agendamento a = service.salvar(null, pet.getId(), AMANHA_10H, List.of(hora), null);

        assertDoesNotThrow(() -> service.salvar(a.getId(), pet.getId(), AMANHA_10H.plusMinutes(30), List.of(hora), null));
    }

    @Test
    void edicaoMantemServicoQueFoiDesativadoDepois() {
        Pet pet = novoPet("Pipoca");
        Servico s = novoServico("30.00", 30);
        Agendamento a = service.salvar(null, pet.getId(), AMANHA_10H, List.of(s.getId()), null);
        s.setAtivo(false);
        servicoRepo.salvar(s);

        assertDoesNotThrow(() -> service.salvar(a.getId(), pet.getId(), AMANHA_10H, List.of(s.getId()), "ok"));
    }

    @Test
    void agendamentoAtrasadoPodeTerObservacaoCorrigidaSemMudarHorario() {
        Pet pet = novoPet("Velho");
        Long s = novoServico("30.00", 30).getId();
        // Grava direto um agendamento no passado (como se o tempo tivesse passado).
        Agendamento a = service.salvar(null, pet.getId(), AMANHA_10H, List.of(s), null);
        Agendamento doBanco = service.buscar(a.getId()).orElseThrow();
        doBanco.setDataHora(AGORA.minusDays(1));
        agendamentoRepo.salvar(doBanco);

        assertDoesNotThrow(() -> service.salvar(a.getId(), pet.getId(), AGORA.minusDays(1), List.of(s), "corrigido"));
        assertTrue(AgendamentoService.atrasado(service.buscar(a.getId()).orElseThrow(), AGORA));
    }

    // ─── Status ────────────────────────────────────────────────

    @Test
    void concluirSoNoDiaOuDepois() {
        Pet pet = novoPet("Duque");
        Long s = novoServico("30.00", 30).getId();
        Agendamento amanha = service.salvar(null, pet.getId(), AMANHA_10H, List.of(s), null);
        var ex = assertThrows(IllegalArgumentException.class, () -> service.concluir(amanha.getId()));
        assertTrue(ex.getMessage().contains("no dia do agendamento"));

        Agendamento hoje = service.salvar(null, pet.getId(), AGORA.plusHours(3), List.of(s), null);
        assertEquals(StatusAgendamento.CONCLUIDO, service.concluir(hoje.getId()).getStatus());
    }

    @Test
    void concluidoECanceladoSaoFinais() {
        Pet pet = novoPet("Final");
        Long s = novoServico("30.00", 30).getId();
        Agendamento a = service.salvar(null, pet.getId(), AGORA.plusHours(1), List.of(s), null);
        service.cancelar(a.getId());

        assertThrows(IllegalArgumentException.class, () -> service.cancelar(a.getId()));
        assertThrows(IllegalArgumentException.class, () -> service.concluir(a.getId()));
        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(a.getId(), pet.getId(), AMANHA_10H, List.of(s), null));
        assertTrue(ex.getMessage().contains("não podem ser editados"));
    }

    @Test
    void petComAgendamentoNaoPodeSerExcluido() {
        Pet pet = novoPet("Histórico");
        service.salvar(null, pet.getId(), AMANHA_10H, List.of(novoServico("30.00", 30).getId()), null);
        assertThrows(ExclusaoBloqueadaException.class, () -> petRepo.excluir(pet.getId()));
    }

    // ─── Filtros da tela e leitura de hora ─────────────────────

    private static Agendamento agendamentoEm(LocalDateTime dataHora, StatusAgendamento status) {
        Tutor t = new Tutor();
        t.setNome("João Gonçalves");
        Pet p = new Pet();
        p.setNome("Paçoca");
        p.setTutor(t);
        Servico s = new Servico();
        s.setNome("Banho");
        s.setDuracaoMinutos(60);
        ItemAgendamento i = new ItemAgendamento();
        i.setServico(s);
        Agendamento a = new Agendamento();
        a.setPet(p);
        a.setDataHora(dataHora);
        a.setStatus(status);
        a.getItens().add(i);
        return a;
    }

    @Test
    void filtroDaAgendaPorPeriodoStatusEBusca() {
        Agendamento ontemAberto = agendamentoEm(AGORA.minusDays(1), StatusAgendamento.AGENDADO);
        Agendamento amanha      = agendamentoEm(AMANHA_10H, StatusAgendamento.AGENDADO);
        Agendamento hojeFeito   = agendamentoEm(AGORA.minusHours(1), StatusAgendamento.CONCLUIDO);

        // A partir de hoje
        var aPartirDeHoje = AgendamentoController
            .criarFiltro("", Periodo.A_PARTIR_DE_HOJE, FiltroStatus.TODOS, AGORA);
        assertFalse(aPartirDeHoje.test(ontemAberto));
        assertTrue(aPartirDeHoje.test(amanha));
        assertTrue(aPartirDeHoje.test(hojeFeito));

        // Atrasados ignora o período e só pega agendado com horário passado
        var atrasados = AgendamentoController
            .criarFiltro("", Periodo.A_PARTIR_DE_HOJE, FiltroStatus.ATRASADOS, AGORA);
        assertTrue(atrasados.test(ontemAberto));
        assertFalse(atrasados.test(amanha));
        assertFalse(atrasados.test(hojeFeito));

        // Busca por pet, tutor e serviço, ignorando acentos
        for (String termo : new String[] {"pacoca", "goncalves", "banho"}) {
            assertTrue(AgendamentoController
                .criarFiltro(termo, Periodo.TODOS, FiltroStatus.TODOS, AGORA).test(amanha), termo);
        }
        assertFalse(AgendamentoController
            .criarFiltro("tosa", Periodo.TODOS, FiltroStatus.TODOS, AGORA).test(amanha));
    }

    @Test
    void leHoraDigitadaEmVariosFormatos() {
        assertEquals(LocalTime.of(9, 0),   FormatoUtil.lerHora("9"));
        assertEquals(LocalTime.of(9, 30),  FormatoUtil.lerHora("9:30"));
        assertEquals(LocalTime.of(14, 5),  FormatoUtil.lerHora(" 14:05 "));
        assertEquals(LocalTime.of(8, 45),  FormatoUtil.lerHora("0845"));
        assertNull(FormatoUtil.lerHora("25:00"));
        assertNull(FormatoUtil.lerHora("10:75"));
        assertNull(FormatoUtil.lerHora("abc"));
    }

    @Test
    void listarTrazTudoCarregadoEmOrdemDeData() {
        Pet pet = novoPet("Ordem");
        Long s = novoServico("30.00", 30).getId();
        service.salvar(null, pet.getId(), AMANHA_10H.plusDays(5), List.of(s), null);
        service.salvar(null, pet.getId(), AMANHA_10H.plusDays(4), List.of(s), null);

        List<Agendamento> lista = service.listar();
        assertDoesNotThrow(() -> lista.forEach(a -> {
            a.getPet().getTutor().getNome();
            AgendamentoService.nomesServicos(a);
        }), "nada pode depender de carregamento LAZY fora da sessão");
        for (int i = 1; i < lista.size(); i++) {
            assertFalse(lista.get(i).getDataHora().isBefore(lista.get(i - 1).getDataHora()), "ordenado por data");
        }
    }
}
