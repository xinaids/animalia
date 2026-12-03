package ifrs.ibiruba.animalia.controller;

import ifrs.ibiruba.animalia.model.Tutor;
import ifrs.ibiruba.animalia.repository.TutorRepository;
import ifrs.ibiruba.animalia.service.TutorService;
import ifrs.ibiruba.animalia.util.Dialogos;
import ifrs.ibiruba.animalia.util.TextoUtil;
import ifrs.ibiruba.animalia.util.ValidacaoUtil;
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

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

public class TutorController {

    // Lista
    @FXML private Label     totalLabel;
    @FXML private Button    novoButton;
    @FXML private TextField buscaField;
    @FXML private TableView<Tutor>            tabela;
    @FXML private TableColumn<Tutor, String>  nomeColuna;
    @FXML private TableColumn<Tutor, String>  cpfColuna;
    @FXML private TableColumn<Tutor, String>  telefoneColuna;
    @FXML private TableColumn<Tutor, String>  emailColuna;
    @FXML private TableColumn<Tutor, Long>    petsColuna;
    @FXML private Label     vazioLabel;
    @FXML private Button    editarButton;
    @FXML private Button    excluirButton;
    @FXML private Label     statusLabel;

    // Formulário
    @FXML private VBox      formPainel;
    @FXML private Label     formTituloLabel;
    @FXML private TextField nomeField;
    @FXML private TextField cpfField;
    @FXML private TextField telefoneField;
    @FXML private TextField emailField;
    @FXML private Label     mensagemLabel;
    @FXML private Button    cancelarButton;
    @FXML private Button    salvarButton;

    private final TutorRepository tutorRepository = new TutorRepository();
    private final TutorService    tutorService    = new TutorService(tutorRepository);

    private final ObservableList<Tutor> tutores   = FXCollections.observableArrayList();
    private final FilteredList<Tutor>   filtrados = new FilteredList<>(tutores);
    private final PauseTransition       limparStatus = new PauseTransition(Duration.seconds(4));

    /** id do tutor → quantidade de pets. */
    private Map<Long, Long> petsPorTutor = new HashMap<>();

    /** null = cadastrando um novo tutor; caso contrário, id do tutor em edição. */
    private Long idEmEdicao;

    @FXML
    public void initialize() {
        configurarColunas();
        configurarFiltro();
        configurarBindings();
        configurarFormatacaoAutomatica();
        limparStatus.setOnFinished(e -> statusLabel.setText(""));
        carregar(null);
    }

    // ─── Configuração ──────────────────────────────────────────

