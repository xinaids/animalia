package ifrs.ibiruba.animalia.service;

import ifrs.ibiruba.animalia.model.*;
import ifrs.ibiruba.animalia.repository.AgendamentoRepository;
import ifrs.ibiruba.animalia.repository.PetRepository;
import ifrs.ibiruba.animalia.repository.ServicoRepository;
import ifrs.ibiruba.animalia.util.FormatoUtil;
import ifrs.ibiruba.animalia.util.TextoUtil;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Regras do fluxo de agendamento.
 * <ul>
 *   <li>AGENDADO → CONCLUIDO ou CANCELADO; esses dois são finais (sem edição).</li>
 *   <li>Cada item guarda o preço do serviço no momento do agendamento; o total é a soma.</li>
 *   <li>O mesmo pet não pode ter dois agendamentos AGENDADO com horários sobrepostos.</li>
 * </ul>
 */
public class AgendamentoService {

    static final int OBSERVACOES_MAX = 1000;

    private final AgendamentoRepository agendamentoRepository;
    private final PetRepository         petRepository;
    private final ServicoRepository     servicoRepository;
    private final Clock                 relogio;

    public AgendamentoService(AgendamentoRepository agendamentoRepository,
                              PetRepository petRepository,
                              ServicoRepository servicoRepository) {
        this(agendamentoRepository, petRepository, servicoRepository, Clock.systemDefaultZone());
    }

    /** Construtor com relógio explícito (usado nos testes para fixar o "agora"). */
    public AgendamentoService(AgendamentoRepository agendamentoRepository,
                              PetRepository petRepository,
                              ServicoRepository servicoRepository,
                              Clock relogio) {
        this.agendamentoRepository = agendamentoRepository;
        this.petRepository = petRepository;
        this.servicoRepository = servicoRepository;
        this.relogio = relogio;
    }

    // ─── Consultas ─────────────────────────────────────────────

    public List<Agendamento> listar() {
        return agendamentoRepository.listarCompletos();
    }

    public List<Pet> listarPets() {
        return petRepository.listarComTutor();
    }

    public List<Servico> listarServicosAtivos() {
        return servicoRepository.listarAtivos();
    }

    public Optional<Agendamento> buscar(Long id) {
        return agendamentoRepository.buscarCompleto(id);
    }

    public LocalDateTime agora() {
        return LocalDateTime.now(relogio);
    }

    // ─── Criar / editar ────────────────────────────────────────

    /**
     * Valida e salva um agendamento (novo se {@code id} for null, edição caso contrário).
     *
     * @param servicoIds serviços escolhidos (ao menos um); repetidos são ignorados
     * @throws IllegalArgumentException com todas as mensagens de validação.
     */
    public Agendamento salvar(Long id, Long petId, LocalDateTime dataHora,
                              Collection<Long> servicoIds, String observacoes) {
        List<String> erros = new ArrayList<>();
        LocalDateTime agora = agora();

        Agendamento agendamento = null;
        if (id != null) {
            agendamento = agendamentoRepository.buscarCompleto(id)
                .orElseThrow(() -> new IllegalArgumentException("Agendamento não encontrado."));
            if (agendamento.getStatus() != StatusAgendamento.AGENDADO) {
                throw new IllegalArgumentException("Agendamentos " + descricaoStatus(agendamento.getStatus()).toLowerCase()
                    + "s não podem ser editados.");
            }
        }

        Pet pet = null;
        if (petId == null) {
            erros.add("Selecione o pet.");
        } else {
            pet = petRepository.buscarPorId(petId).orElse(null);
            if (pet == null) erros.add("O pet selecionado não existe mais.");
        }

        boolean horarioMudou = agendamento == null || !agendamento.getDataHora().equals(dataHora);
        if (dataHora == null) {
            erros.add("Informe a data e a hora.");
        } else if (horarioMudou && !dataHora.isAfter(agora)) {
            erros.add("A data e a hora precisam estar no futuro.");
        }

        // Serviços: os que o agendamento já tinha continuam aceitos mesmo se desativados depois.
        Set<Long> jaUsados = new HashSet<>();
        if (agendamento != null) {
            agendamento.getItens().forEach(i -> jaUsados.add(i.getServico().getId()));
        }
        List<Servico> servicos = new ArrayList<>();
        for (Long servicoId : new LinkedHashSet<>(servicoIds == null ? List.<Long>of() : servicoIds)) {
            Optional<Servico> servico = servicoRepository.buscarPorId(servicoId);
            if (servico.isEmpty()) {
                erros.add("Um dos serviços selecionados não existe mais.");
            } else if (!servico.get().isAtivo() && !jaUsados.contains(servicoId)) {
                erros.add("O serviço \"" + servico.get().getNome() + "\" está inativo.");
            } else {
                servicos.add(servico.get());
            }
        }
        if (servicos.isEmpty() && erros.stream().noneMatch(e -> e.contains("serviço"))) {
            erros.add("Selecione pelo menos um serviço.");
        }

        String obs = (observacoes == null || observacoes.isBlank()) ? null : observacoes.trim();
        if (obs != null && obs.length() > OBSERVACOES_MAX) {
            erros.add("As observações devem ter no máximo " + OBSERVACOES_MAX + " caracteres.");
        }

        if (erros.isEmpty()) {
            int duracao = servicos.stream().mapToInt(Servico::getDuracaoMinutos).sum();
            verificarConflito(pet, dataHora, duracao, id).ifPresent(erros::add);
        }

        if (!erros.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", erros));
        }

        if (agendamento == null) {
            agendamento = new Agendamento();
            agendamento.setStatus(StatusAgendamento.AGENDADO);
        }
        agendamento.setPet(pet);
        agendamento.setDataHora(dataHora);
        agendamento.setObservacoes(obs);
        atualizarItens(agendamento, servicos);

        return agendamentoRepository.salvar(agendamento);
    }

