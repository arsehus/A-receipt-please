package kz.iitu.banker.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.IntegerBinding;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import kz.iitu.banker.db.SettingsDao;
import kz.iitu.banker.logic.DaySummary;
import kz.iitu.banker.logic.Fmt;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.KeyAction;
import kz.iitu.banker.logic.KeyBindings;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.DocumentKind;
import kz.iitu.banker.model.ReputationTier;
import kz.iitu.banker.model.Sender;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * «Монитор» с рабочим столом: обои, иконки, окна, панель задач с меню «Пуск», пауза и диалоги.
 * Логическое разрешение 1280x720, при изменении размера окна всё масштабируется целиком.
 */
public final class DesktopView extends Pane implements DocHost {
    public static final double W = 1280;
    public static final double H = 720;
    private static final double TASK_H = 40;

    private record Spot(Pane layer, double x, double y) {}

    private final GameEngine engine;
    private final SettingsDao settings;
    private final KeyBindings keys;

    private final Wallpaper wallpaper = new Wallpaper(W, H);
    private final Pane iconLayer = layer(false);
    private final Pane windowLayer = layer(false);
    private final Pane dialogLayer = layer(false);
    private final Pane settingsLayer = layer(false);
    private final StackPane pauseLayer = new StackPane();
    private final HBox taskbar = new HBox(8);
    private final HBox tasks = new HBox(6);
    private final VBox startMenu = new VBox(2);
    private final Button startButton = new Button();

    private final RequestsWindow requests;
    private final MessengerWindow messenger;
    private final KeysWindow keysWindow;
    private final AboutWindow about = new AboutWindow();
    private final SettingsWindow settingsWindow;

    private final Map<PixelWindow, Spot> spots = new LinkedHashMap<>();
    private final Map<PixelWindow, Button> taskButtons = new LinkedHashMap<>();
    private final Map<DocumentKind, PixelWindow> docWindows = new EnumMap<>(DocumentKind.class);
    private final ObservableSet<DocumentKind> openDocs = FXCollections.observableSet();

