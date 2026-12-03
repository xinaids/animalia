package ifrs.ibiruba.animalia.controller;

import ifrs.ibiruba.animalia.model.*;
import ifrs.ibiruba.animalia.repository.AgendamentoRepository;
import ifrs.ibiruba.animalia.repository.PetRepository;
import ifrs.ibiruba.animalia.repository.ServicoRepository;
import ifrs.ibiruba.animalia.service.AgendamentoService;
import ifrs.ibiruba.animalia.util.Dialogos;
import ifrs.ibiruba.animalia.util.FormatoUtil;
import ifrs.ibiruba.animalia.util.TextoUtil;
import javafx.animation.PauseTransition;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.cell.CheckBoxListCell;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Predicate;

public class AgendamentoController {

    /** Períodos do filtro da lista. */
    public enum Periodo {
        A_PARTIR_DE_HOJE("A partir de hoje"),
        HOJE("Hoje"),
        PROXIMOS_7_DIAS("Próximos 7 dias"),
        ESTE_MES("Este mês"),
        ANTERIORES("Anteriores a hoje"),
        TODOS("Todos");

        private final String texto;
        Periodo(String texto) { this.texto = texto; }
        @Override public String toString() { return texto; }
    }

    /** Filtro de status; ATRASADOS = agendados cujo horário já passou. */
    public enum FiltroStatus {
        TODOS("Todos os status"),
        AGENDADOS("Agendados"),
        ATRASADOS("Atrasados"),
        CONCLUIDOS("Concluídos"),
        CANCELADOS("Cancelados");

        private final String texto;
        FiltroStatus(String texto) { this.texto = texto; }
        @Override public String toString() { return texto; }
    }

    // Lista
    @FXML private Label     totalLabel;
    @FXML private Label     avisoLabel;
    @FXML private Button    novoButton;
    @FXML private TextField buscaField;
    @FXML private ComboBox<Periodo>      periodoCombo;
    @FXML private ComboBox<FiltroStatus> statusFiltroCombo;
    @FXML private TableView<Agendamento>                  tabela;
    @FXML private TableColumn<Agendamento, LocalDateTime> dataHoraColuna;
    @FXML private TableColumn<Agendamento, String>        petColuna;
    @FXML private TableColumn<Agendamento, String>        tutorColuna;
    @FXML private TableColumn<Agendamento, String>        servicosColuna;
    @FXML private TableColumn<Agendamento, BigDecimal>    valorColuna;
    @FXML private TableColumn<Agendamento, Agendamento>   statusColuna;
    @FXML private Label     vazioLabel;
    @FXML private Button    editarButton;
    @FXML private Button    concluirButton;
    @FXML private Button    cancelarAgendamentoButton;
    @FXML private Label     statusLabel;

    // Formulário
    @FXML private VBox      formPainel;
    @FXML private Label     formTituloLabel;
    @FXML private ComboBox<Pet> petCombo;
    @FXML private DatePicker dataPicker;
    @FXML private ComboBox<String> horaCombo;
    @FXML private ListView<Servico> servicosList;
    @FXML private Label     resumoLabel;
    @FXML private TextArea  observacoesField;
    @FXML private Label     mensagemLabel;
    @FXML private Button    fecharFormButton;
    @FXML private Button    salvarButton;

    private final AgendamentoRepository agendamentoRepository = new AgendamentoRepository();
    private final AgendamentoService    service = new AgendamentoService(
        agendamentoRepository, new PetRepository(), new ServicoRepository());

    private final ObservableList<Agendamento> agendamentos = FXCollections.observableArrayList();
    private final FilteredList<Agendamento>   filtrados    = new FilteredList<>(agendamentos);
    private final ObservableList<Pet>         pets         = FXCollections.observableArrayList();
    private final PauseTransition             limparStatus = new PauseTransition(Duration.seconds(4));

