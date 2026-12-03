package ifrs.ibiruba.animalia.controller;

import ifrs.ibiruba.animalia.model.Pet;
import ifrs.ibiruba.animalia.model.Tutor;
import ifrs.ibiruba.animalia.repository.PetRepository;
import ifrs.ibiruba.animalia.repository.TutorRepository;
import ifrs.ibiruba.animalia.service.PetService;
import ifrs.ibiruba.animalia.util.Dialogos;
import ifrs.ibiruba.animalia.util.TextoUtil;
import javafx.animation.PauseTransition;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import javafx.util.StringConverter;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

public class PetController {

    private static final String TODAS_ESPECIES = "Todas as espécies";
    private static final DateTimeFormatter FORMATO_DATA =
        DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);

    // Lista
    @FXML private Label     totalLabel;
    @FXML private Label     semTutoresLabel;
    @FXML private Button    novoButton;
    @FXML private TextField buscaField;
    @FXML private ComboBox<String> especieFiltroCombo;
    @FXML private TableView<Pet>              tabela;
    @FXML private TableColumn<Pet, String>    nomeColuna;
    @FXML private TableColumn<Pet, String>    especieColuna;
    @FXML private TableColumn<Pet, String>    racaColuna;
    @FXML private TableColumn<Pet, LocalDate> idadeColuna;
    @FXML private TableColumn<Pet, String>    tutorColuna;
    @FXML private Label     vazioLabel;
    @FXML private Button    editarButton;
    @FXML private Button    excluirButton;
    @FXML private Label     statusLabel;

    // Formulário
    @FXML private VBox      formPainel;
    @FXML private Label     formTituloLabel;
    @FXML private TextField nomeField;
    @FXML private ComboBox<String> especieCombo;
    @FXML private TextField racaField;
    @FXML private DatePicker nascimentoPicker;
    @FXML private ComboBox<Tutor> tutorCombo;
    @FXML private Label     mensagemLabel;
    @FXML private Button    cancelarButton;
    @FXML private Button    salvarButton;

    private final PetRepository   petRepository   = new PetRepository();
    private final PetService      petService      = new PetService(petRepository, new TutorRepository());

    private final ObservableList<Pet>   pets      = FXCollections.observableArrayList();
    private final ObservableList<Tutor> tutores   = FXCollections.observableArrayList();
    private final FilteredList<Pet>     filtrados = new FilteredList<>(pets);
    private final PauseTransition       limparStatus = new PauseTransition(Duration.seconds(4));

    /** null = cadastrando um novo pet; caso contrário, id do pet em edição. */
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
        nomeColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNome()));
        especieColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEspecie()));
        racaColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRaca()));
        idadeColuna.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().getDataNascimento()));
        tutorColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getTutor().getNome()));

        Comparator<String> nomes = TextoUtil.comparadorNomes();
        nomeColuna.setComparator(nomes);
        especieColuna.setComparator(nomes);
        racaColuna.setComparator(nomes);
        tutorColuna.setComparator(nomes);

        // Mostra a idade; ordenação crescente = mais novo primeiro, sem data no fim.
        idadeColuna.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(LocalDate nascimento, boolean vazio) {
                super.updateItem(nascimento, vazio);
                setText(vazio ? null : PetService.formatarIdade(nascimento, LocalDate.now()));
            }
        });
        idadeColuna.setComparator(Comparator.nullsLast(Comparator.reverseOrder()));

        tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        // Duplo clique abre a edição.
        tabela.setRowFactory(tv -> {
            TableRow<Pet> linha = new TableRow<>();
            linha.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !linha.isEmpty()) {
                    editar();
                }
            });
            return linha;
        });
    }

    private void configurarFiltro() {
        especieFiltroCombo.getItems().setAll(TODAS_ESPECIES);
        especieFiltroCombo.setValue(TODAS_ESPECIES);

        filtrados.predicateProperty().bind(Bindings.createObjectBinding(
            () -> criarFiltro(buscaField.getText(), especieFiltroCombo.getValue()),
            buscaField.textProperty(), especieFiltroCombo.valueProperty()));

        SortedList<Pet> ordenados = new SortedList<>(filtrados);
        ordenados.comparatorProperty().bind(tabela.comparatorProperty());
        tabela.setItems(ordenados);
    }

    /**
     * Busca por nome, espécie, raça ou tutor (ignorando acentos) e, opcionalmente,
     * restringe a uma espécie. {@code especie} null ou "Todas as espécies" não filtra.
     */
    public static Predicate<Pet> criarFiltro(String busca, String especie) {
        String termo = TextoUtil.paraBusca(busca);
        boolean todas = especie == null || TODAS_ESPECIES.equals(especie);
        return p -> (todas || Objects.equals(p.getEspecie(), especie))
            && (termo.isEmpty()
                || TextoUtil.paraBusca(p.getNome()).contains(termo)
                || TextoUtil.paraBusca(p.getEspecie()).contains(termo)
                || TextoUtil.paraBusca(p.getRaca()).contains(termo)
                || (p.getTutor() != null && TextoUtil.paraBusca(p.getTutor().getNome()).contains(termo)));
    }

    private void configurarFormulario() {
        especieCombo.getItems().setAll(PetService.ESPECIES);

        tutorCombo.setItems(tutores);
        tutorCombo.setConverter(new StringConverter<>() {
            @Override public String toString(Tutor t) {
                return t == null ? "" : t.getNome() + (t.getCpf() == null ? "" : " — " + t.getCpf());
            }
            @Override public Tutor fromString(String s) { return null; }
        });

        nascimentoPicker.setConverter(new StringConverter<>() {
            @Override public String toString(LocalDate d) {
                return d == null ? "" : FORMATO_DATA.format(d);
            }
            @Override public LocalDate fromString(String s) {
                try {
                    return (s == null || s.isBlank()) ? null : LocalDate.parse(s.trim(), FORMATO_DATA);
                } catch (DateTimeParseException e) {
                    return null; // texto inválido é tratado ao salvar (lerDataNascimento)
                }
            }
        });
        nascimentoPicker.setPromptText("dd/mm/aaaa");
        // Datas futuras ficam desabilitadas no calendário.
        nascimentoPicker.setDayCellFactory(picker -> new DateCell() {
            @Override
            public void updateItem(LocalDate data, boolean vazio) {
                super.updateItem(data, vazio);
                setDisable(vazio || data.isAfter(LocalDate.now()));
            }
        });
    }

    private void configurarBindings() {
        var selecionado = tabela.getSelectionModel().selectedItemProperty();
        editarButton.disableProperty().bind(selecionado.isNull());
        excluirButton.disableProperty().bind(selecionado.isNull());

        // Sem tutores cadastrados não há como cadastrar pets.
        novoButton.disableProperty().bind(Bindings.isEmpty(tutores));
        semTutoresLabel.visibleProperty().bind(Bindings.isEmpty(tutores));
        semTutoresLabel.managedProperty().bind(semTutoresLabel.visibleProperty());

        totalLabel.textProperty().bind(Bindings.createStringBinding(() -> {
            int exibidos = filtrados.size();
            int total = pets.size();
            String texto = exibidos + (exibidos == 1 ? " pet exibido" : " pets exibidos");
            return exibidos == total ? texto : texto + " de " + total;
        }, filtrados, pets));

        vazioLabel.textProperty().bind(Bindings.when(Bindings.isEmpty(pets))
            .then("Nenhum pet cadastrado.")
            .otherwise("Nenhum pet encontrado para o filtro atual."));

        salvarButton.disableProperty().bind(
            nomeField.textProperty().isEmpty()
                .or(especieCombo.getEditor().textProperty().isEmpty())
                .or(tutorCombo.valueProperty().isNull()));

        // Enter salva e Esc cancela somente com o formulário aberto.
        salvarButton.defaultButtonProperty().bind(formPainel.visibleProperty());
        cancelarButton.cancelButtonProperty().bind(formPainel.visibleProperty());
        formPainel.managedProperty().bind(formPainel.visibleProperty());
    }

    // ─── Ações da lista ────────────────────────────────────────

    @FXML
    private void novo() {
        idEmEdicao = null;
        formTituloLabel.setText("Novo pet");
        nomeField.clear();
        especieCombo.setValue(null);
        especieCombo.getEditor().clear();
        racaField.clear();
        nascimentoPicker.setValue(null);
        nascimentoPicker.getEditor().clear();
        tutorCombo.setValue(null);
        abrirFormulario();
    }

    @FXML
    private void editar() {
        Pet p = tabela.getSelectionModel().getSelectedItem();
        if (p == null) return;

        idEmEdicao = p.getId();
        formTituloLabel.setText("Editar pet");
        nomeField.setText(p.getNome());
        especieCombo.setValue(p.getEspecie());
        especieCombo.getEditor().setText(Objects.requireNonNullElse(p.getEspecie(), ""));
        racaField.setText(Objects.requireNonNullElse(p.getRaca(), ""));
        nascimentoPicker.setValue(p.getDataNascimento());
        tutorCombo.setValue(tutores.stream()
            .filter(t -> t.getId().equals(p.getTutor().getId()))
            .findFirst().orElse(null));
        abrirFormulario();
    }

    @FXML
    private void excluir() {
        Pet p = tabela.getSelectionModel().getSelectedItem();
        if (p == null) return;

        // Pet com agendamentos: Dialogos mostra o aviso de exclusão bloqueada.
        // Confirmação: Excluir pet "Rex (Ana Souza)"?
        String descricao = p.getNome() + " (" + p.getTutor().getNome() + ")";
        boolean excluido = Dialogos.excluirComConfirmacao(
            petRepository, p.getId(), "pet", descricao, () -> carregar(null));
        if (excluido) {
            if (Objects.equals(idEmEdicao, p.getId())) {
                fecharFormulario();
            }
            mostrarStatus("Pet \"" + p.getNome() + "\" excluído.");
        }
    }

    // ─── Ações do formulário ───────────────────────────────────

    @FXML
    private void salvar() {
        mensagemLabel.setText("");
        try {
            boolean novo = idEmEdicao == null;
            Tutor tutor = tutorCombo.getValue();
            Pet salvo = petService.salvar(idEmEdicao,
                nomeField.getText(), especieCombo.getEditor().getText(), racaField.getText(),
                lerDataNascimento(), tutor == null ? null : tutor.getId());

            // Garante que o pet salvo apareça na lista.
            buscaField.clear();
            especieFiltroCombo.setValue(TODAS_ESPECIES);
            fecharFormulario();
            carregar(salvo.getId());
            mostrarStatus("Pet \"" + salvo.getNome() + "\" " + (novo ? "cadastrado." : "atualizado."));
        } catch (IllegalArgumentException e) {
            mensagemLabel.setText(e.getMessage());
        } catch (Exception e) {
            mensagemLabel.setText("Não foi possível salvar o pet: " + e.getMessage());
        }
    }

    @FXML
    private void cancelar() {
        fecharFormulario();
    }

    /** Lê a data digitada (ou escolhida no calendário); vazio = sem data. */
    private LocalDate lerDataNascimento() {
        String texto = nascimentoPicker.getEditor().getText();
        if (texto == null || texto.isBlank()) {
            return nascimentoPicker.getValue();
        }
        try {
            return LocalDate.parse(texto.trim(), FORMATO_DATA);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Data de nascimento inválida. Use o formato dd/mm/aaaa.");
        }
    }

    // ─── Auxiliares ────────────────────────────────────────────

    /** Recarrega pets, tutores e espécies do filtro; se informado, seleciona o pet com esse id. */
    private void carregar(Long idParaSelecionar) {
        try {
            tutores.setAll(petService.listarTutores());
            pets.setAll(petService.listar());
        } catch (Exception e) {
            Dialogos.erro("Erro ao carregar pets", e.getMessage());
            return;
        }
        atualizarEspeciesDoFiltro();

        if (idParaSelecionar != null) {
            tabela.getItems().stream()
                .filter(p -> p.getId().equals(idParaSelecionar))
                .findFirst()
                .ifPresent(p -> {
                    tabela.getSelectionModel().select(p);
                    tabela.scrollTo(p);
                });
        }
    }

    /** O filtro oferece apenas as espécies que existem nos pets cadastrados. */
    private void atualizarEspeciesDoFiltro() {
        String selecionada = especieFiltroCombo.getValue();
        List<String> opcoes = new ArrayList<>();
        opcoes.add(TODAS_ESPECIES);
        pets.stream().map(Pet::getEspecie).filter(Objects::nonNull).distinct()
            .sorted(TextoUtil.comparadorNomes()).forEach(opcoes::add);
        especieFiltroCombo.getItems().setAll(opcoes);
        especieFiltroCombo.setValue(opcoes.contains(selecionada) ? selecionada : TODAS_ESPECIES);
    }

    private void abrirFormulario() {
        mensagemLabel.setText("");
        formPainel.setVisible(true);
        nomeField.requestFocus();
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
}