    public DesktopView(GameEngine engine, SettingsDao settings, KeyBindings keys) {
        this.engine = engine;
        this.settings = settings;
        this.keys = keys;
        setPrefSize(W, H);
        setMinSize(W, H);
        setMaxSize(W, H);

        requests = new RequestsWindow(engine, this, keys);
        messenger = new MessengerWindow(engine);
        keysWindow = new KeysWindow(keys, requests::refresh);
        settingsWindow = new SettingsWindow(settings, this::applyTheme);

        buildIcons();
        buildTaskbar();
        buildStartMenu();
        buildPauseLayer();

        spots.put(requests, new Spot(windowLayer, 100, 10));
        spots.put(messenger, new Spot(windowLayer, 220, 70));
        spots.put(keysWindow, new Spot(windowLayer, 300, 60));
        spots.put(about, new Spot(windowLayer, 340, 90));
        spots.put(settingsWindow, new Spot(settingsLayer, 420, 340));
        track(requests, "Заявки");
        track(messenger, "Мессенджер");
        track(keysWindow, "Управление");
        track(about, "О игре");
        track(settingsWindow, "Настройки");

        getChildren().addAll(wallpaper, iconLayer, windowLayer, taskbar, startMenu, pauseLayer, dialogLayer, settingsLayer);

        // закрыть выписку и другие документы, когда клиент сменился
        engine.selectedProperty().addListener((o, a, b) -> closeDocuments());
        engine.runningProperty().addListener((o, a, b) -> {
            if (!b) closeDocuments();
        });
        engine.pausedProperty().addListener((o, a, b) -> showPause(b));
        engine.setOnDayEnd(this::showDaySummary);
        engine.setOnGameEnd(this::showGameEnd);

        addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (startMenu.isVisible() && !inside(e.getTarget(), startMenu) && !inside(e.getTarget(), startButton)) {
                hideStartMenu();
            }
        });
    }

    private static Pane layer(boolean pick) {
        Pane p = new Pane();
        p.setPrefSize(W, H);
        p.setMinSize(W, H);
        p.setMaxSize(W, H);
        p.setPickOnBounds(pick);
        return p;
    }

    private static boolean inside(Object target, Node container) {
        Node n = target instanceof Node ? (Node) target : null;
        while (n != null) {
            if (n == container) return true;
            n = n.getParent();
        }
        return false;
    }

    // ------------------------------------------------------------------ подключение к сцене

    public void attach(Scene scene) {
        applyTheme(settings.getBool("dark", false));
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
    }

    public void applyTheme(boolean dark) {
        wallpaper.draw(dark);
        Scene scene = getScene();
        if (scene != null && scene.getRoot() != null) {
            scene.getRoot().getStyleClass().remove("dark");
            if (dark) scene.getRoot().getStyleClass().add("dark");
        }
    }

    // ------------------------------------------------------------------ иконки

    private void buildIcons() {
        iconLayer.getChildren().add(placeIcon(PixelArt.REQUESTS, "Заявки", 8, 20, () -> toggleWindow(requests), null));
        IntegerBinding unread = Bindings.createIntegerBinding(() -> {
            int sum = 0;
            for (Sender s : Sender.values()) sum += engine.unreadProperty(s).get();
            return sum;
        }, unreadProps());
        iconLayer.getChildren().add(placeIcon(PixelArt.CHAT, "Мессенджер", 8, 130, () -> toggleWindow(messenger), unread));
        iconLayer.getChildren().add(placeIcon(PixelArt.KEYBOARD, "Управление", 8, 240, () -> toggleWindow(keysWindow), null));
    }

    private javafx.beans.Observable[] unreadProps() {
        List<javafx.beans.Observable> list = new ArrayList<>();
        for (Sender s : Sender.values()) list.add(engine.unreadProperty(s));
        return list.toArray(new javafx.beans.Observable[0]);
    }

    private Node placeIcon(String[] art, String text, double x, double y, Runnable action, IntegerBinding badgeCount) {
        Label label = new Label(text);
        label.getStyleClass().add("desktop-icon-label");
        VBox box = new VBox(5, PixelArt.icon(art, 4), label);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("desktop-icon");
        box.setPrefWidth(96);
        label.setMinWidth(Region.USE_PREF_SIZE);
        box.setOnMouseClicked(e -> action.run());
        StackPane holder = new StackPane(box);
        if (badgeCount != null) {
            Label badge = new Label();
            badge.getStyleClass().add("badge");
            badge.textProperty().bind(Bindings.createStringBinding(
                    () -> badgeCount.get() > 99 ? "99+" : String.valueOf(badgeCount.get()), badgeCount));
            badge.visibleProperty().bind(badgeCount.greaterThan(0));
            StackPane.setAlignment(badge, Pos.TOP_RIGHT);
            holder.getChildren().add(badge);
        }
        holder.setLayoutX(x);
        holder.setLayoutY(y);
        return holder;
    }

    // ------------------------------------------------------------------ панель задач

    private void buildTaskbar() {
        taskbar.setPrefSize(W, TASK_H);
        taskbar.setMinSize(W, TASK_H);
        taskbar.setMaxSize(W, TASK_H);
        taskbar.setLayoutY(H - TASK_H);
        taskbar.getStyleClass().add("taskbar");

        HBox startContent = new HBox(8, PixelArt.icon(PixelArt.LOGO, 2), new Label("ПУСК"));
        startContent.setAlignment(Pos.CENTER);
        ((Label) startContent.getChildren().get(1)).setStyle("-fx-text-fill: white; -fx-font-size: 10px;");
        startButton.setGraphic(startContent);
        startButton.getStyleClass().add("start-button");
        startButton.setFocusTraversable(false);
        startButton.setOnAction(e -> {
            if (startMenu.isVisible()) hideStartMenu();
            else showStartMenu();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label day = statusLabel();
        day.textProperty().bind(Bindings.concat("ДЕНЬ ", engine.dayProperty(), "/", GameEngine.TOTAL_DAYS));
        Label clock = statusLabel();
        clock.textProperty().bind(Bindings.createStringBinding(() -> Fmt.clock(engine.minuteProperty().get()), engine.minuteProperty()));
        Label rep = statusLabel();
        rep.textProperty().bind(Bindings.concat("РЕП ", engine.reputationProperty()));
        engine.reputationProperty().addListener((o, a, b) -> colorRep(rep));
        colorRep(rep);
        Label bank = statusLabel();
        bank.textProperty().bind(Bindings.createStringBinding(
                () -> "БАНК " + Fmt.shortMoney(engine.capitalProperty().get()), engine.capitalProperty()));

        Button pause = new Button("ПАУЗА");
        pause.getStyleClass().add("task-button");
        pause.setFocusTraversable(false);
        pause.setOnAction(e -> engine.togglePause());

        taskbar.getChildren().addAll(startButton, tasks, spacer, day, clock, rep, bank, pause);
        taskbar.setAlignment(Pos.CENTER_LEFT);
    }

    private Label statusLabel() {
        Label l = new Label();
        l.getStyleClass().add("task-text");
        l.setStyle("-fx-padding: 0 6 0 6;");
        return l;
    }

    private void colorRep(Label rep) {
        String color = switch (ReputationTier.of(engine.reputationProperty().get())) {
            case HIGH -> "#5fe07f";
            case MID -> "#ffd24d";
            case LOW -> "#ff7a70";
        };
        rep.setStyle("-fx-padding: 0 6 0 6; -fx-text-fill: " + color + ";");
    }

    private void track(PixelWindow w, String title) {
        Button b = new Button(title);
        b.getStyleClass().add("task-button");
        b.setFocusTraversable(false);
        b.setOnAction(e -> {
            Spot s = spots.get(w);
            if (w.isShown() && s.layer().getChildren().get(s.layer().getChildren().size() - 1) != w) w.toFront();
            else toggleWindow(w);
        });
        w.addOnShown(() -> {
            if (!taskButtons.containsKey(w)) {
                taskButtons.put(w, b);
                tasks.getChildren().add(b);
            }
        });
        w.addOnHidden(() -> {
            tasks.getChildren().remove(b);
            taskButtons.remove(w);
        });
    }

    private void toggleWindow(PixelWindow w) {
        Spot s = spots.get(w);
        if (w.isShown()) w.close();
        else w.open(s.layer(), s.x(), s.y());
    }

    // ------------------------------------------------------------------ меню «Пуск»

    private void buildStartMenu() {
        startMenu.getStyleClass().add("start-menu");
        startMenu.setPrefSize(230, 215);
        startMenu.setMaxSize(230, 215);
        startMenu.setLayoutX(6);
        startMenu.setLayoutY(H - TASK_H - 215);
        startMenu.setVisible(false);
        startMenu.getChildren().addAll(
                menuItem("Настройки", () -> toggleWindow(settingsWindow)),
                menuItem("О игре", () -> toggleWindow(about)),
                menuItem("Пауза", () -> engine.setPaused(true)),
                menuItem("Новая игра", this::confirmNewGame),
                menuItem("Выход", Platform::exit));
    }

    private Button menuItem(String text, Runnable action) {
        Button b = new Button(text);
        b.getStyleClass().add("menu-item");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setFocusTraversable(false);
        b.setOnAction(e -> {
            hideStartMenu();
            action.run();
        });
        return b;
    }

    private void showStartMenu() {
        startMenu.setVisible(true);
        startMenu.toFront();
        if (!PixelWindow.animations) {
            startMenu.setOpacity(1);
            startMenu.setTranslateY(0);
            return;
        }
        startMenu.setOpacity(0);
        startMenu.setTranslateY(24);
        new Timeline(new KeyFrame(Duration.millis(170),
                new KeyValue(startMenu.opacityProperty(), 1, Interpolator.EASE_OUT),
                new KeyValue(startMenu.translateYProperty(), 0, Interpolator.EASE_OUT))).play();
    }

    private void hideStartMenu() {
        if (!startMenu.isVisible()) return;
        if (!PixelWindow.animations) {
            startMenu.setVisible(false);
            return;
        }
        Timeline t = new Timeline(new KeyFrame(Duration.millis(130),
                new KeyValue(startMenu.opacityProperty(), 0, Interpolator.EASE_IN),
                new KeyValue(startMenu.translateYProperty(), 24, Interpolator.EASE_IN)));
        t.setOnFinished(e -> startMenu.setVisible(false));
        t.play();
    }

    // ------------------------------------------------------------------ пауза

    private void buildPauseLayer() {
        pauseLayer.setPrefSize(W, H);
        pauseLayer.setMinSize(W, H);
        pauseLayer.setMaxSize(W, H);
        pauseLayer.getStyleClass().add("dim");
        pauseLayer.setVisible(false);

        Label title = new Label("ПАУЗА");
        title.getStyleClass().add("title-text");
        HBox bar = new HBox(title);
        bar.getStyleClass().add("title-bar");

        Label text = new Label("Время остановлено.\nВ паузе доступны только настройки и продолжение игры.");
        text.setWrapText(true);
        text.getStyleClass().add("tiny");
        text.setStyle("-fx-font-size: 9px;");
        Button resume = new Button("ПРОДОЛЖИТЬ");
        resume.getStyleClass().addAll("pixel-button", "btn-good");
        resume.setFocusTraversable(false);
        resume.setOnAction(e -> engine.setPaused(false));
        Button options = new Button("НАСТРОЙКИ");
        options.getStyleClass().add("pixel-button");
        options.setFocusTraversable(false);
        options.setOnAction(e -> toggleWindow(settingsWindow));
        HBox buttons = new HBox(12, resume, options);
        VBox body = new VBox(16, text, buttons);
        body.setStyle("-fx-padding: 18;");

        VBox box = new VBox(bar, body);
        box.getStyleClass().add("pixel-window");
        box.setMaxSize(430, VBox.USE_PREF_SIZE);
        pauseLayer.setAlignment(Pos.TOP_CENTER);
        StackPane.setMargin(box, new javafx.geometry.Insets(110, 0, 0, 0));
        pauseLayer.getChildren().add(box);
    }

    private void showPause(boolean paused) {
        if (paused) {
            hideStartMenu();
            pauseLayer.setVisible(true);
            pauseLayer.setOpacity(PixelWindow.animations ? 0 : 1);
            if (PixelWindow.animations) {
                new Timeline(new KeyFrame(Duration.millis(200),
                        new KeyValue(pauseLayer.opacityProperty(), 1, Interpolator.EASE_OUT))).play();
            }
        } else {
            settingsWindow.close();
            if (!PixelWindow.animations) {
                pauseLayer.setVisible(false);
                return;
            }
            Timeline t = new Timeline(new KeyFrame(Duration.millis(160),
                    new KeyValue(pauseLayer.opacityProperty(), 0, Interpolator.EASE_IN)));
            t.setOnFinished(e -> pauseLayer.setVisible(false));
            t.play();
        }
    }

    // ------------------------------------------------------------------ документы клиента

    @Override
    public ObservableSet<DocumentKind> openDocuments() {
        return openDocs;
    }

    @Override
    public void toggleDocument(DocumentKind kind, Node source) {
        Client c = engine.selectedProperty().get();
        if (c == null || !engine.isRunning() || engine.isPaused() || !engine.isUnlocked(kind)) return;
        PixelWindow existing = docWindows.get(kind);
        if (existing != null && existing.isShown()) {
            existing.close();
            return;
        }
        PixelWindow w = DocumentWindows.create(kind, c, engine.dayProperty().get());
        w.addOnShown(() -> openDocs.add(kind));
        w.addOnHidden(() -> {
            if (docWindows.get(kind) == w) openDocs.remove(kind);
        });
        docWindows.put(kind, w);
        Point2D pos = switch (kind) {
            case STATEMENT -> new Point2D(768, 10);
            case CERTIFICATE -> new Point2D(768, 380);
            case ID_CARD -> new Point2D(1026, 380);
        };
        w.open(windowLayer, pos.getX(), pos.getY(), source);
    }

    private void closeDocuments() {
        for (PixelWindow w : new ArrayList<>(docWindows.values())) w.close();
    }

    // ------------------------------------------------------------------ клавиши

    private void onKey(KeyEvent e) {
        if (keysWindow.isCapturing()) {
            keysWindow.capture(e.getCode());
            e.consume();
            return;
        }
        KeyAction action = keys.actionFor(e.getCode());
        if (action == null) return;
        if (action == KeyAction.PAUSE) {
            engine.togglePause();
            e.consume();
            return;
        }
        // в паузе и между днями управление заблокировано
        if (engine.isPaused() || !engine.isRunning()) return;
        e.consume();
        switch (action) {
            case APPROVE -> {
                if (requests.isShown()) requests.approve();
            }
            case DENY -> {
                if (requests.isShown()) requests.deny();
            }
            case NEXT -> engine.selectNext();
            case STATEMENT -> toggleDocument(DocumentKind.STATEMENT, requests.docAnchor(DocumentKind.STATEMENT));
            case CERTIFICATE -> toggleDocument(DocumentKind.CERTIFICATE, requests.docAnchor(DocumentKind.CERTIFICATE));
            case ID_CARD -> toggleDocument(DocumentKind.ID_CARD, requests.docAnchor(DocumentKind.ID_CARD));
            case REQUESTS -> toggleWindow(requests);
            case MESSENGER -> toggleWindow(messenger);
            default -> { }
        }
    }

    // ------------------------------------------------------------------ диалоги

    public void showIntro() {
        DialogOverlay.show(dialogLayer, "БАНКИР: ТЕСТОВАЯ ВЕРСИЯ", List.of(
                "Добро пожаловать в «Алтын Банк».",
                "Перед тобой клиенты, документы и приказы руководства. Честных одобряй, подозрительным отказывай.",
                "Каждые несколько дней приходят новые приказы и новые документы. Репутацию видят все: от неё зависит, как с тобой говорят шеф и коллеги.",
                "30 дней, один день - 10 минут. Удачи."),
                "НАЧАТЬ СМЕНУ", this::startGame);
    }

    private void startGame() {
        closeDocuments();
        engine.newGame();
        requests.open(windowLayer, spots.get(requests).x(), spots.get(requests).y());
    }

    private void confirmNewGame() {
        engine.setPaused(true);
        DialogOverlay.show(dialogLayer, "НОВАЯ ИГРА", List.of("Начать заново? Весь прогресс будет потерян."),
                "ДА, ЗАНОВО", this::startGame, "ОТМЕНА", null);
    }

    private static String sign(int v) {
        return v > 0 ? "+" + v : String.valueOf(v);
    }

    private void showDaySummary(DaySummary s) {
        List<String> lines = new ArrayList<>(List.of(
                "Обслужено клиентов: " + s.served() + " (одобрено " + s.approved() + ", отказано " + s.denied() + ")",
                "Верных решений: " + s.correct() + " из " + s.served(),
                "Исходы кредитов за день: вернули " + s.repaid() + ", не вернули " + s.defaulted(),
                "Не обслужено: " + s.notServed(),
                "Репутация: " + s.reputation() + " (" + sign(s.repChange()) + ")",
                "Капитал банка: " + Fmt.money(s.capital())));
        if (!engine.rules().unlockedOn(s.day() + 1).isEmpty()) {
            lines.add("Шеф сообщил: завтра ожидаются новые приказы.");
        }
        DialogOverlay.show(dialogLayer, "ДЕНЬ " + s.day() + " ЗАВЕРШЁН", lines, "К СЛЕДУЮЩЕМУ ДНЮ", engine::beginNextDay);
    }

    private void showGameEnd(DaySummary s) {
        int pct = s.served() == 0 ? 0 : Math.round(s.correct() * 100f / s.served());
        List<String> lines = List.of(
                "Все 30 рабочих дней позади.",
                "Обслужено: " + s.served() + ", верных решений: " + s.correct() + " (" + pct + "%)",
                "Кредитов возвращено: " + s.repaid() + ", не возвращено: " + s.defaulted(),
                "Итоговая репутация: " + s.reputation() + " - «" + ReputationTier.of(s.reputation()).title() + "»",
                "Капитал банка: " + Fmt.money(s.capital()));
        DialogOverlay.show(dialogLayer, "СМЕНА ОКОНЧЕНА", lines, "НОВАЯ ИГРА", this::startGame, "ВЫЙТИ", Platform::exit);
    }
}
