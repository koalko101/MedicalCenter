package com.medical.trustedapp;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class TrustedApp extends Application {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy В· HH:mm")
            .withZone(ZoneId.systemDefault());
    private final JsonMapper json = JsonMapper.builder().build();
    private final ExecutorService io = Executors.newVirtualThreadPerTaskExecutor();
    private final ClinicApiClient api = new ClinicApiClient(env("MED_CENTER_API_URL", "http://localhost:8084"));
    private final OidcLogin oidc = new OidcLogin(env("MED_CENTER_OIDC_ISSUER", "http://localhost:8080/realms/clinic"),
            env("MED_CENTER_OIDC_CLIENT_ID", "doctor-desktop"));
    private final ListView<JsonNode> cards = new ListView<>();
    private final TextArea recordEditor = new TextArea();
    private final ListView<JsonNode> versions = new ListView<>();
    private final TextArea versionPreview = new TextArea();
    private final ListView<JsonNode> audit = new ListView<>();
    private final ListView<JsonNode> files = new ListView<>();
    private final Label status = new Label("Войдите, чтобы открыть рабочее пространство");
    private final Label selectedCard = new Label("Выберите карту пациента");
    private UUID patientId;
    private int currentEhrVersion;
    private JsonNode currentRecord;
    private Stage stage;

    @Override
    public void start(Stage primaryStage) {
        stage = primaryStage;
        stage.setTitle("Med Center · Кабинет врача");
        stage.setMinWidth(980);
        stage.setMinHeight(680);
        showSignIn();
        stage.show();
    }

    private void showSignIn() {
        Label mark = new Label("MC");
        mark.getStyleClass().add("brand-mark");
        Label title = new Label("Рабочее место врача");
        title.getStyleClass().add("hero-title");
        Label subtitle = new Label("Карты, история и документы пациентов — в одном безопасном окне.");
        subtitle.getStyleClass().add("muted");
        Button signIn = new Button("Войти через Keycloak");
        signIn.getStyleClass().add("primary-button");
        ProgressIndicator progress = new ProgressIndicator();
        progress.setVisible(false);
        signIn.setOnAction(event -> {
            signIn.setDisable(true);
            progress.setVisible(true);
            status.setText("Открываю защищённый вход в браузере…");
            oidc.signIn().whenComplete((token, error) -> Platform.runLater(() -> {
                progress.setVisible(false);
                signIn.setDisable(false);
                if (error != null) {
                    status.setText("Не удалось войти: " + safe(error));
                    return;
                }
                api.setAccessToken(token);
                showWorkspace();
                refreshCards();
            }));
        });
        VBox card = new VBox(18, mark, title, subtitle, signIn, progress, status);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setMaxWidth(520);
        card.setPadding(new Insets(38));
        card.getStyleClass().add("sign-in-card");
        StackPane root = new StackPane(card);
        root.getStyleClass().add("sign-in-background");
        root.setPadding(new Insets(30));
        setScene(root, 1080, 720);
    }

    private void showWorkspace() {
        Label brand = new Label("Med Center");
        brand.getStyleClass().add("brand-title");
        Label role = new Label("Рабочее место врача");
        role.getStyleClass().add("muted");
        Button logout = new Button("Выйти");
        logout.setOnAction(event -> {
            api.clearAccessToken();
            patientId = null;
            currentRecord = null;
            showSignIn();
        });
        HBox heading = new HBox(12, brand, role);
        heading.setAlignment(Pos.CENTER_LEFT);
        ToolBar bar = new ToolBar(heading, new javafx.scene.layout.Region(), logout);
        HBox.setHgrow(bar.getItems().get(1), Priority.ALWAYS);
        bar.getStyleClass().add("top-bar");

        cards.setPlaceholder(new Label("Нет назначенных карт"));
        cards.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(JsonNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setGraphic(null); return; }
                setText("Пациент\n" + item.path("patientId").asText() + "\nВерсия "
                        + item.path("currentEhrVersion").asInt());
                setGraphic(null);
            }
        });
        cards.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, value) -> {
            if (value != null) selectCard(value);
        });
        Button reload = new Button("Обновить список");
        reload.setOnAction(event -> refreshCards());
        VBox side = new VBox(12, sectionLabel("МОИ КАРТЫ"), cards, reload);
        side.setPadding(new Insets(18));
        side.setPrefWidth(270);
        side.getStyleClass().add("sidebar");
        VBox.setVgrow(cards, Priority.ALWAYS);

        TabPane tabs = new TabPane(recordTab(), historyTab(), auditTab(), fileTab());
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox content = new VBox(10, selectedCard, tabs, status);
        content.setPadding(new Insets(22));
        selectedCard.getStyleClass().add("section-title");
        status.getStyleClass().add("status-line");
        VBox.setVgrow(tabs, Priority.ALWAYS);
        SplitPane split = new SplitPane(side, content);
        split.setDividerPositions(0.25);
        BorderPane root = new BorderPane(split, bar, null, null, null);
        setScene(root, 1260, 820);
    }

    private Tab recordTab() {
        recordEditor.setPromptText("Данные медицинской карты в формате JSON");
        recordEditor.setWrapText(false);
        Button save = primary("Сохранить новую версию");
        Button reload = new Button("Загрузить текущую версию");
        save.setOnAction(event -> saveRecord());
        reload.setOnAction(event -> loadRecord());
        HBox actions = new HBox(10, save, reload);
        VBox pane = new VBox(12, hint("Изменения создают неизменяемую версию и запись аудита."), recordEditor, actions);
        pane.setPadding(new Insets(16));
        VBox.setVgrow(recordEditor, Priority.ALWAYS);
        return new Tab("Карта", pane);
    }

    private Tab historyTab() {
        versions.setPlaceholder(new Label("История появится после первого сохранения"));
        versions.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(JsonNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                setText("Версия " + item.path("version").asInt() + " В· " + item.path("actorSubject").asText()
                        + "\n" + date(item.path("changedAt").asText()) + "\n" + item.path("changeSummary").asText());
            }
        });
        versions.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, value) -> {
            if (value != null && patientId != null) loadVersion(value.path("version").asInt());
        });
        versionPreview.setEditable(false);
        versionPreview.setWrapText(false);
        Button restore = new Button("Восстановить выбранную версию");
        restore.setOnAction(event -> restoreVersion());
        SplitPane split = new SplitPane(versions, new VBox(10, sectionLabel("ПРЕДПРОСМОТР ВЕРСИИ"), versionPreview, restore));
        split.setDividerPositions(0.35);
        VBox.setVgrow(versionPreview, Priority.ALWAYS);
        return new Tab("История", split);
    }

    private Tab auditTab() {
        audit.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(JsonNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                setText(item.path("action").asText() + " В· " + item.path("resourceType").asText()
                        + " В· " + item.path("actorSubject").asText() + "\n"
                        + date(item.path("occurredAt").asText()) + " · версия " + item.path("version").asText());
            }
        });
        return new Tab("Журнал действий", audit);
    }

    private Tab fileTab() {
        files.setPlaceholder(new Label("У карты пока нет файлов"));
        files.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(JsonNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                setText("Файл " + item.path("fileId").asText() + " · версия " + item.path("version").asInt()
                        + (item.path("deleted").asBoolean() ? " · удалён" : ""));
            }
        });
        Button upload = primary("Добавить файл");
        Button download = new Button("Скачать выбранный");
        Button remove = new Button("Удалить выбранный");
        Button history = new Button("История файла");
        upload.setOnAction(event -> uploadFile());
        download.setOnAction(event -> downloadFile());
        remove.setOnAction(event -> removeFile());
        history.setOnAction(event -> showFileHistory());
        HBox actions = new HBox(10, upload, download, history, remove);
        VBox pane = new VBox(12, hint("Файлы шифруются до отправки в объектное хранилище."), files, actions);
        pane.setPadding(new Insets(16));
        VBox.setVgrow(files, Priority.ALWAYS);
        return new Tab("Файлы", pane);
    }

    private void refreshCards() {
        run("Загружаю карты…", () -> {
            JsonNode result = api.get("/api/v1/cards");
            Platform.runLater(() -> cards.getItems().setAll(FXCollections.observableArrayList(result)));
        });
    }

    private void selectCard(JsonNode selected) {
        patientId = UUID.fromString(selected.path("patientId").asText());
        currentEhrVersion = selected.path("currentEhrVersion").asInt();
        selectedCard.setText("Карта пациента · " + patientId);
        loadRecord();
        refreshHistory();
        refreshAudit();
        refreshFiles();
    }

    private void loadRecord() {
        if (patientId == null) return;
        UUID selected = patientId;
        run("Загружаю карту…", () -> {
            try {
                currentRecord = api.get("/api/v1/cards/" + selected + "/ehr");
                showRecord(currentRecord);
            } catch (IOException missing) {
                if (!missing.getMessage().contains("HTTP 404")) throw missing;
                currentRecord = emptyRecord(selected);
                showRecord(currentRecord);
            }
        });
    }

    private void saveRecord() {
        if (patientId == null) return;
        UUID selected = patientId;
        int expectedVersion = currentEhrVersion;
        String text = recordEditor.getText();
        run("Сохраняю новую версию…", () -> {
            JsonNode body = json.readTree(text);
            JsonNode saved = api.putVersioned("/api/v1/cards/" + selected + "/ehr", body, expectedVersion);
            int savedVersion = saved.path("version").asInt(expectedVersion + 1);
            Platform.runLater(() -> {
                if (selected.equals(patientId)) {
                    currentEhrVersion = savedVersion;
                    selectedCard.setText("Карточка пациента · " + selected + " · версия " + currentEhrVersion);
                }
            });
            currentRecord = body;
            Platform.runLater(() -> status.setText("Сохранена версия " + saved.path("version").asInt()));
            refreshHistory();
            refreshAudit();
        });
    }

    private void refreshHistory() {
        if (patientId == null) return;
        UUID selected = patientId;
        run("Обновляю историю…", () -> {
            JsonNode rows = api.get("/api/v1/cards/" + selected + "/ehr/versions");
            Platform.runLater(() -> versions.getItems().setAll(FXCollections.observableArrayList(rows)));
        });
    }

    private void loadVersion(int version) {
        UUID selected = patientId;
        run("Загружаю версию " + version + "вЂ¦", () -> {
            JsonNode value = api.get("/api/v1/cards/" + selected + "/ehr/versions/" + version);
            JsonNode previous = version > 1
                    ? api.get("/api/v1/cards/" + selected + "/ehr/versions/" + (version - 1)) : emptyRecord(selected);
            StringBuilder diff = new StringBuilder("--- version ").append(Math.max(0, version - 1))
                    .append("\n+++ version ").append(version).append("\n\n");
            appendDiff(previous, value, "", diff);
            Platform.runLater(() -> versionPreview.setText(diff.toString()));
        });
    }

    private void restoreVersion() {
        JsonNode version = versions.getSelectionModel().getSelectedItem();
        if (patientId == null || version == null) return;
        int selectedVersion = version.path("version").asInt();
        if (!confirm("Восстановить версию " + selectedVersion + "? Будет создана новая версия в истории.")) return;
        UUID selected = patientId;
        run("Создаю версию из истории…", () -> {
            JsonNode restored = api.post("/api/v1/cards/" + selected + "/ehr/restore/" + selectedVersion, nullNode());
            int restoredVersion = restored.path("version").asInt();
            Platform.runLater(() -> {
                if (selected.equals(patientId)) {
                    currentEhrVersion = restoredVersion;
                    selectedCard.setText("Карточка пациента · " + selected + " · версия " + currentEhrVersion);
                }
            });
            refreshCards(); loadRecord(); refreshHistory(); refreshAudit();
        });
    }

    private void refreshAudit() {
        if (patientId == null) return;
        UUID selected = patientId;
        run("Обновляю журнал…", () -> {
            JsonNode rows = api.get("/api/v1/cards/" + selected + "/audit");
            Platform.runLater(() -> audit.getItems().setAll(FXCollections.observableArrayList(rows)));
        });
    }

    private void refreshFiles() {
        if (patientId == null) return;
        UUID selected = patientId;
        run("Обновляю файлы…", () -> {
            JsonNode rows = api.get("/api/v1/cards/" + selected + "/files");
            Platform.runLater(() -> files.getItems().setAll(FXCollections.observableArrayList(rows)));
        });
    }

    private void uploadFile() {
        if (patientId == null) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Выберите файл пациента");
        var file = chooser.showOpenDialog(stage);
        if (file == null) return;
        UUID selected = patientId;
        run("Шифрую и отправляю файл…", () -> { api.upload(selected, file.toPath()); refreshFiles(); refreshAudit(); });
    }

    private void downloadFile() {
        JsonNode item = files.getSelectionModel().getSelectedItem();
        if (patientId == null || item == null || item.path("deleted").asBoolean()) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Сохранить расшифрованный файл");
        chooser.setInitialFileName("patient-file-" + item.path("fileId").asText());
        var file = chooser.showSaveDialog(stage);
        if (file == null) return;
        UUID selected = patientId;
        UUID fileId = UUID.fromString(item.path("fileId").asText());
        run("Получаю файл…", () -> api.download(selected, fileId, file.toPath()));
    }

    private void removeFile() {
        JsonNode item = files.getSelectionModel().getSelectedItem();
        if (patientId == null || item == null || item.path("deleted").asBoolean()) return;
        if (!confirm("Файл будет помечен удалённым; версии сохранятся в истории. Продолжить?")) return;
        UUID selected = patientId;
        UUID fileId = UUID.fromString(item.path("fileId").asText());
        run("Удаляю файл…", () -> {
            api.delete("/api/v1/cards/" + selected + "/files/" + fileId);
            refreshFiles(); refreshAudit();
        });
    }

    private void showFileHistory() {
        JsonNode item = files.getSelectionModel().getSelectedItem();
        if (patientId == null || item == null) return;
        UUID selected = patientId;
        UUID fileId = UUID.fromString(item.path("fileId").asText());
        run("Загружаю историю файла…", () -> {
            JsonNode rows = api.get("/api/v1/cards/" + selected + "/files/" + fileId + "/versions");
            Platform.runLater(() -> showFileHistoryDialog(selected, fileId, rows));
        });
    }

    private void showFileHistoryDialog(UUID patient, UUID fileId, JsonNode rows) {
        ListView<JsonNode> list = new ListView<>(FXCollections.observableArrayList(rows));
        Dialog<Void> fileHistoryDialog = new Dialog<>();
        fileHistoryDialog.setTitle("История файла");
        list.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(JsonNode row, boolean empty) {
                super.updateItem(row, empty);
                setText(empty || row == null ? null : "Версия " + row.path("version").asInt() + " В· "
                        + row.path("actorSubject").asText() + " В· " + date(row.path("changedAt").asText())
                        + (row.path("deleted").asBoolean() ? " · удалена" : ""));
            }
        });
        Button downloadVersion = new Button("Download selected version");
        downloadVersion.setOnAction(event -> {
            JsonNode selected = list.getSelectionModel().getSelectedItem();
            if (selected == null || selected.path("deleted").asBoolean()) return;
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Save file version");
            var destination = chooser.showSaveDialog(stage);
            if (destination == null) return;
            int selectedVersion = selected.path("version").asInt();
            run("Downloading selected file version...", () ->
                    api.downloadVersion(patient, fileId, selectedVersion, destination.toPath()));
        });
        Button restore = new Button("Восстановить версию");
        restore.setOnAction(event -> {
            JsonNode selected = list.getSelectionModel().getSelectedItem();
            if (selected == null || selected.path("deleted").asBoolean()) return;
            int version = selected.path("version").asInt();
            if (!confirm("Восстановить версию файла " + version + "?")) return;
            fileHistoryDialog.close();
            run("Восстанавливаю файл…", () -> {
                api.post("/api/v1/cards/" + patient + "/files/" + fileId + "/restore/" + version, json.readTree("null"));
                refreshFiles(); refreshAudit();
            });
        });
        fileHistoryDialog.getDialogPane().setContent(new VBox(12, list, new HBox(10, downloadVersion, restore)));
        fileHistoryDialog.getDialogPane().setPrefSize(560, 420);
        fileHistoryDialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        fileHistoryDialog.showAndWait();
    }

    private void showRecord(JsonNode value) { Platform.runLater(() -> recordEditor.setText(pretty(value))); }
    private JsonNode nullNode() { var value = json.createObjectNode(); value.putNull("value"); return value.get("value"); }
    private void appendDiff(JsonNode before, JsonNode after, String path, StringBuilder out) {
        if (before != null && before.isObject() && after != null && after.isObject()) {
            java.util.TreeSet<String> fields = new java.util.TreeSet<>();
            before.properties().forEach(field -> fields.add(field.getKey()));
            after.properties().forEach(field -> fields.add(field.getKey()));
            for (String field : fields) appendDiff(before.get(field), after.get(field),
                    path.isEmpty() ? field : path + "." + field, out);
            return;
        }
        if (java.util.Objects.equals(before, after)) return;
        if (before != null && !before.isNull()) out.append("- ").append(path).append(": ").append(before).append('\n');
        if (after != null && !after.isNull()) out.append("+ ").append(path).append(": ").append(after).append('\n');
    }
    private String pretty(JsonNode value) { return json.writerWithDefaultPrettyPrinter().writeValueAsString(value); }
    private JsonNode emptyRecord(UUID id) {
        return json.createObjectNode().put("patientId", id.toString()).set("summary", nullNode())
                .set("personalData", nullNode()).set("medicalData", nullNode())
                .set("vaccinations", json.createArrayNode()).set("finalDiagnoses", json.createArrayNode())
                .set("laboratoryStudies", json.createArrayNode()).set("imagingStudies", json.createArrayNode())
                .set("functionalStudies", json.createArrayNode()).set("surgicalInterventions", json.createArrayNode())
                .set("emergencyMedicalCases", json.createArrayNode()).set("medicationSupport", nullNode())
                .set("nonDrugTreatment", nullNode()).set("dispensaryObservations", json.createArrayNode())
                .set("temporaryDisabilities", json.createArrayNode()).set("disabilityAssessments", json.createArrayNode())
                .set("registryMemberships", json.createArrayNode()).set("consents", json.createArrayNode())
                .set("sourceDocuments", json.createArrayNode());
    }

    private void run(String message, CheckedRunnable action) {
        Platform.runLater(() -> status.setText(message));
        io.execute(() -> {
            try { action.run(); Platform.runLater(() -> status.setText("Готово")); }
            catch (Exception exception) { Platform.runLater(() -> status.setText("Ошибка: " + safe(exception))); }
        });
    }

    private boolean confirm(String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.CANCEL, ButtonType.OK);
        return alert.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    private void setScene(Parent root, double width, double height) {
        Scene scene = new Scene(root, width, height);
        var css = getClass().getResource("/clinic.css");
        if (css != null) scene.getStylesheets().add(css.toExternalForm());
        stage.setScene(scene);
    }

    private static Button primary(String text) { Button button = new Button(text); button.getStyleClass().add("primary-button"); return button; }
    private static Label sectionLabel(String text) { Label label = new Label(text); label.getStyleClass().add("eyebrow"); return label; }
    private static Label hint(String text) { Label label = new Label(text); label.getStyleClass().add("muted"); return label; }
    private static String date(String value) { try { return DATE.format(Instant.parse(value)); } catch (Exception ignored) { return value; } }
    private static String safe(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
    private static String env(String name, String fallback) { String value = System.getenv(name); return value == null || value.isBlank() ? fallback : value; }

    @Override
    public void stop() {
        api.clearAccessToken();
        io.shutdownNow();
    }

    @FunctionalInterface private interface CheckedRunnable { void run() throws Exception; }
    public static void main(String[] args) { launch(args); }
}
