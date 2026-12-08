package com.medical.trustedapp;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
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
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.ArrayNode;

public final class TrustedApp extends Application {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy В· HH:mm")
            .withZone(ZoneId.systemDefault());
    private final JsonMapper json = JsonMapper.builder().build();
    private final ExecutorService io = Executors.newVirtualThreadPerTaskExecutor();
    private final ClinicApiClient api = new ClinicApiClient(env("MED_CENTER_API_URL", "http://localhost:8084"));
    private final OidcLogin oidc = new OidcLogin(env("MED_CENTER_OIDC_ISSUER", "http://localhost:8080/realms/clinic"),
            env("MED_CENTER_OIDC_CLIENT_ID", "doctor-desktop"));
    private final ListView<JsonNode> cards = new ListView<>();
    private final VBox recordContent = new VBox(14);
    private final Map<String, TextField> editFields = new LinkedHashMap<>();
    private final ListView<JsonNode> versions = new ListView<>();
    private final VBox versionPreview = new VBox(10);
    private final ListView<JsonNode> audit = new ListView<>();
    private final ListView<JsonNode> files = new ListView<>();
    private final Label status = new Label("Войдите, чтобы открыть рабочее пространство");
    private final Label selectedCard = new Label("Выберите карту пациента");
    private UUID patientId;
    private int currentEhrVersion;
    private JsonNode currentRecord;
    private boolean editingRecord;
    private Stage stage;

    @Override
    public void start(Stage primaryStage) {
        stage = primaryStage;
        stage.setTitle("Медицинский центр · Кабинет врача");
        stage.setMinWidth(860);
        stage.setMinHeight(620);
        showSignIn();
        stage.show();

    }

