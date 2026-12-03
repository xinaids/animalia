package ifrs.ibiruba.animalia;

import ifrs.ibiruba.animalia.controller.PetController;
import ifrs.ibiruba.animalia.model.Pet;
import ifrs.ibiruba.animalia.model.Tutor;
import ifrs.ibiruba.animalia.persistencia.Persistencia;
import ifrs.ibiruba.animalia.repository.PetRepository;
import ifrs.ibiruba.animalia.repository.TutorRepository;
import ifrs.ibiruba.animalia.service.PetService;
import org.junit.jupiter.api.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PetServiceTest {

    private static Persistencia persistencia;
    private static PetRepository petRepo;
    private static TutorRepository tutorRepo;
    private static PetService service;
    private static int sequencia = 0;

    @BeforeAll
    static void configurar() {
        Map<String, Object> props = new HashMap<>();
        props.put("jakarta.persistence.jdbc.url", "jdbc:sqlite::memory:");
        props.put("hibernate.hbm2ddl.auto", "create-drop");
        persistencia = new Persistencia(props);
        setPersistenciaSingleton(persistencia);

        petRepo = new PetRepository();
        tutorRepo = new TutorRepository();
        service = new PetService(petRepo, tutorRepo);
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

    private Tutor novoTutor(String nome) {
        Tutor t = new Tutor();
        t.setNome(nome);
        t.setCpf(String.format("000.000.%03d-01", ++sequencia));
        t.setTelefone("(51) 99999-0001");
        return tutorRepo.salvar(t);
    }

    // ─── Cadastro e edição ─────────────────────────────────────

    @Test
    void cadastraPetValido() {
        Tutor tutor = novoTutor("Ana");
        LocalDate nascimento = LocalDate.now().minusYears(3);
        Pet p = service.salvar(null, "  Rex ", "Cachorro", " Labrador ", nascimento, tutor.getId());

        assertNotNull(p.getId());
        assertEquals("Rex", p.getNome());
        assertEquals("Labrador", p.getRaca());
        assertEquals(nascimento, p.getDataNascimento());
        assertEquals(tutor.getId(), p.getTutor().getId());
    }

    @Test
    void racaEDataSaoOpcionais() {
        Pet p = service.salvar(null, "Mingau", "Gato", "  ", null, novoTutor("Bia").getId());
        assertNull(p.getRaca());
        assertNull(p.getDataNascimento());
    }

    @Test
    void especieUsaGrafiaDaListaQuandoCoincide() {
        assertEquals("Gato", PetService.normalizarEspecie(" gato "));
        assertEquals("Réptil", PetService.normalizarEspecie("REPTIL"));
        assertEquals("Furão", PetService.normalizarEspecie("Furão"), "espécie fora da lista é mantida");
        assertNull(PetService.normalizarEspecie("   "));
    }

    @Test
    void rejeitaCamposObrigatoriosComTodasAsMensagens() {
        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, " ", "", null, null, null));
        assertTrue(ex.getMessage().contains("nome é obrigatório"));
        assertTrue(ex.getMessage().contains("espécie é obrigatória"));
        assertTrue(ex.getMessage().contains("Selecione o tutor"));
    }

    @Test
    void rejeitaDataFuturaOuMuitoAntiga() {
        Long tutorId = novoTutor("Carla").getId();
        var futura = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, "Futuro", "Gato", null, LocalDate.now().plusDays(1), tutorId));
        assertTrue(futura.getMessage().contains("futuro"));

        assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, "Antigo", "Gato", null, LocalDate.now().minusYears(41), tutorId));
    }

    @Test
    void rejeitaTutorInexistente() {
        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, "Órfão", "Gato", null, null, 999_999L));
        assertTrue(ex.getMessage().contains("não existe mais"));
    }

    @Test
    void mesmoTutorNaoPodeTerDoisPetsComMesmoNome() {
        Long tutorId = novoTutor("Davi").getId();
        service.salvar(null, "Thor", "Cachorro", null, null, tutorId);

        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, "THOR", "Gato", null, null, tutorId));
        assertTrue(ex.getMessage().contains("já possui um pet chamado"));
    }

    @Test
    void tutoresDiferentesPodemTerPetsComMesmoNome() {
        service.salvar(null, "Luna", "Gato", null, null, novoTutor("Eva").getId());
        assertDoesNotThrow(() -> service.salvar(null, "Luna", "Gato", null, null, novoTutor("Fábio").getId()));
    }

    @Test
    void edicaoMantemIdETransfereTutor() {
        Tutor antigo = novoTutor("Gabi");
        Tutor novo   = novoTutor("Hugo");
        Pet original = service.salvar(null, "Bolt", "Cachorro", null, null, antigo.getId());

        Pet editado = service.salvar(original.getId(), "Bolt", "Cachorro", "Vira-lata", null, novo.getId());

        assertEquals(original.getId(), editado.getId());
        Pet doBanco = petRepo.buscarPorId(original.getId()).orElseThrow();
        assertEquals(novo.getId(), doBanco.getTutor().getId());
        assertEquals("Vira-lata", doBanco.getRaca());
        assertEquals(1L, tutorRepo.contarPetsPorTutor().get(novo.getId()));
        assertNull(tutorRepo.contarPetsPorTutor().get(antigo.getId()), "tutor antigo fica sem pets");
    }

    // ─── Listagem, busca e idade ───────────────────────────────

    @Test
    void listaComTutorCarregadoEmOrdemAlfabetica() {
        Long tutorId = novoTutor("Íris").getId();
        service.salvar(null, "Zeca", "Ave", null, null, tutorId);
        service.salvar(null, "Átila", "Ave", null, null, tutorId);

        List<Pet> lista = service.listar();
        // Acessar o tutor fora da sessão não pode lançar LazyInitializationException.
        assertDoesNotThrow(() -> lista.forEach(p -> p.getTutor().getNome()));

        List<String> nomes = lista.stream().map(Pet::getNome).toList();
        assertEquals("Átila", nomes.get(0), "Á deve ficar junto do A");
        assertEquals("Zeca", nomes.get(nomes.size() - 1));
    }

    @Test
    void filtroPorTextoETutorEEspecie() {
        Tutor tutor = new Tutor();
        tutor.setNome("João Gonçalves");
        Pet p = new Pet();
        p.setNome("Paçoca");
        p.setEspecie("Cachorro");
        p.setRaca("Shih-tzu");
        p.setTutor(tutor);

        assertTrue(PetController.criarFiltro("pacoca", null).test(p));
        assertTrue(PetController.criarFiltro("joao", "Todas as espécies").test(p), "busca pelo tutor");
        assertTrue(PetController.criarFiltro("shih", "Cachorro").test(p));
        assertFalse(PetController.criarFiltro("", "Gato").test(p), "filtro de espécie");
        assertFalse(PetController.criarFiltro("mingau", null).test(p));
    }

    @Test
    void formataIdade() {
        LocalDate hoje = LocalDate.of(2026, 12, 2);
        assertEquals("",                PetService.formatarIdade(null, hoje));
        assertEquals("menos de 1 mês",  PetService.formatarIdade(LocalDate.of(2026, 11, 20), hoje));
        assertEquals("1 mês",           PetService.formatarIdade(LocalDate.of(2026, 11, 2), hoje));
        assertEquals("5 meses",         PetService.formatarIdade(LocalDate.of(2026, 7, 1), hoje));
        assertEquals("1 ano",           PetService.formatarIdade(LocalDate.of(2025, 12, 2), hoje));
        assertEquals("1 ano e 2 meses", PetService.formatarIdade(LocalDate.of(2025, 10, 1), hoje));
        assertEquals("3 anos",          PetService.formatarIdade(LocalDate.of(2023, 6, 15), hoje));
    }
}