    /** Marcação de cada serviço do formulário, por id do serviço. */
    private final Map<Long, BooleanProperty> servicoMarcado = new HashMap<>();
    /** Serviços inativos exibidos só porque o agendamento em edição já os usa. */
    private final Set<Long> servicosInativosDoAgendamento = new HashSet<>();

    /** null = criando; caso contrário, id do agendamento em edição. */
    private Long idEmEdicao;

    @FXML
    public void initialize() {
        configurarColunas();
        configurarFiltro();
        configurarFormulario();
        configurarBindings();
        limparStatus.setOnFinished(e -> statusLabel.setText(""));
        carregar(null);
    }

    // ─── Configuração ──────────────────────────────────────────

    private void configurarColunas() {
        dataHoraColuna.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().getDataHora()));
        petColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPet().getNome()));
        tutorColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPet().getTutor().getNome()));
        servicosColuna.setCellValueFactory(c -> new SimpleStringProperty(AgendamentoService.nomesServicos(c.getValue())));
        valorColuna.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().getValorTotal()));
        statusColuna.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue()));

        Comparator<String> nomes = TextoUtil.comparadorNomes();
        petColuna.setComparator(nomes);
        tutorColuna.setComparator(nomes);
        servicosColuna.setComparator(nomes);
        statusColuna.setComparator(Comparator.comparing(this::textoStatus, nomes));

        dataHoraColuna.setCellFactory(col -> celula(FormatoUtil::dataHora));
        valorColuna.setCellFactory(col -> celula(FormatoUtil::moeda));

        // Status com cor: agendado (verde-azulado), atrasado (laranja), concluído (cinza), cancelado (vermelho).
        statusColuna.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Agendamento a, boolean vazio) {
                super.updateItem(a, vazio);
                if (vazio || a == null) {
                    setText(null);
                    setStyle("");
                    return;
                }
                setText(textoStatus(a));
                String cor = switch (a.getStatus()) {
                    case AGENDADO  -> AgendamentoService.atrasado(a, service.agora()) ? "#d97706" : "#1f7a6e";
                    case CONCLUIDO -> "#6c757d";
                    case CANCELADO -> "#dc3545";
                };
                setStyle("-fx-text-fill: " + cor + "; -fx-font-weight: bold;");
            }
        });

        tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        // Duplo clique edita (se ainda estiver agendado).
        tabela.setRowFactory(tv -> {
            TableRow<Agendamento> linha = new TableRow<>();
            linha.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !linha.isEmpty()
                        && linha.getItem().getStatus() == StatusAgendamento.AGENDADO) {
                    editar();
                }
            });
            return linha;
        });
    }

    private String textoStatus(Agendamento a) {
        return AgendamentoService.atrasado(a, service.agora())
            ? "Atrasado"
            : AgendamentoService.descricaoStatus(a.getStatus());
    }

    private void configurarFiltro() {
        periodoCombo.getItems().setAll(Periodo.values());
        periodoCombo.setValue(Periodo.A_PARTIR_DE_HOJE);
        statusFiltroCombo.getItems().setAll(FiltroStatus.values());
        statusFiltroCombo.setValue(FiltroStatus.TODOS);

        filtrados.predicateProperty().bind(Bindings.createObjectBinding(
            () -> criarFiltro(buscaField.getText(), periodoCombo.getValue(), statusFiltroCombo.getValue(), service.agora()),
            buscaField.textProperty(), periodoCombo.valueProperty(), statusFiltroCombo.valueProperty()));

        SortedList<Agendamento> ordenados = new SortedList<>(filtrados);
        ordenados.comparatorProperty().bind(tabela.comparatorProperty());
        tabela.setItems(ordenados);
    }

    /** Busca por pet, tutor ou serviço (ignorando acentos), com filtro de período e status. */
    public static Predicate<Agendamento> criarFiltro(String busca, Periodo periodo, FiltroStatus status,
                                                     LocalDateTime agora) {
        String termo = TextoUtil.paraBusca(busca);
        LocalDate hoje = agora.toLocalDate();
        return a -> {
            LocalDate dia = a.getDataHora().toLocalDate();
            boolean noPeriodo = switch (periodo == null ? Periodo.TODOS : periodo) {
                case A_PARTIR_DE_HOJE -> !dia.isBefore(hoje);
                case HOJE             -> dia.equals(hoje);
                case PROXIMOS_7_DIAS  -> !dia.isBefore(hoje) && dia.isBefore(hoje.plusDays(7));
                case ESTE_MES         -> !dia.isBefore(hoje.withDayOfMonth(1))
                                         && !dia.isAfter(hoje.with(TemporalAdjusters.lastDayOfMonth()));
                case ANTERIORES       -> dia.isBefore(hoje);
                case TODOS            -> true;
            };
            boolean atrasado = AgendamentoService.atrasado(a, agora);
            boolean noStatus = switch (status == null ? FiltroStatus.TODOS : status) {
                case TODOS      -> true;
                case AGENDADOS  -> a.getStatus() == StatusAgendamento.AGENDADO;
                case ATRASADOS  -> atrasado;
                case CONCLUIDOS -> a.getStatus() == StatusAgendamento.CONCLUIDO;
                case CANCELADOS -> a.getStatus() == StatusAgendamento.CANCELADO;
            };
            // "Atrasados" ignora o período: o objetivo é achar o que ficou pendente.
            if (status == FiltroStatus.ATRASADOS) noPeriodo = true;

            boolean naBusca = termo.isEmpty()
                || TextoUtil.paraBusca(a.getPet().getNome()).contains(termo)
                || TextoUtil.paraBusca(a.getPet().getTutor().getNome()).contains(termo)
                || TextoUtil.paraBusca(AgendamentoService.nomesServicos(a)).contains(termo);
            return noPeriodo && noStatus && naBusca;
        };
    }

    private void configurarFormulario() {
        petCombo.setItems(pets);
        petCombo.setConverter(new StringConverter<>() {
            @Override public String toString(Pet p) {
                return p == null ? "" : p.getNome() + " (" + p.getTutor().getNome() + ")";
            }
            @Override public Pet fromString(String s) { return null; }
        });

        FormatoUtil.configurarDatePicker(dataPicker);
        dataPicker.setDayCellFactory(picker -> new DateCell() {
            @Override
            public void updateItem(LocalDate data, boolean vazio) {
                super.updateItem(data, vazio);
                setDisable(vazio || data.isBefore(service.agora().toLocalDate()));
            }
        });

        // Horários sugeridos de 30 em 30 minutos; também aceita digitar (ex.: 9:15).
        List<String> horarios = new ArrayList<>();
        for (LocalTime t = LocalTime.of(7, 0); !t.isAfter(LocalTime.of(20, 0)); t = t.plusMinutes(30)) {
            horarios.add(FormatoUtil.HORA.format(t));
        }
        horaCombo.getItems().setAll(horarios);

        servicosList.setCellFactory(CheckBoxListCell.forListView(
            s -> servicoMarcado.computeIfAbsent(s.getId(), id -> {
                BooleanProperty marcado = new SimpleBooleanProperty(false);
                marcado.addListener((obs, antes, agora) -> atualizarResumo());
                return marcado;
            }),
            new StringConverter<>() {
                @Override public String toString(Servico s) {
                    if (s == null) return "";
                    String texto = s.getNome() + "  ·  " + FormatoUtil.moeda(s.getPreco())
                        + "  ·  " + FormatoUtil.duracao(s.getDuracaoMinutos());
                    return servicosInativosDoAgendamento.contains(s.getId()) ? texto + "  (inativo)" : texto;
                }
                @Override public Servico fromString(String s) { return null; }
            }));

        dataPicker.getEditor().textProperty().addListener((o, a, n) -> atualizarResumo());
        horaCombo.getEditor().textProperty().addListener((o, a, n) -> atualizarResumo());
    }

    private void configurarBindings() {
        var selecionado = tabela.getSelectionModel().selectedItemProperty();
        var naoEditavel = Bindings.createBooleanBinding(
            () -> selecionado.get() == null || selecionado.get().getStatus() != StatusAgendamento.AGENDADO,
            selecionado);
        editarButton.disableProperty().bind(naoEditavel);
        concluirButton.disableProperty().bind(naoEditavel);
        cancelarAgendamentoButton.disableProperty().bind(naoEditavel);

        // Sem pets não há como agendar (a falta de serviços ativos é avisada no topo).
        novoButton.disableProperty().bind(Bindings.isEmpty(pets));

        totalLabel.textProperty().bind(Bindings.createStringBinding(() -> {
            int exibidos = filtrados.size();
            int total = agendamentos.size();
            String texto = exibidos + (exibidos == 1 ? " agendamento exibido" : " agendamentos exibidos");
            return exibidos == total ? texto : texto + " de " + total;
        }, filtrados, agendamentos));

        vazioLabel.textProperty().bind(Bindings.when(Bindings.isEmpty(agendamentos))
            .then("Nenhum agendamento cadastrado.")
            .otherwise("Nenhum agendamento para o filtro atual."));

        salvarButton.disableProperty().bind(
            petCombo.valueProperty().isNull()
                .or(dataPicker.getEditor().textProperty().isEmpty())
                .or(horaCombo.getEditor().textProperty().isEmpty()));

        // Enter salva e Esc fecha somente com o formulário aberto.
        salvarButton.defaultButtonProperty().bind(formPainel.visibleProperty());
        fecharFormButton.cancelButtonProperty().bind(formPainel.visibleProperty());
        formPainel.managedProperty().bind(formPainel.visibleProperty());
    }

    // ─── Ações da lista ────────────────────────────────────────

    @FXML
    private void novo() {
        idEmEdicao = null;
        formTituloLabel.setText("Novo agendamento");
        petCombo.setValue(null);
        dataPicker.setValue(service.sugestaoData());
        horaCombo.setValue(null);
        horaCombo.getEditor().setText("09:00");
        observacoesField.clear();
        prepararServicos(service.listarServicosAtivos(), Set.of());
        abrirFormulario();
    }

    @FXML
    private void editar() {
        Agendamento selecionado = tabela.getSelectionModel().getSelectedItem();
        if (selecionado == null || selecionado.getStatus() != StatusAgendamento.AGENDADO) return;

        idEmEdicao = selecionado.getId();
        formTituloLabel.setText("Editar agendamento");
        petCombo.setValue(pets.stream()
            .filter(p -> p.getId().equals(selecionado.getPet().getId()))
            .findFirst().orElse(null));
        dataPicker.setValue(selecionado.getDataHora().toLocalDate());
        horaCombo.setValue(null);
        horaCombo.getEditor().setText(FormatoUtil.HORA.format(selecionado.getDataHora()));
        observacoesField.setText(Objects.requireNonNullElse(selecionado.getObservacoes(), ""));

        // Serviços ativos + os que o agendamento já usa (mesmo que desativados depois).
        List<Servico> disponiveis = new ArrayList<>(service.listarServicosAtivos());
        Set<Long> marcados = new HashSet<>();
        for (ItemAgendamento item : selecionado.getItens()) {
            Servico s = item.getServico();
            marcados.add(s.getId());
            if (disponiveis.stream().noneMatch(d -> d.getId().equals(s.getId()))) {
                disponiveis.add(s);
            }
        }
        prepararServicos(disponiveis, marcados);
        abrirFormulario();
    }

    @FXML
    private void concluir() {
        Agendamento a = tabela.getSelectionModel().getSelectedItem();
        if (a == null) return;
        boolean confirmado = Dialogos.confirmar(Alert.AlertType.CONFIRMATION, "Concluir agendamento",
            "Concluir o agendamento de " + a.getPet().getNome() + "?",
            FormatoUtil.dataHora(a.getDataHora()) + " — " + AgendamentoService.nomesServicos(a)
                + "\nDepois de concluído, o agendamento não pode mais ser alterado.",
            "Concluir", "Voltar");
        if (confirmado) {
            mudarStatus(() -> service.concluir(a.getId()), "concluído");
        }
    }

    @FXML
    private void cancelarAgendamento() {
        Agendamento a = tabela.getSelectionModel().getSelectedItem();
        if (a == null) return;
        boolean confirmado = Dialogos.confirmar(Alert.AlertType.WARNING, "Cancelar agendamento",
            "Cancelar o agendamento de " + a.getPet().getNome() + "?",
            FormatoUtil.dataHora(a.getDataHora()) + " — " + AgendamentoService.nomesServicos(a)
                + "\nO agendamento continua no histórico como cancelado e o horário fica livre.",
            "Cancelar agendamento", "Voltar");
        if (confirmado) {
            mudarStatus(() -> service.cancelar(a.getId()), "cancelado");
        }
    }

    private void mudarStatus(java.util.function.Supplier<Agendamento> acao, String descricao) {
        try {
            Agendamento a = acao.get();
            if (Objects.equals(idEmEdicao, a.getId())) {
                fecharFormulario();
            }
            carregar(a.getId());
            mostrarStatus("Agendamento " + descricao + ".");
        } catch (IllegalArgumentException e) {
            Dialogos.erro("Não foi possível alterar o agendamento", e.getMessage());
            carregar(null);
        } catch (Exception e) {
            Dialogos.erro("Erro ao alterar o agendamento", e.getMessage());
            carregar(null);
        }
    }

    // ─── Ações do formulário ───────────────────────────────────

    @FXML
    private void salvar() {
        mensagemLabel.setText("");
        try {
            boolean novo = idEmEdicao == null;
            Pet pet = petCombo.getValue();
            Agendamento salvo = service.salvar(idEmEdicao,
                pet == null ? null : pet.getId(), lerDataHora(), servicosMarcados(), observacoesField.getText());

            // Garante que o agendamento salvo apareça na lista.
            buscaField.clear();
            periodoCombo.setValue(Periodo.A_PARTIR_DE_HOJE);
            statusFiltroCombo.setValue(FiltroStatus.TODOS);
            fecharFormulario();
            carregar(salvo.getId());
            mostrarStatus("Agendamento " + (novo ? "criado" : "atualizado") + " para "
                + FormatoUtil.dataHora(salvo.getDataHora()) + ".");
        } catch (IllegalArgumentException e) {
            mensagemLabel.setText(e.getMessage());
        } catch (Exception e) {
            mensagemLabel.setText("Não foi possível salvar o agendamento: " + e.getMessage());
        }
    }

    @FXML
    private void fecharForm() {
        fecharFormulario();
    }

    /** Junta data e hora do formulário; mensagens de erro claras para cada parte. */
    private LocalDateTime lerDataHora() {
        LocalDate data = FormatoUtil.lerData(dataPicker, "Data");
        LocalTime hora = FormatoUtil.lerHora(horaCombo.getEditor().getText());
        if (hora == null) {
            throw new IllegalArgumentException("Hora inválida. Use o formato hh:mm (ex.: 09:30).");
        }
        return data == null ? null : LocalDateTime.of(data, hora);
    }

    private List<Long> servicosMarcados() {
        return servicosList.getItems().stream()
            .map(Servico::getId)
            .filter(id -> servicoMarcado.containsKey(id) && servicoMarcado.get(id).get())
            .toList();
    }

    private void prepararServicos(List<Servico> servicos, Set<Long> marcados) {
        servicoMarcado.clear();
        servicosInativosDoAgendamento.clear();
        servicos.stream().filter(s -> !s.isAtivo()).forEach(s -> servicosInativosDoAgendamento.add(s.getId()));
        List<Servico> ordenados = new ArrayList<>(servicos);
        ordenados.sort(Comparator.comparing(Servico::getNome, TextoUtil.comparadorNomes()));
        servicosList.getItems().setAll(ordenados);
        // Cria as marcações já com o estado inicial (as células as reutilizam).
        for (Servico s : ordenados) {
            BooleanProperty marcado = new SimpleBooleanProperty(marcados.contains(s.getId()));
            marcado.addListener((obs, antes, agora) -> atualizarResumo());
            servicoMarcado.put(s.getId(), marcado);
        }
        servicosList.refresh();
        atualizarResumo();
    }

    /** Mostra total, duração e horário de término conforme os serviços marcados. */
    private void atualizarResumo() {
        List<Servico> marcados = servicosList.getItems().stream()
            .filter(s -> servicoMarcado.containsKey(s.getId()) && servicoMarcado.get(s.getId()).get())
            .toList();
        if (marcados.isEmpty()) {
            resumoLabel.setText("Selecione ao menos um serviço.");
            return;
        }
        BigDecimal total = marcados.stream().map(Servico::getPreco).reduce(BigDecimal.ZERO, BigDecimal::add);
        int minutos = marcados.stream().mapToInt(Servico::getDuracaoMinutos).sum();
        String texto = "Total: " + FormatoUtil.moeda(total) + "  ·  Duração: " + FormatoUtil.duracao(minutos);

        LocalTime inicio = FormatoUtil.lerHora(horaCombo.getEditor().getText());
        if (inicio != null) {
            texto += "  ·  Término: " + FormatoUtil.HORA.format(inicio.plusMinutes(minutos));
        }
        if (idEmEdicao != null) {
            texto += "\nServiços já agendados mantêm o preço da época.";
        }
        resumoLabel.setText(texto);
    }

    // ─── Auxiliares ────────────────────────────────────────────

    /** Recarrega agendamentos e pets; se informado, seleciona o agendamento com esse id. */
    private void carregar(Long idParaSelecionar) {
        try {
            pets.setAll(service.listarPets());
            agendamentos.setAll(service.listar());
            tabela.refresh();
        } catch (Exception e) {
            Dialogos.erro("Erro ao carregar agendamentos", e.getMessage());
            return;
        }
        atualizarAviso();

        if (idParaSelecionar != null) {
            tabela.getItems().stream()
                .filter(a -> a.getId().equals(idParaSelecionar))
                .findFirst()
                .ifPresent(a -> {
                    tabela.getSelectionModel().select(a);
                    tabela.scrollTo(a);
                });
        }
    }

    /** Avisos no topo: falta de pets/serviços ou agendamentos atrasados. */
    private void atualizarAviso() {
        String aviso = null;
        if (pets.isEmpty()) {
            aviso = "Cadastre um pet antes de criar agendamentos (menu Cadastros → Pets).";
        } else if (service.listarServicosAtivos().isEmpty()) {
            aviso = "Não há serviços ativos. Cadastre ou ative um serviço (menu Cadastros → Serviços).";
        } else {
            long atrasados = agendamentos.stream().filter(a -> AgendamentoService.atrasado(a, service.agora())).count();
            if (atrasados > 0) {
                aviso = atrasados + (atrasados == 1 ? " agendamento atrasado" : " agendamentos atrasados")
                    + ": conclua ou cancele (filtro de status → Atrasados).";
            }
        }
        avisoLabel.setText(aviso == null ? "" : aviso);
        avisoLabel.setVisible(aviso != null);
        avisoLabel.setManaged(aviso != null);
    }

    private void abrirFormulario() {
        mensagemLabel.setText("");
        formPainel.setVisible(true);
        petCombo.requestFocus();
    }

    private void fecharFormulario() {
        formPainel.setVisible(false);
        idEmEdicao = null;
        mensagemLabel.setText("");
    }

    private void mostrarStatus(String texto) {
        statusLabel.setText(texto);
        limparStatus.playFromStart();
    }

    private static <T> TableCell<Agendamento, T> celula(java.util.function.Function<T, String> formato) {
        return new TableCell<>() {
            @Override
            protected void updateItem(T valor, boolean vazio) {
                super.updateItem(valor, vazio);
                setText(vazio || valor == null ? null : formato.apply(valor));
            }
        };
    }
}