    private void showSignIn() {
        Label mark = new Label("МЦ");
        mark.getStyleClass().add("brand-mark");
        Label title = new Label("Рабочее место врача");
        title.getStyleClass().add("hero-title");
        Label subtitle = new Label("Карты, история и документы пациентов — в одном безопасном окне.");
        subtitle.getStyleClass().add("muted");
        Button signIn = new Button("Войти в систему");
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
        Label brand = new Label("Медицинский центр");
        brand.getStyleClass().add("brand-title");
        Label role = new Label("Врач");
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
                Label cardLabel = new Label(item.path("displayName").asText("Карта пациента") + "\nВерсия "
                        + item.path("currentEhrVersion").asInt());
                cardLabel.setWrapText(true);
                setText(null);
                setGraphic(cardLabel);
            }
        });
        cards.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, value) -> {
            if (value != null) selectCard(value);
        });
        Button reload = new Button("Обновить");
        reload.setOnAction(event -> refreshCards());
        VBox side = new VBox(12, sectionLabel("МОИ КАРТЫ"), cards, reload);
        side.setPadding(new Insets(18));
        side.setMinWidth(190);
        side.setPrefWidth(245);
        side.getStyleClass().add("sidebar");
        VBox.setVgrow(cards, Priority.ALWAYS);

        TabPane tabs = new TabPane(recordTab(), historyTab(), auditTab(), fileTab());
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox content = new VBox(10, selectedCard, tabs, status);
        content.setPadding(new Insets(22));
        selectedCard.getStyleClass().add("section-title");
        selectedCard.getStyleClass().add("selection-banner");
        status.getStyleClass().add("status-line");
        status.setWrapText(true);
        status.setMaxWidth(Double.MAX_VALUE);
        selectedCard.setWrapText(true);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        SplitPane split = new SplitPane(side, content);
        split.setDividerPositions(0.25);
        BorderPane root = new BorderPane(split, bar, null, null, null);
        setScene(root, 1260, 820);
    }

    private Tab recordTab() {
        Button edit = primary("Изменить");
        Button save = primary("Сохранить");
        Button cancel = new Button("Отмена");
        Button reload = new Button("Обновить");
        edit.setOnAction(event -> { editingRecord = true; renderRecord(); });
        save.setOnAction(event -> saveRecord());
        cancel.setOnAction(event -> { editingRecord = false; renderRecord(); });
        reload.setOnAction(event -> loadRecord());
        FlowPane actions = new FlowPane(8, 8, edit, save, cancel, reload);
        ScrollPane scroll = new ScrollPane(recordContent);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("record-scroll");
        VBox pane = new VBox(12, hint("Изменения сохраняются отдельной версией; предыдущие записи доступны в истории."), scroll, actions);
        pane.setPadding(new Insets(16));
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return new Tab("Карта", pane);
    }

    private void renderRecord() {
        recordContent.getChildren().clear();
        editFields.clear();
        if (currentRecord == null) {
            recordContent.getChildren().add(hint("Выберите карту в списке слева."));
            return;
        }
        addSection("Основные сведения", currentRecord.path("personalData"), "personalData");
        addSection("Сводка и посещения", currentRecord.path("summary"), "summary");
        addSection("Медицинские сведения", currentRecord.path("medicalData"), "medicalData");
        addSection("Диагнозы и наблюдения", currentRecord, "clinical");
    }

    private void addSection(String title, JsonNode node, String path) {
        VBox section = new VBox(8);
        section.getStyleClass().add("record-section");
        Label heading = new Label(title);
        heading.getStyleClass().add("record-section-title");
        section.getChildren().add(heading);
        if (path.equals("clinical")) {
            for (String field : new String[]{"finalDiagnoses", "vaccinations", "laboratoryStudies", "imagingStudies",
                    "functionalStudies", "surgicalInterventions", "emergencyMedicalCases", "dispensaryObservations",
                    "temporaryDisabilities", "disabilityAssessments", "registryMemberships", "consents", "sourceDocuments"}) {
                addNode(section, currentRecord.path(field), field, field);
            }
        } else {
            addNode(section, node, path, "");
        }
        if (section.getChildren().size() > 1) recordContent.getChildren().add(section);
    }

    private void addNode(VBox parent, JsonNode node, String path, String label) {
        if (node == null || node.isNull() || node.isMissingNode()) return;
        if (technicalField(label)) return;
        if (node.isObject()) {
            node.properties().forEach(entry -> addNode(parent, entry.getValue(), path + "." + entry.getKey(), entry.getKey()));
        } else if (node.isArray()) {
            if (node.isEmpty()) return;
            Label group = new Label(label(label));
            group.getStyleClass().add("record-group-title");
            parent.getChildren().add(group);
            for (int i = 0; i < node.size(); i++) {
                VBox item = new VBox(6);
                item.getStyleClass().add("record-item");
                addNode(item, node.get(i), path + "." + i, "");
                if (!item.getChildren().isEmpty()) parent.getChildren().add(item);
            }
        } else {
            HBox row = new HBox(12);
            row.getStyleClass().add("record-row");
            Label name = new Label(label(label));
            name.getStyleClass().add("record-field-name");
            name.setMinWidth(110);
            name.setPrefWidth(175);
            name.setMaxWidth(220);
            name.setWrapText(true);
            if (editingRecord) {
                TextField value = new TextField(displayValue(label, node));
                value.setMinWidth(100);
                value.getStyleClass().add("record-input");
                HBox.setHgrow(value, Priority.ALWAYS);
                editFields.put(path, value);
                row.getChildren().addAll(name, value);
            } else {
                Label value = new Label(displayValue(label, node));
                value.setWrapText(true);
                value.getStyleClass().add("record-field-value");
                HBox.setHgrow(value, Priority.ALWAYS);
                row.getChildren().addAll(name, value);
            }
            parent.getChildren().add(row);
        }
    }

    private String displayValue(String field, JsonNode value) {
        if (value.isBoolean()) return value.asBoolean() ? "Да" : "Нет";
        String text = value.asText();
        if (field.equals("sex")) return switch (text) { case "MALE" -> "Мужской"; case "FEMALE" -> "Женский"; default -> text; };
        try {
            if (text.matches("\\d{4}-\\d{2}-\\d{2}T.*"))
                return LocalDateTime.parse(text).format(DateTimeFormatter.ofPattern("d MMMM yyyy · HH:mm", java.util.Locale.forLanguageTag("ru")));
            if (text.matches("\\d{4}-\\d{2}-\\d{2}"))
                return LocalDate.parse(text).format(DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.forLanguageTag("ru")));
        } catch (Exception ignored) { }
        return text;
    }

    private boolean technicalField(String field) {
        return field.equals("patientId") || field.equals("encounterId") || field.equals("id")
                || field.equals("documentId") || field.equals("signerId") || field.equals("userId")
                || field.equals("objectId") || field.equals("storageKey") || field.equals("checksumSha256")
                || field.equals("signatureValue");
    }

    private String label(String key) {
        return switch (key) {
            case "familyName" -> "Фамилия"; case "givenName" -> "Имя"; case "patronymic" -> "Отчество";
            case "dateOfBirth" -> "Дата рождения"; case "ageYears" -> "Возраст"; case "sex" -> "Пол";
            case "identificationNumber" -> "Идентификационный номер"; case "currentObservationStatus" -> "Статус наблюдения";
            case "currentCareStatus" -> "План оказания помощи"; case "encounters" -> "Посещения";
            case "startedAt" -> "Начало приёма"; case "completedAt" -> "Окончание приёма";
            case "organizationName" -> "Медицинская организация"; case "reason" -> "Цель обращения"; case "outcome" -> "Результат";
            case "familyHistory" -> "Семейный анамнез"; case "lifeHistory" -> "Образ жизни";
            case "allergicHistoryAndDrugIntolerance" -> "Аллергии и непереносимость";
            case "measurements" -> "Показатели осмотра"; case "measuredAt" -> "Дата измерения";
            case "heightCm" -> "Рост, см"; case "weightKg" -> "Масса, кг"; case "temperatureC" -> "Температура, °C";
            case "systolicPressure" -> "Давление верхнее"; case "diastolicPressure" -> "Давление нижнее";
            case "pulsePerMinute" -> "Пульс, уд/мин"; case "notes" -> "Примечание";
            case "finalDiagnoses" -> "Диагнозы"; case "vaccinations" -> "Вакцинации";
            case "laboratoryStudies" -> "Лабораторные исследования"; case "imagingStudies" -> "Инструментальные исследования";
            case "functionalStudies" -> "Функциональные исследования"; case "surgicalInterventions" -> "Операции";
            case "emergencyMedicalCases" -> "Неотложная помощь"; case "dispensaryObservations" -> "Диспансерное наблюдение";
            case "temporaryDisabilities" -> "Нетрудоспособность"; case "disabilityAssessments" -> "Оценка инвалидности";
            case "registryMemberships" -> "Регистры"; case "consents" -> "Согласия";
            case "sourceDocuments" -> "Документы";
            case "updatedAt" -> "Обновлено"; case "name" -> "ФИО"; case "position" -> "Должность"; case "specialty" -> "Специальность";
            case "familyStatus" -> "Состав семьи"; case "conditions" -> "Заболевания в семье";
            case "relative" -> "Родственник"; case "condition" -> "Состояние"; case "hereditary" -> "Наследственный фактор";
            case "riskFactors" -> "Факторы риска"; case "otherInformation" -> "Дополнительная информация";
            case "constitutionalFeatures" -> "Особенности организма"; case "livingConditions" -> "Условия проживания";
            case "employmentHistory" -> "Трудовая деятельность"; case "allergenOrMedicine" -> "Аллерген или препарат";
            case "reactionCause" -> "Причина реакции"; case "clinicalManifestations" -> "Проявления"; case "registeredAt" -> "Дата регистрации";
            case "bloodGroup" -> "Группа крови"; case "rhFactor" -> "Резус-фактор"; case "transfusions" -> "Переливания";
            case "bloodOrComponent" -> "Компонент крови"; case "menstrualHistory" -> "Менструальный анамнез";
            case "pregnancies" -> "Беременности"; case "firstMenstruationAt" -> "Начало менструаций";
            case "establishmentAndCycle" -> "Менструальный цикл"; case "durationDays" -> "Продолжительность, дней";
            case "intensity" -> "Интенсивность"; case "painfulness" -> "Болезненность"; case "lastMenstruationAt" -> "Последняя менструация";
            case "menopauseStartedAt" -> "Начало менопаузы"; case "menopauseCourse" -> "Течение менопаузы";
            case "bodyTemperatureCelsius" -> "Температура, °C"; case "otherMeasurements" -> "Другие показатели";
            case "systolicBloodPressure" -> "Давление верхнее"; case "diastolicBloodPressure" -> "Давление нижнее";
            case "identityDocuments" -> "Документы, удостоверяющие личность"; case "documentType" -> "Тип документа";
            case "series" -> "Серия"; case "number" -> "Номер"; case "issuingAuthority" -> "Кем выдан";
            case "issuedAt" -> "Дата выдачи"; case "validUntil" -> "Действителен до"; case "addresses" -> "Адреса";
            case "country" -> "Страна"; case "region" -> "Область"; case "district" -> "Район"; case "locality" -> "Населённый пункт";
            case "street" -> "Улица"; case "house" -> "Дом"; case "building" -> "Корпус"; case "apartment" -> "Квартира";
            case "contacts" -> "Контакты"; case "type" -> "Тип"; case "value" -> "Значение"; case "preferred" -> "Основной контакт";
            case "insuranceContract" -> "Страховой полис"; case "insurer" -> "Страховая организация"; case "contractNumber" -> "Номер договора";
            case "validFrom" -> "Действует с"; case "representatives" -> "Представители"; case "relationship" -> "Степень родства";
            case "authorityBasis" -> "Основание полномочий"; case "diagnosisName" -> "Диагноз"; case "diagnosisCode" -> "Код диагноза";
            case "diagnosedAt" -> "Дата установления"; case "complications" -> "Осложнения"; case "visitFrequency" -> "Частота посещений";
            case "examinationResults" -> "Результаты обследований"; case "studyName" -> "Исследование"; case "performedAt" -> "Дата проведения";
            case "results" -> "Результаты"; case "conclusion" -> "Заключение"; case "analyte" -> "Показатель";
            case "unit" -> "Единица измерения"; case "referenceRange" -> "Референсный интервал"; case "interpretation" -> "Интерпретация";
            case "modality" -> "Метод исследования"; case "imageFiles", "graphicFiles" -> "Файлы исследования";
            case "vaccineName" -> "Вакцина"; case "diseaseTarget" -> "Для профилактики"; case "administeredAt" -> "Дата вакцинации";
            case "dose" -> "Доза"; case "medicalWorkerName" -> "Медицинский работник"; case "emergencyReason" -> "Причина обращения";
            case "careProvided" -> "Оказанная помощь"; case "ambulanceOrganization" -> "Служба скорой помощи";
            case "interventionName" -> "Вмешательство"; case "surgeonName" -> "Хирург"; case "diagnosis" -> "Диагноз";
            case "healthGroup" -> "Группа здоровья"; case "takenUnderObservationAt" -> "Дата постановки на учёт";
            case "lastExaminationAt" -> "Последнее обследование"; case "nextExaminationAt" -> "Следующее обследование";
            case "removedAt" -> "Дата снятия с учёта"; case "removalReason" -> "Причина снятия";
            case "individualPlan" -> "План наблюдения"; case "effectivenessNotes" -> "Оценка эффективности";
            case "commissionName" -> "Комиссия"; case "assessmentResult" -> "Результат оценки"; case "disabilityGroup" -> "Группа инвалидности";
            case "recommendations" -> "Рекомендации"; case "registryCode" -> "Код регистра"; case "registryName" -> "Название регистра";
            case "includedAt" -> "Дата включения"; case "excludedAt" -> "Дата исключения"; case "changeDescription" -> "Причина изменения";
            case "subjectName" -> "Субъект согласия"; case "legalRepresentativeName" -> "Законный представитель";
            case "purpose" -> "Цель"; case "providedAt" -> "Дата предоставления"; case "withdrawnAt" -> "Дата отзыва";
            case "status" -> "Статус"; case "informationProvided" -> "Предоставленная информация"; case "sourceDocument" -> "Документ-основание";
            case "fileName" -> "Имя файла"; case "mediaType" -> "Формат файла"; case "sizeBytes" -> "Размер файла, байт";
            case "prescriber" -> "Назначивший специалист"; case "medicineOrDeviceName" -> "Препарат или изделие";
            case "dosageForm" -> "Форма выпуска"; case "frequency" -> "Частота приёма"; case "duration" -> "Продолжительность";
            case "internationalNonproprietaryName" -> "Международное название"; case "groupName" -> "Группа препарата";
            case "prescriptionSeries" -> "Серия рецепта"; case "prescriptionNumber" -> "Номер рецепта"; case "prescribedAt" -> "Дата назначения";
            case "dispensedAt" -> "Дата отпуска"; case "dispensedCost" -> "Стоимость отпуска"; case "medicalDeviceName" -> "Медицинское изделие";
            case "appointments" -> "Назначения"; case "activity" -> "Мероприятие"; case "plannedAt" -> "Запланировано";
            case "completionNote" -> "Отметка о выполнении"; case "quantity" -> "Количество"; case "dosage" -> "Дозировка";
            case "signerName" -> "Подписант"; case "signerRole" -> "Роль подписанта"; case "certificateSerialNumber" -> "Сертификат подписи";
            case "signedAt" -> "Дата подписания"; case "owner" -> "Владелец документа"; case "title" -> "Название документа";
            case "createdAt" -> "Создано"; case "registrationNumber" -> "Регистрационный номер"; case "address" -> "Адрес";
            case "phone" -> "Телефон"; case "headName" -> "Руководитель"; case "headPosition" -> "Должность руководителя";
            default -> "Дополнительные сведения";
        };
    }

    private Tab historyTab() {
        versions.setPlaceholder(new Label("История появится после первого сохранения"));
        versions.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(JsonNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                Label row = new Label("Версия " + item.path("version").asInt() + " · " + actor(item.path("actorSubject").asText())
                        + "\n" + date(item.path("changedAt").asText()) + "\n" + item.path("changeSummary").asText());
                row.setWrapText(true);
                setText(null);
                setGraphic(row);
            }
        });
        versions.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, value) -> {
            if (value != null && patientId != null) loadVersion(value.path("version").asInt());
        });
        Button restore = new Button("Восстановить");
        restore.setOnAction(event -> restoreVersion());
        SplitPane split = new SplitPane(versions, new VBox(10, sectionLabel("СВЕДЕНИЯ О ВЕРСИИ"), versionPreview, restore));
        split.setDividerPositions(0.35);
        split.widthProperty().addListener((observable, oldWidth, newWidth) -> {
            boolean stacked = newWidth.doubleValue() < 620;
            split.setOrientation(stacked ? Orientation.VERTICAL : Orientation.HORIZONTAL);
            split.setDividerPositions(stacked ? 0.55 : 0.35);
        });
        VBox.setVgrow(versionPreview, Priority.ALWAYS);
        return new Tab("История", split);
    }

    private Tab auditTab() {
        audit.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(JsonNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                String action = switch (item.path("action").asText()) {
                    case "CREATE" -> "Создана запись"; case "UPDATE" -> "Изменена запись";
                    case "RESTORE" -> "Восстановлена версия"; case "DELETE" -> "Удалён документ";
                    default -> "Изменение карты";
                };
                Label row = new Label(action + "\n" + date(item.path("occurredAt").asText()) + " · "
                        + actor(item.path("actorSubject").asText()) + " · версия " + item.path("version").asText());
                row.setWrapText(true);
                setText(null);
                setGraphic(row);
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
                setText("Документ · версия " + item.path("version").asInt()
                        + (item.path("deleted").asBoolean() ? " · удалён" : ""));
            }
        });
        Button upload = primary("Добавить");
        Button download = new Button("Скачать");
        Button remove = new Button("Удалить");
        Button history = new Button("История");
        upload.setOnAction(event -> uploadFile());
        download.setOnAction(event -> downloadFile());
        remove.setOnAction(event -> removeFile());
        history.setOnAction(event -> showFileHistory());
        FlowPane actions = new FlowPane(8, 8, upload, download, history, remove);
        VBox pane = new VBox(12, hint("Файлы шифруются до отправки в объектное хранилище."), files, actions);
        pane.setPadding(new Insets(16));
        VBox.setVgrow(files, Priority.ALWAYS);
        return new Tab("Документы", pane);
    }

    private void refreshCards() {
        run("Загружаю карты…", () -> {
            JsonNode result = api.get("/api/v1/cards");
            var enriched = FXCollections.<JsonNode>observableArrayList();
            for (JsonNode card : result) {
                var display = card.deepCopy();
                try {
                    JsonNode record = api.get("/api/v1/cards/" + card.path("patientId").asText() + "/ehr");
                    JsonNode name = record.path("personalData").path("name");
                    String fullName = String.join(" ", name.path("familyName").asText(""),
                            name.path("givenName").asText(""), name.path("patronymic").asText("")).trim();
                    if (!fullName.isBlank()) ((ObjectNode) display).put("displayName", fullName);
                } catch (Exception ignored) {
                    ((ObjectNode) display).put("displayName", "Карта пациента");
                }
                enriched.add(display);
            }
            Platform.runLater(() -> {
                cards.getItems().setAll(enriched);
                if (!cards.getItems().isEmpty()) cards.getSelectionModel().selectFirst();
            });
        });
    }

    private void selectCard(JsonNode selected) {
        patientId = UUID.fromString(selected.path("patientId").asText());
        currentEhrVersion = selected.path("currentEhrVersion").asInt();
        selectedCard.setText(selected.path("displayName").asText("Карта пациента") + " · версия " + currentEhrVersion);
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
        JsonNode body = currentRecord.deepCopy();
        editFields.forEach((path, field) -> setValue(body, path, field.getText()));
        run("Сохраняю изменения…", () -> {
            JsonNode saved = api.putVersioned("/api/v1/cards/" + selected + "/ehr", body, expectedVersion);
            int savedVersion = saved.path("version").asInt(expectedVersion + 1);
            Platform.runLater(() -> {
                if (selected.equals(patientId)) {
                    currentEhrVersion = savedVersion;
                    currentRecord = body;
                    editingRecord = false;
                    renderRecord();
                    selectedCard.setText("Карта пациента · версия " + currentEhrVersion);
                }
            });
            Platform.runLater(() -> status.setText("Изменения сохранены · версия " + saved.path("version").asInt()));
            refreshHistory();
            refreshAudit();
        });
    }

    private void setValue(JsonNode root, String path, String value) {
        String[] parts = path.split("\\.");
        JsonNode parent = root;
        for (int i = 0; i < parts.length - 1; i++) {
            String part = parts[i];
            parent = parent.isArray() ? parent.get(Integer.parseInt(part)) : parent.get(part);
            if (parent == null) return;
        }
        String leaf = parts[parts.length - 1];
        JsonNode previous = parent.isArray() ? parent.get(Integer.parseInt(leaf)) : parent.get(leaf);
        JsonNode replacement = previous != null && previous.isNumber()
                ? numberNode(previous, value) : previous != null && previous.isBoolean()
                ? json.createObjectNode().put("value", Boolean.parseBoolean(value)).get("value")
                : json.createObjectNode().put("value", value).get("value");
        if (parent instanceof ObjectNode object) object.set(leaf, replacement);
        else if (parent instanceof ArrayNode array) array.set(Integer.parseInt(leaf), replacement);
    }

    private JsonNode numberNode(JsonNode previous, String value) {
        var node = json.createObjectNode();
        if (previous.isFloatingPointNumber()) return node.put("value", Double.parseDouble(value)).get("value");
        return node.put("value", Long.parseLong(value)).get("value");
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
        JsonNode value = versions.getItems().stream().filter(row -> row.path("version").asInt() == version)
                .findFirst().orElse(null);
        if (value == null) return;
        versionPreview.getChildren().setAll(detail("Автор", actor(value.path("actorSubject").asText())),
                detail("Дата", date(value.path("changedAt").asText())),
                detail("Изменения", value.path("changeSummary").asText("Сведения обновлены")));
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
        Button downloadVersion = new Button("Скачать");
        downloadVersion.setOnAction(event -> {
            JsonNode selected = list.getSelectionModel().getSelectedItem();
            if (selected == null || selected.path("deleted").asBoolean()) return;
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Сохранить версию документа");
            var destination = chooser.showSaveDialog(stage);
            if (destination == null) return;
            int selectedVersion = selected.path("version").asInt();
            run("Загружается выбранная версия…", () ->
                    api.downloadVersion(patient, fileId, selectedVersion, destination.toPath()));
        });
        Button restore = new Button("Восстановить");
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
        fileHistoryDialog.getDialogPane().setContent(new VBox(12, list, new FlowPane(8, 8, downloadVersion, restore)));
        fileHistoryDialog.getDialogPane().setPrefSize(560, 420);
        fileHistoryDialog.getDialogPane().setMinSize(420, 320);
        fileHistoryDialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        fileHistoryDialog.showAndWait();
    }

    private void showRecord(JsonNode value) { Platform.runLater(() -> { editingRecord = false; renderRecord(); }); }
    private JsonNode nullNode() { var value = json.createObjectNode(); value.putNull("value"); return value.get("value"); }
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
    private static HBox detail(String name, String value) {
        Label label = new Label(name);
        label.getStyleClass().add("record-field-name");
        label.setMinWidth(130);
        Label content = new Label(value);
        content.getStyleClass().add("record-field-value");
        HBox row = new HBox(12, label, content);
        row.getStyleClass().add("record-row");
        return row;
    }
    private static String actor(String subject) {
        return subject == null || subject.isBlank() || subject.equals("null") ? "Сотрудник клиники" : subject;
    }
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