    private void configurarColunas() {
        nomeColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNome()));
        cpfColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCpf()));
        telefoneColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getTelefone()));
        emailColuna.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEmail()));
        petsColuna.setCellValueFactory(c ->
            new SimpleObjectProperty<>(petsPorTutor.getOrDefault(c.getValue().getId(), 0L)));

        nomeColuna.setComparator(TextoUtil.comparadorNomes());
        emailColuna.setComparator(TextoUtil.comparadorNomes());

        tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        // Duplo clique abre a edição.
        tabela.setRowFactory(tv -> {
            TableRow<Tutor> linha = new TableRow<>();
            linha.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !linha.isEmpty()) {
                    editar();
                }
            });
            return linha;
        });
    }

    private void configurarFiltro() {
        filtrados.predicateProperty().bind(Bindings.createObjectBinding(
            () -> criarFiltro(buscaField.getText()), buscaField.textProperty()));

        SortedList<Tutor> ordenados = new SortedList<>(filtrados);
        ordenados.comparatorProperty().bind(tabela.comparatorProperty());
        tabela.setItems(ordenados);
    }

    /** Busca por nome ou e-mail (ignorando acentos) e por dígitos do CPF ou telefone. */
    public static Predicate<Tutor> criarFiltro(String busca) {
        String termo   = TextoUtil.paraBusca(busca);
        String digitos = TextoUtil.somenteDigitos(busca);
        if (termo.isEmpty()) {
            return t -> true;
        }
        return t -> TextoUtil.paraBusca(t.getNome()).contains(termo)
            || TextoUtil.paraBusca(t.getEmail()).contains(termo)
            || (!digitos.isEmpty()
                && (TextoUtil.somenteDigitos(t.getCpf()).contains(digitos)
                    || TextoUtil.somenteDigitos(t.getTelefone()).contains(digitos)));
    }

    private void configurarBindings() {
        var selecionado = tabela.getSelectionModel().selectedItemProperty();
        editarButton.disableProperty().bind(selecionado.isNull());
        excluirButton.disableProperty().bind(selecionado.isNull());

        totalLabel.textProperty().bind(Bindings.createStringBinding(() -> {
            int exibidos = filtrados.size();
            int total = tutores.size();
            String texto = exibidos + (exibidos == 1 ? " tutor exibido" : " tutores exibidos");
            return exibidos == total ? texto : texto + " de " + total;
        }, filtrados, tutores));

        vazioLabel.textProperty().bind(Bindings.when(Bindings.isEmpty(tutores))
            .then("Nenhum tutor cadastrado. Clique em \"+ Novo tutor\".")
            .otherwise("Nenhum tutor encontrado para a busca."));

        // Telefone e e-mail são individualmente opcionais, mas um dos dois é exigido.
        salvarButton.disableProperty().bind(
            nomeField.textProperty().isEmpty()
                .or(cpfField.textProperty().isEmpty())
                .or(telefoneField.textProperty().isEmpty().and(emailField.textProperty().isEmpty())));

        // Enter salva e Esc cancela somente com o formulário aberto.
        salvarButton.defaultButtonProperty().bind(formPainel.visibleProperty());
        cancelarButton.cancelButtonProperty().bind(formPainel.visibleProperty());
        formPainel.managedProperty().bind(formPainel.visibleProperty());
    }

    /** Ao sair do campo, CPF e telefone válidos ganham a pontuação padrão. */
    private void configurarFormatacaoAutomatica() {
        formatarAoSair(cpfField, ValidacaoUtil::cpfValido, ValidacaoUtil::formatarCpf);
        formatarAoSair(telefoneField, ValidacaoUtil::telefoneValido, ValidacaoUtil::formatarTelefone);
    }

    private static void formatarAoSair(TextField campo, Predicate<String> valido, UnaryOperator<String> formato) {
        campo.focusedProperty().addListener((obs, tinhaFoco, temFoco) -> {
            if (!temFoco && valido.test(campo.getText())) {
                campo.setText(formato.apply(campo.getText()));
            }
        });
    }

    // ─── Ações da lista ────────────────────────────────────────

    @FXML
    private void novo() {
        idEmEdicao = null;
        formTituloLabel.setText("Novo tutor");
        nomeField.clear();
        cpfField.clear();
        telefoneField.clear();
        emailField.clear();
        abrirFormulario();
    }

    @FXML
    private void editar() {
        Tutor t = tabela.getSelectionModel().getSelectedItem();
        if (t == null) return;

        idEmEdicao = t.getId();
        formTituloLabel.setText("Editar tutor");
        nomeField.setText(t.getNome());
        cpfField.setText(Objects.requireNonNullElse(t.getCpf(), ""));
        telefoneField.setText(Objects.requireNonNullElse(t.getTelefone(), ""));
        emailField.setText(Objects.requireNonNullElse(t.getEmail(), ""));
        abrirFormulario();
    }

    @FXML
    private void excluir() {
        Tutor t = tabela.getSelectionModel().getSelectedItem();
        if (t == null) return;

        // Tutor com pets: Dialogos mostra o aviso de exclusão bloqueada.
        boolean excluido = Dialogos.excluirComConfirmacao(
            tutorRepository, t.getId(), "tutor", t.getNome(), () -> carregar(null));
        if (excluido) {
            if (Objects.equals(idEmEdicao, t.getId())) {
                fecharFormulario();
            }
            mostrarStatus("Tutor \"" + t.getNome() + "\" excluído.");
        }
    }

    // ─── Ações do formulário ───────────────────────────────────

    @FXML
    private void salvar() {
        mensagemLabel.setText("");
        try {
            boolean novo = idEmEdicao == null;
            Tutor salvo = tutorService.salvar(idEmEdicao,
                nomeField.getText(), cpfField.getText(), telefoneField.getText(), emailField.getText());

            buscaField.clear(); // garante que o tutor salvo apareça na lista
            fecharFormulario();
            carregar(salvo.getId());
            mostrarStatus("Tutor \"" + salvo.getNome() + "\" " + (novo ? "cadastrado." : "atualizado."));
        } catch (IllegalArgumentException e) {
            mensagemLabel.setText(e.getMessage());
        } catch (Exception e) {
            mensagemLabel.setText("Não foi possível salvar o tutor: " + e.getMessage());
        }
    }

    @FXML
    private void cancelar() {
        fecharFormulario();
    }

    // ─── Auxiliares ────────────────────────────────────────────

    /** Recarrega tutores e contagem de pets e, se informado, seleciona o tutor com esse id. */
    private void carregar(Long idParaSelecionar) {
        try {
            petsPorTutor = tutorService.contarPetsPorTutor();
            tutores.setAll(tutorService.listar());
            tabela.refresh();
        } catch (Exception e) {
            Dialogos.erro("Erro ao carregar tutores", e.getMessage());
            return;
        }
        if (idParaSelecionar != null) {
            tabela.getItems().stream()
                .filter(t -> t.getId().equals(idParaSelecionar))
                .findFirst()
                .ifPresent(t -> {
                    tabela.getSelectionModel().select(t);
                    tabela.scrollTo(t);
                });
        }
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
