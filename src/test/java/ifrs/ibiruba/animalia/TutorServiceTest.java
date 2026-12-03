package ifrs.ibiruba.animalia;

import ifrs.ibiruba.animalia.controller.TutorController;
import ifrs.ibiruba.animalia.model.Pet;
import ifrs.ibiruba.animalia.model.Tutor;
import ifrs.ibiruba.animalia.persistencia.Persistencia;
import ifrs.ibiruba.animalia.repository.PetRepository;
import ifrs.ibiruba.animalia.repository.TutorRepository;
import ifrs.ibiruba.animalia.service.TutorService;
import ifrs.ibiruba.animalia.util.ValidacaoUtil;
import org.junit.jupiter.api.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class TutorServiceTest {

    private static Persistencia persistencia;
    private static TutorRepository repo;
    private static PetRepository petRepo;
    private static TutorService service;
    private static int sequencia = 100_000_000;

    @BeforeAll
    static void configurar() {
        Map<String, Object> props = new HashMap<>();
        props.put("jakarta.persistence.jdbc.url", "jdbc:sqlite::memory:");
        props.put("hibernate.hbm2ddl.auto", "create-drop");
        persistencia = new Persistencia(props);
        setPersistenciaSingleton(persistencia);

        repo = new TutorRepository();
        petRepo = new PetRepository();
        service = new TutorService(repo);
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

    /** Gera um CPF válido e diferente a cada chamada (somente dígitos). */
    private static String novoCpf() {
        String base = String.valueOf(++sequencia);
        int d1 = digito(base);
        int d2 = digito(base + d1);
        return base + d1 + d2;
    }

    private static int digito(String parcial) {
        int soma = 0;
        for (int i = 0; i < parcial.length(); i++) {
            soma += (parcial.charAt(i) - '0') * (parcial.length() + 1 - i);
        }
        int resto = (soma * 10) % 11;
        return resto == 10 ? 0 : resto;
    }

    // ─── Validação de CPF e telefone ───────────────────────────

    @Test
    void validaCpf() {
        assertTrue(ValidacaoUtil.cpfValido("529.982.247-25"));
        assertTrue(ValidacaoUtil.cpfValido("52998224725"));
        assertFalse(ValidacaoUtil.cpfValido("529.982.247-26"), "dígito verificador errado");
        assertFalse(ValidacaoUtil.cpfValido("111.111.111-11"), "todos os dígitos iguais");
        assertFalse(ValidacaoUtil.cpfValido("5299822472"), "10 dígitos");
        assertFalse(ValidacaoUtil.cpfValido("529a982b247c25"), "letras no meio");
        assertFalse(ValidacaoUtil.cpfValido(null));
        assertEquals("529.982.247-25", ValidacaoUtil.formatarCpf("52998224725"));
    }

    @Test
    void validaEFormataTelefone() {
        assertTrue(ValidacaoUtil.telefoneValido("(51) 99999-0001"));
        assertTrue(ValidacaoUtil.telefoneValido("5133330001"));
        assertFalse(ValidacaoUtil.telefoneValido("99999-0001"), "sem DDD");
        assertFalse(ValidacaoUtil.telefoneValido("abc"));
        assertEquals("(51) 99999-0001", ValidacaoUtil.formatarTelefone("51999990001"));
        assertEquals("(51) 3333-0001",  ValidacaoUtil.formatarTelefone("5133330001"));
    }

    // ─── Cadastro e edição ─────────────────────────────────────

    @Test
    void cadastraTutorFormatandoCpfTelefoneEEmail() {
        String cpf = novoCpf();
        Tutor t = service.salvar(null, "  Ana Souza ", cpf, "51999990001", " Ana@Exemplo.COM ");

        assertNotNull(t.getId());
        assertEquals("Ana Souza", t.getNome());
        assertEquals(ValidacaoUtil.formatarCpf(cpf), t.getCpf());
        assertEquals("(51) 99999-0001", t.getTelefone());
        assertEquals("ana@exemplo.com", t.getEmail());
    }

    @Test
    void aceitaApenasUmDosContatos() {
        Tutor soTelefone = service.salvar(null, "Só Telefone", novoCpf(), "5133330001", "  ");
        assertNull(soTelefone.getEmail());

        Tutor soEmail = service.salvar(null, "Só E-mail", novoCpf(), "", "so@email.com");
        assertNull(soEmail.getTelefone());
    }

    @Test
    void exigeAoMenosUmContato() {
        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, "Sem Contato", novoCpf(), " ", null));
        assertTrue(ex.getMessage().contains("pelo menos um contato"));
    }

    @Test
    void rejeitaCamposInvalidosComTodasAsMensagens() {
        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, " ", "123.456.789-00", "123", "email-invalido"));
        assertTrue(ex.getMessage().contains("nome é obrigatório"));
        assertTrue(ex.getMessage().contains("CPF válido"));
        assertTrue(ex.getMessage().contains("telefone com DDD"));
        assertTrue(ex.getMessage().contains("e-mail válido"));
    }

    @Test
    void exigeCpf() {
        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, "Sem CPF", "", "5133330001", null));
        assertTrue(ex.getMessage().contains("CPF é obrigatório"));
    }

    @Test
    void rejeitaCpfDuplicadoEmQualquerFormato() {
        String cpf = novoCpf();
        service.salvar(null, "Primeiro", cpf, "5133330001", null);

        var ex = assertThrows(IllegalArgumentException.class,
            () -> service.salvar(null, "Segundo", ValidacaoUtil.formatarCpf(cpf), "5133330002", null));
        assertTrue(ex.getMessage().contains("Já existe um tutor com este CPF"));
    }

    @Test
    void edicaoMantemIdEPermiteOProprioCpf() {
        String cpf = novoCpf();
        Tutor original = service.salvar(null, "Carlos", cpf, "5133330001", null);
        Tutor editado  = service.salvar(original.getId(), "Carlos Lima", cpf, "", "carlos@exemplo.com");

        assertEquals(original.getId(), editado.getId());
        Tutor doBanco = repo.buscarPorId(original.getId()).orElseThrow();
        assertEquals("Carlos Lima", doBanco.getNome());
        assertNull(doBanco.getTelefone());
        assertEquals("carlos@exemplo.com", doBanco.getEmail());
    }

    @Test
    void edicaoNaoPodeUsarCpfDeOutroTutor() {
        String cpfDoOutro = novoCpf();
        service.salvar(null, "Outro", cpfDoOutro, "5133330001", null);
        Tutor t = service.salvar(null, "Eu", novoCpf(), "5133330002", null);

        assertThrows(IllegalArgumentException.class,
            () -> service.salvar(t.getId(), "Eu", cpfDoOutro, "5133330002", null));
    }

    @Test
    void editarTutorNaoApagaSeusPets() {
        Tutor t = service.salvar(null, "Com Pet", novoCpf(), "5133330001", null);
        Pet pet = new Pet();
        pet.setNome("Rex");
        pet.setTutor(t);
        pet = petRepo.salvar(pet);

        service.salvar(t.getId(), "Com Pet Editado", t.getCpf(), "5133330001", null);

        assertTrue(petRepo.buscarPorId(pet.getId()).isPresent(), "o pet deve continuar existindo");
        assertEquals(1L, service.contarPetsPorTutor().get(t.getId()));
    }

    // ─── Listagem e busca ──────────────────────────────────────

    @Test
    void listaEmOrdemAlfabeticaComAcentos() {
        service.salvar(null, "Zé Último", novoCpf(), "5133330001", null);
        service.salvar(null, "Álvaro Primeiro", novoCpf(), "5133330001", null);

        List<String> nomes = service.listar().stream().map(Tutor::getNome).toList();
        assertEquals("Álvaro Primeiro", nomes.get(0), "Á deve ficar junto do A, não no fim da lista");
        assertEquals("Zé Último", nomes.get(nomes.size() - 1));
    }

    @Test
    void buscaIgnoraAcentosEPontuacao() {
        Tutor t = new Tutor();
        t.setNome("João Gonçalves");
        t.setCpf("529.982.247-25");
        t.setTelefone("(51) 99999-0001");
        t.setEmail("joao@exemplo.com");

        assertTrue(filtro("joao").test(t));
        assertTrue(filtro("GONCALVES").test(t));
        assertTrue(filtro("52998224725").test(t), "CPF sem pontuação");
        assertTrue(filtro("247-25").test(t));
        assertTrue(filtro("99999 0001").test(t), "telefone com outra pontuação");
        assertTrue(filtro("exemplo.com").test(t));
        assertTrue(filtro("").test(t));
        assertFalse(filtro("maria").test(t));
    }

    private static Predicate<Tutor> filtro(String busca) {
        return TutorController.criarFiltro(busca);
    }
}