    /**
     * Mantém os itens dos serviços que continuam selecionados (com o preço já cobrado),
     * remove os desmarcados e adiciona os novos com o preço atual do serviço.
     */
    private static void atualizarItens(Agendamento agendamento, List<Servico> servicos) {
        Set<Long> selecionados = new HashSet<>();
        servicos.forEach(s -> selecionados.add(s.getId()));

        List<ItemAgendamento> itens = agendamento.getItens();
        itens.removeIf(i -> !selecionados.contains(i.getServico().getId()));

        Set<Long> existentes = new HashSet<>();
        itens.forEach(i -> existentes.add(i.getServico().getId()));
        for (Servico s : servicos) {
            if (!existentes.contains(s.getId())) {
                ItemAgendamento item = new ItemAgendamento();
                item.setAgendamento(agendamento);
                item.setServico(s);
                item.setPrecoCobrado(s.getPreco());
                itens.add(item);
            }
        }
        agendamento.setValorTotal(calcularTotal(agendamento));
    }

    /** Mensagem de conflito se o pet já tiver agendamento em aberto sobreposto ao horário. */
    private Optional<String> verificarConflito(Pet pet, LocalDateTime inicio, int duracao, Long idIgnorado) {
        LocalDateTime fim = inicio.plusMinutes(duracao);
        return agendamentoRepository.listarAgendadosDoPet(pet.getId()).stream()
            .filter(a -> !a.getId().equals(idIgnorado))
            .filter(a -> inicio.isBefore(termino(a)) && a.getDataHora().isBefore(fim))
            .findFirst()
            .map(a -> pet.getNome() + " já tem agendamento em "
                + FormatoUtil.DATA.format(a.getDataHora())
                + " das " + FormatoUtil.HORA.format(a.getDataHora())
                + " às " + FormatoUtil.HORA.format(termino(a)) + ".");
    }

    // ─── Mudança de status ─────────────────────────────────────

    /** Marca como concluído; só no dia do agendamento ou depois. */
    public Agendamento concluir(Long id) {
        Agendamento a = buscarAgendado(id, "concluído");
        if (a.getDataHora().toLocalDate().isAfter(agora().toLocalDate())) {
            throw new IllegalArgumentException("Só é possível concluir no dia do agendamento ou depois.");
        }
        a.setStatus(StatusAgendamento.CONCLUIDO);
        return agendamentoRepository.salvar(a);
    }

    /** Cancela um agendamento em aberto (o registro é mantido no histórico). */
    public Agendamento cancelar(Long id) {
        Agendamento a = buscarAgendado(id, "cancelado");
        a.setStatus(StatusAgendamento.CANCELADO);
        return agendamentoRepository.salvar(a);
    }

    private Agendamento buscarAgendado(Long id, String acao) {
        Agendamento a = agendamentoRepository.buscarCompleto(id)
            .orElseThrow(() -> new IllegalArgumentException("Agendamento não encontrado."));
        if (a.getStatus() != StatusAgendamento.AGENDADO) {
            throw new IllegalArgumentException("Este agendamento já está " + descricaoStatus(a.getStatus()).toLowerCase()
                + " e não pode ser " + acao + ".");
        }
        return a;
    }

    // ─── Cálculos e textos ─────────────────────────────────────

    public static BigDecimal calcularTotal(Agendamento a) {
        return a.getItens().stream()
            .map(ItemAgendamento::getPrecoCobrado)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public static int calcularDuracao(Agendamento a) {
        return a.getItens().stream().mapToInt(i -> i.getServico().getDuracaoMinutos()).sum();
    }

    public static LocalDateTime termino(Agendamento a) {
        return a.getDataHora().plusMinutes(calcularDuracao(a));
    }

    /** AGENDADO cujo horário já passou sem ter sido concluído. */
    public static boolean atrasado(Agendamento a, LocalDateTime agora) {
        return a.getStatus() == StatusAgendamento.AGENDADO && a.getDataHora().isBefore(agora);
    }

    public static String descricaoStatus(StatusAgendamento status) {
        return switch (status) {
            case AGENDADO  -> "Agendado";
            case CONCLUIDO -> "Concluído";
            case CANCELADO -> "Cancelado";
        };
    }

    /** "Banho, Tosa" — nomes dos serviços em ordem alfabética. */
    public static String nomesServicos(Agendamento a) {
        return a.getItens().stream()
            .map(i -> i.getServico().getNome())
            .sorted(TextoUtil.comparadorNomes())
            .reduce((x, y) -> x + ", " + y)
            .orElse("");
    }

    /** Data sugerida ao abrir um novo agendamento: amanhã. */
    public LocalDate sugestaoData() {
        return agora().toLocalDate().plusDays(1);
    }
}
