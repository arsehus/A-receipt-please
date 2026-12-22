package kz.iitu.banker.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.IntegerBinding;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import javafx.geometry.Bounds;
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
import kz.iitu.banker.logic.GameConfig;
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
    static final double TASK_H = 40;
    /** Ключ настройки: окно «Добро пожаловать» уже показано. */
    public static final String WELCOME_SEEN = "welcome.seen";

    private record Spot(Pane layer, double x, double y) {}

    private final GameEngine engine;
    private final SettingsDao settings;
    private final KeyBindings keys;

    private final Wallpaper wallpaper = new Wallpaper(W, H);
    private final Pane iconLayer = layer(false);
    private final Pane windowLayer = layer(false);
    private final Pane dialogLayer = layer(false);
    /** Системные окна (настройки, «О игре»): выше затемнения паузы, поэтому доступны и в паузе. */
    private final Pane settingsLayer = layer(false);
    /** Слой обучения: выше панели задач (чтобы подсветить часы), но не перехватывает клики, кроме подписи. */
    private final Pane tutorialLayer = layer(false);
    private final Pane hintLayer = layer(false);
    /** Затемнение паузы: закрывает только рабочий стол над панелью задач и гасит все клики по нему. */
    private final Pane pauseLayer = new Pane();
    private final HBox taskbar = new HBox(8);
    private final HBox tasks = new HBox(6);
    private final VBox startMenu = new VBox(2);
    private final Button startButton = new Button();
    private final Button pauseButton = new Button();
    private final javafx.scene.Node pauseGlyph = ControlIcons.pause();
    private final javafx.scene.Node playGlyph = ControlIcons.play();
    private final Label hint = new Label();
    private Timeline startMenuAnim;
    private Timeline pauseAnim;
    private Timeline hintAnim;

    private final RequestsWindow requests;
    private final MessengerWindow messenger;
    private final KeysWindow keysWindow;
    private final AboutWindow about = new AboutWindow();
    private final StatsWindow stats;
    private final Sound sound;
    private final javafx.beans.property.IntegerProperty fresh = new javafx.beans.property.SimpleIntegerProperty();
    private PixelWindow analysis, lens;
    private final Pane inspectionLayer = layer(false);
    private final VBox notices = new VBox(5);
    private final SettingsWindow settingsWindow;
    private final Tutorial tutorial;
    private Node messengerIconNode;
    private final Label dayLabel = statusLabel();
    private final Label clockLabel = statusLabel();

    private final Map<PixelWindow, Spot> spots = new LinkedHashMap<>();
    private final Map<PixelWindow, Button> taskButtons = new LinkedHashMap<>();
    private final Map<DocumentKind, PixelWindow> docWindows = new EnumMap<>(DocumentKind.class);
    private final ObservableSet<DocumentKind> openDocs = FXCollections.observableSet();

    public DesktopView(GameEngine engine, SettingsDao settings, KeyBindings keys) {
        this.engine = engine;
        this.settings = settings;
        this.keys = keys;
        setClip(new javafx.scene.shape.Rectangle(W, H));
        setPrefSize(W, H);
        setMinSize(W, H);
        setMaxSize(W, H);

        requests = new RequestsWindow(engine, this, keys);
        messenger = new MessengerWindow(engine);
        keysWindow = new KeysWindow(keys, requests::refresh);
        stats = new StatsWindow(engine);
        sound = new Sound(settings);
        settingsWindow = new SettingsWindow(settings, this::applyTheme, wallpaper, sound,
                () -> showSaves(SaveMenu.Mode.SAVE), () -> showSaves(SaveMenu.Mode.LOAD));
        notices.setMouseTransparent(true);
        notices.setPrefWidth(420);
        notices.setLayoutX(W - 435);
        notices.setLayoutY(38);
        notices.setAlignment(Pos.TOP_RIGHT);
        requests.addOnShown(() -> fresh.set(0));
        engine.activeProperty().addListener((o, a, b) -> {
            fresh.set(b != null && !requests.isShown() ? 1 : 0);
            if (b != null && engine.isRunning()) sound.notify(false);
        });
        engine.messages().addListener((javafx.collections.ListChangeListener<kz.iitu.banker.model.ChatMessage>) ch -> {
            while (ch.next()) if (ch.wasAdded() && engine.isRunning()) sound.notify(true);
        });
        engine.setOnOutcome(this::toast);
        engine.reputationProperty().addListener((o, a, b) -> {
            if (engine.isRunning()) toast("Репутация " + sign(b.intValue() - a.intValue()));
        });

        buildIcons();
        buildTaskbar();
        buildStartMenu();
        buildPauseLayer();
        tutorial = new Tutorial(engine, settings, requests, messenger, new Tutorial.Targets(
                () -> boundsOf(requests.cardAnchor()), () -> boundsOf(requests.ordersAnchor()),
                () -> boundsOf(requests.lockedDocAnchor()), () -> boundsOf(requests.decisionAnchor()),
                () -> boundsOf(messengerIconNode), () -> boundsOf(dayLabel, clockLabel)), tutorialLayer);

        spots.put(requests, new Spot(windowLayer, 100, 10));
        spots.put(messenger, new Spot(windowLayer, 220, 70));
        spots.put(stats, new Spot(windowLayer, 190, 28));
        spots.put(keysWindow, new Spot(windowLayer, 300, 60));
        spots.put(about, new Spot(settingsLayer, 320, 60));
        spots.put(settingsWindow, new Spot(settingsLayer, 286, 82));
        track(requests, "Заявки");
        track(messenger, "Мессенджер");
        track(stats, "Статистика");
        track(keysWindow, "Управление");
        track(about, "О игре");
        track(settingsWindow, "Настройки");

        hint.getStyleClass().add("hint-label");
        hint.setVisible(false);
        hint.setMouseTransparent(true);
        hintLayer.setMouseTransparent(true);
        hintLayer.getChildren().add(hint);

        // порядок слоёв: рабочий стол -> окна -> затемнение паузы -> панель задач -> меню «Пуск» -> системные окна -> диалоги
        getChildren().addAll(wallpaper, iconLayer, windowLayer, pauseLayer, taskbar, startMenu, tutorialLayer, inspectionLayer, settingsLayer, hintLayer, notices, dialogLayer);

        // закрыть выписку и другие документы, когда клиент сменился
        engine.activeProperty().addListener((o, a, b) -> closeDocuments());
        engine.runningProperty().addListener((o, a, b) -> {
            if (!b) closeDocuments();
        });
        engine.pausedProperty().addListener((o, a, b) -> showPause(b));
        engine.setOnError(msg -> DialogOverlay.show(dialogLayer, "ОШИБКА БАЗЫ ДАННЫХ",
                List.of(msg, "Игра продолжает работу, но часть данных могла не сохраниться."), "ПОНЯТНО", null));
        // «Статистика» открывается после первого завершённого дня; закрыть окно, если партия началась заново
        engine.completedDaysProperty().addListener((o, a, b) -> {
            if (b.intValue() == 0) stats.close();
        });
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

    /** Границы узлов (их объединение) в координатах рабочего стола; null, если ни один сейчас не показан. */
    Bounds boundsOf(Node... nodes) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        boolean any = false;
        for (Node n : nodes) {
            if (n == null || n.getScene() == null || !n.isVisible()) continue;
            Bounds b = sceneToLocal(n.localToScene(n.getBoundsInLocal()));
            if (b == null) continue;
            minX = Math.min(minX, b.getMinX());
            minY = Math.min(minY, b.getMinY());
            maxX = Math.max(maxX, b.getMaxX());
            maxY = Math.max(maxY, b.getMaxY());
            any = true;
        }
        return any ? new javafx.geometry.BoundingBox(minX, minY, maxX - minX, maxY - minY) : null;
    }

    public Tutorial tutorial() { return tutorial; }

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
        iconLayer.getChildren().add(placeIcon("icon.requests", PixelArt.REQUESTS, "Заявки", 8, 20, requests, Bindings.createIntegerBinding(fresh::get, fresh), null, null));
        IntegerBinding unread = Bindings.createIntegerBinding(() -> {
            int sum = 0;
            for (Sender s : Sender.values()) sum += engine.unreadProperty(s).get();
            return sum;
        }, unreadProps());
        Node messengerIcon = placeIcon("icon.messenger", PixelArt.CHAT, "Мессенджер", 8, 130, messenger, unread, null, null);
        messengerIconNode = messengerIcon;
        iconLayer.getChildren().add(messengerIcon);
        BooleanBinding statsLocked = engine.completedDaysProperty().lessThan(1);
        iconLayer.getChildren().add(placeIcon("icon.stats", PixelArt.STATS, "Статистика", 8, 240, stats, null, statsLocked,
                "Откроется после первого рабочего дня"));
        iconLayer.getChildren().add(placeIcon("icon.controls", PixelArt.KEYBOARD, "Управление", 8, 350, keysWindow, null, null, null));
    }

    private javafx.beans.Observable[] unreadProps() {
        List<javafx.beans.Observable> list = new ArrayList<>();
        for (Sender s : Sender.values()) list.add(engine.unreadProperty(s));
        return list.toArray(new javafx.beans.Observable[0]);
    }

    private Node placeIcon(String assetKey, String[] art, String text, double x, double y, PixelWindow window,
                           IntegerBinding badgeCount, BooleanBinding locked, String lockedHint) {
        Node image = Assets.icon(assetKey, art, 4, 48);
        StackPane imageBox = new StackPane(image);
        imageBox.setMinSize(48, 48);
        imageBox.setPrefSize(48, 48);
        imageBox.setMaxSize(48, 48);
        if (locked != null) {
            Node lock = PixelArt.icon(PixelArt.LOCK, 2);
            StackPane.setAlignment(lock, Pos.BOTTOM_RIGHT);
            lock.visibleProperty().bind(locked);
            image.opacityProperty().bind(Bindings.when(locked).then(0.5).otherwise(1.0));
            imageBox.getChildren().add(lock);
        }
        Label label = new Label(text);
        label.getStyleClass().add("desktop-icon-label");
        VBox box = new VBox(5, imageBox, label);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("desktop-icon");
        box.setPrefWidth(96);
        label.setMinWidth(Region.USE_PREF_SIZE);
        box.setOnMouseClicked(e -> {
            if (locked != null && locked.get()) showHint(lockedHint, x + 100, y + 16);
            else toggleWindow(window, imageBox);
        });
        StackPane holder = new StackPane(box);
        if (badgeCount != null) {
            Label badge = new Label();
            badge.getStyleClass().add("badge");
            badge.textProperty().bind(Bindings.createStringBinding(
                    () -> badgeCount.get() > 99 ? "99+" : String.valueOf(badgeCount.get()), badgeCount));
            badge.visibleProperty().bind(badgeCount.greaterThan(0));
            badge.setMouseTransparent(true);
            StackPane.setAlignment(badge, Pos.TOP_RIGHT);
            holder.getChildren().add(badge);
        }
        holder.setLayoutX(x);
        holder.setLayoutY(y);
        return holder;
    }

    /** Короткая серая подсказка рядом с иконкой; одна анимация на всё, предыдущая останавливается. */
    private void showHint(String text, double x, double y) {
        hint.setText(text);
        hint.setLayoutX(x);
        hint.setLayoutY(y);
        hint.setVisible(true);
        if (hintAnim != null) hintAnim.stop();
        boolean anim = PixelWindow.animations;
        hint.setOpacity(anim ? 0 : 1);
        hintAnim = new Timeline(
                new KeyFrame(Duration.millis(anim ? 140 : 1), new KeyValue(hint.opacityProperty(), 1)),
                new KeyFrame(Duration.millis(2000), new KeyValue(hint.opacityProperty(), 1)),
                new KeyFrame(Duration.millis(2300), new KeyValue(hint.opacityProperty(), 0)));
        hintAnim.setOnFinished(e -> hint.setVisible(false));
        hintAnim.play();
    }

    // ------------------------------------------------------------------ панель задач

    private void buildTaskbar() {
        tasks.setAlignment(Pos.CENTER_LEFT);
        taskbar.setPrefSize(W, TASK_H);
        taskbar.setMinSize(W, TASK_H);
        taskbar.setMaxSize(W, TASK_H);
        taskbar.setLayoutY(H - TASK_H);
        taskbar.getStyleClass().add("taskbar");

        Label startText = new Label("ПУСК");
        startText.getStyleClass().add("start-text");
        HBox startContent = new HBox(8, Assets.icon("icon.start", PixelArt.LOGO, 2, 24), startText);
        startContent.setAlignment(Pos.CENTER);
        startButton.setGraphic(startContent);
        startButton.getStyleClass().add("start-button");
        startButton.setFocusTraversable(false);
        startButton.setOnAction(e -> {
            if (startMenu.isVisible()) hideStartMenu();
            else showStartMenu();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label day = dayLabel;
        day.textProperty().bind(Bindings.concat("ДЕНЬ ", engine.dayProperty(), "/", GameEngine.TOTAL_DAYS));
        Label clock = clockLabel;
        clock.textProperty().bind(Bindings.createStringBinding(() -> Fmt.clock(engine.minuteProperty().get()), engine.minuteProperty()));
        Label rep = statusLabel();
        rep.textProperty().bind(Bindings.concat("РЕП ", engine.reputationProperty()));
        engine.reputationProperty().addListener((o, a, b) -> colorRep(rep));
        colorRep(rep);
        Label bank = statusLabel();
        bank.textProperty().bind(Bindings.createStringBinding(
                () -> "БАНК " + Fmt.shortMoney(engine.capitalProperty().get()), engine.capitalProperty()));

        // одна компактная кнопка без подписей: две полосы, пока игра идёт, и треугольник на паузе
        pauseButton.getStyleClass().add("task-icon-button");
        pauseButton.setFocusTraversable(false);
        pauseButton.setGraphic(pauseGlyph);
        pauseButton.setAccessibleText("Пауза");
        // между сменами (приветствие, итоги дня) ставить на паузу нечего, поэтому кнопки там нет
        // место на панели задач остаётся занятым (managed), иначе значок внутри не успевает пересчитать положение
        pauseButton.visibleProperty().bind(engine.runningProperty());
        pauseButton.setOnAction(e -> engine.togglePause());

        taskbar.getChildren().addAll(startButton, tasks, spacer, day, clock, rep, bank, pauseButton);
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
            case HIGH -> "#b6ffc8";
            case MID -> "#ffe9a0";
            case LOW -> "#ffb4ab";
        };
        rep.setStyle("-fx-padding: 0 6 0 6; -fx-text-fill: " + color + ";");
    }

    private void track(PixelWindow w, String title) {
        Button b = new Button(title);
        b.getStyleClass().add("task-button");
        if (w == messenger) {
            b.textProperty().bind(Bindings.createStringBinding(() -> {
                int n = java.util.Arrays.stream(Sender.values()).mapToInt(s -> engine.unreadProperty(s).get()).sum();
                return title + (n > 0 ? " +" + n : "");
            }, unreadProps()));
        }
        b.setFocusTraversable(false);
        // на паузе кнопки обычных окон недоступны; настройки и «О игре» работают
        if (w != settingsWindow) b.disableProperty().bind(engine.pausedProperty());
        b.setOnAction(e -> {
            Spot s = spots.get(w);
            if (w.isShown() && s.layer().getChildren().get(s.layer().getChildren().size() - 1) != w) w.toFront();
            else toggleWindow(w, null);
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

    private void toggleWindow(PixelWindow w, Node source) {
        Spot s = spots.get(w);
        if (w.isShown()) w.close();
        else w.open(s.layer(), s.x(), s.y(), source);
    }

    // ------------------------------------------------------------------ меню «Пуск»

    private void buildStartMenu() {
        startMenu.getStyleClass().add("start-menu");
        startMenu.setPrefWidth(250);
        startMenu.setMaxWidth(250);
        startMenu.setLayoutX(6);
        startMenu.layoutYProperty().bind(startMenu.heightProperty().negate().add(H - TASK_H));
        startMenu.setVisible(false);

        Button pauseItem = new Button();
        pauseItem.getStyleClass().add("menu-item");
        pauseItem.setMaxWidth(Double.MAX_VALUE);
        pauseItem.setFocusTraversable(false);
        pauseItem.textProperty().bind(Bindings.when(engine.pausedProperty()).then("Продолжить").otherwise("Пауза"));
        pauseItem.visibleProperty().bind(engine.runningProperty());
        pauseItem.managedProperty().bind(engine.runningProperty());
        pauseItem.setOnAction(e -> {
            hideStartMenu();
            engine.togglePause();
        });

        Button magnify = menuItem("Лупа", this::showLens);
        magnify.visibleProperty().bind(engine.dayProperty().greaterThanOrEqualTo(3).and(engine.activeProperty().isNotNull()));
        magnify.managedProperty().bind(magnify.visibleProperty());
        startMenu.getChildren().addAll(magnify,
                menuItem("Настройки", () -> toggleWindow(settingsWindow, null)),
                menuItem("Управление", () -> toggleWindow(keysWindow, null)),
                menuItem("О игре", () -> toggleWindow(about, null)),
                menuItem("Обучение", this::confirmTutorialRestart),
                pauseItem,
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
        if (!text.equals("Настройки") && !text.equals("Лупа")) b.disableProperty().bind(engine.pausedProperty());
        return b;
    }

    private void showStartMenu() {
        if (startMenuAnim != null) startMenuAnim.stop();
        startMenu.setVisible(true);
        startMenu.toFront();
        if (!PixelWindow.animations) {
            startMenu.setOpacity(1);
            startMenu.setTranslateY(0);
            return;
        }
        startMenu.setOpacity(0);
        startMenu.setTranslateY(20);
        startMenuAnim = new Timeline(new KeyFrame(Duration.millis(150),
                new KeyValue(startMenu.opacityProperty(), 1, Interpolator.EASE_OUT),
                new KeyValue(startMenu.translateYProperty(), 0, Interpolator.EASE_OUT)));
        startMenuAnim.play();
    }

    private void hideStartMenu() {
        if (!startMenu.isVisible()) return;
        if (startMenuAnim != null) startMenuAnim.stop();
        if (!PixelWindow.animations) {
            startMenu.setVisible(false);
            return;
        }
        // остановленная анимация onFinished не вызывает, поэтому быстрый повторный показ не спрячет меню
        Timeline t = new Timeline(new KeyFrame(Duration.millis(110),
                new KeyValue(startMenu.opacityProperty(), 0, Interpolator.EASE_IN),
                new KeyValue(startMenu.translateYProperty(), 20, Interpolator.EASE_IN)));
        t.setOnFinished(e -> startMenu.setVisible(false));
        startMenuAnim = t;
        t.play();
    }

    // ------------------------------------------------------------------ пауза

    private void buildPauseLayer() {
        pauseLayer.setPrefSize(W, H - TASK_H);
        pauseLayer.setMinSize(W, H - TASK_H);
        pauseLayer.setMaxSize(W, H - TASK_H);
        pauseLayer.getStyleClass().add("pause-dim");
        pauseLayer.setVisible(false);
    }

    /**
     * Пауза: время останавливает движок (Timeline часов), а здесь только интерфейс: затемнение рабочего стола
     * перехватывает все клики, кнопка на панели задач меняет значок, кнопки окон в панели задач гаснут.
     */
    private void showPause(boolean paused) {
        about.setDisable(paused);
        if (paused) about.close();
        pauseButton.setGraphic(paused ? playGlyph : pauseGlyph);
        pauseButton.setAccessibleText(paused ? "Продолжить" : "Пауза");
        pauseButton.getStyleClass().remove("paused");
        if (paused) pauseButton.getStyleClass().add("paused");

        if (pauseAnim != null) pauseAnim.stop();
        if (paused) {
            hideStartMenu();
            pauseLayer.setMouseTransparent(false);
            pauseLayer.setVisible(true);
            if (!PixelWindow.animations) {
                pauseLayer.setOpacity(1);
                return;
            }
            pauseLayer.setOpacity(0);
            pauseAnim = new Timeline(new KeyFrame(Duration.millis(160),
                    new KeyValue(pauseLayer.opacityProperty(), 1, Interpolator.EASE_OUT)));
            pauseAnim.play();
        } else {
            pauseLayer.setMouseTransparent(true); // клики проходят сразу, пока затемнение гаснет
            if (!PixelWindow.animations) {
                pauseLayer.setVisible(false);
                return;
            }
            Timeline t = new Timeline(new KeyFrame(Duration.millis(130),
                    new KeyValue(pauseLayer.opacityProperty(), 0, Interpolator.EASE_IN)));
            t.setOnFinished(e -> pauseLayer.setVisible(false));
            pauseAnim = t;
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
        Client c = engine.activeProperty().get();
        if (c == null || !engine.isRunning() || engine.isPaused() || !engine.isUnlocked(kind)) return;
        PixelWindow existing = docWindows.get(kind);
        if (existing != null && existing.isShown()) {
            existing.close();
            return;
        }
        PixelWindow w = DocumentWindows.create(kind, c, engine.dayProperty().get(), this::showAnalysis, this::showLens);
        w.addOnShown(() -> openDocs.add(kind));
        w.addOnHidden(() -> {
            if (docWindows.get(kind) == w) openDocs.remove(kind);
        });
        docWindows.put(kind, w);
        Point2D pos = switch (kind) {
            case STATEMENT -> new Point2D(758, 10);
            case CERTIFICATE -> new Point2D(754, 355);
            case ID_CARD -> new Point2D(1026, 380);
        };
        w.open(windowLayer, pos.getX(), pos.getY(), source);
    }

    private void showAnalysis() {
        Client c = engine.activeProperty().get();
        if (c == null || engine.isPaused() || engine.dayProperty().get() < 2) return;
        if (analysis == null) analysis = StatementTools.analysis(c);
        analysis.open(windowLayer, 520, 74);
    }

    private void showLens() {
        hideStartMenu();
        Client c = engine.activeProperty().get();
        if (c == null || engine.dayProperty().get() < 3) return;
        if (lens == null) lens = StatementTools.lens(c, engine.dayProperty().get());
        lens.open(inspectionLayer, 65, 130);
    }

    private void closeDocuments() {
        if (analysis != null) analysis.close();
        if (lens != null) lens.close();
        lens = analysis = null;
        for (PixelWindow w : new ArrayList<>(docWindows.values())) w.close();
    }

    // ------------------------------------------------------------------ клавиши

    private void onKey(KeyEvent e) {
        if (!dialogLayer.getChildren().isEmpty()) {
            if (!inside(e.getTarget(), dialogLayer) && e.getCode() != javafx.scene.input.KeyCode.TAB) e.consume();
            return;
        }
        if (!engine.isPaused() && keysWindow.isCapturing()) {
            keysWindow.capture(e.getCode());
            e.consume();
            return;
        }
        KeyAction action = keys.actionFor(e.getCode());
        if (action == KeyAction.PAUSE) {
            engine.togglePause();
            e.consume();
            return;
        }
        if (engine.isPaused()) {
            // в паузе клавиатура не должна «нажимать» окна и документы (Пробел/Enter на кнопке и т. п.)
            Object t = e.getTarget();
            boolean allowed = inside(t, taskbar) || inside(t, startMenu) || inside(t, settingsLayer) || inside(t, inspectionLayer) || inside(t, dialogLayer);
            if (!allowed) e.consume();
            return;
        }
        if (action == null) return;
        // между днями управление заблокировано
        if (!engine.isRunning()) return;
        e.consume();
        switch (action) {
            case APPROVE -> {
                if (requests.isShown()) requests.approve();
            }
            case DENY -> {
                if (requests.isShown()) requests.deny();
            }
            case STATEMENT -> toggleDocument(DocumentKind.STATEMENT, requests.docAnchor(DocumentKind.STATEMENT));
            case CERTIFICATE -> toggleDocument(DocumentKind.CERTIFICATE, requests.docAnchor(DocumentKind.CERTIFICATE));
            case ID_CARD -> toggleDocument(DocumentKind.ID_CARD, requests.docAnchor(DocumentKind.ID_CARD));
            case REQUESTS -> toggleWindow(requests, null);
            case MESSENGER -> toggleWindow(messenger, null);
            default -> { }
        }
    }

    // ------------------------------------------------------------------ диалоги

    public void dispose() { sound.close(); }

    private void toast(String message) {
        Label item = new Label(message);
        item.getStyleClass().add("notice");
        if (notices.getChildren().size() >= 4) notices.getChildren().remove(0);
        notices.getChildren().add(item);
        item.setOpacity(0);
        Timeline t = new Timeline(
                new KeyFrame(Duration.millis(100), new KeyValue(item.opacityProperty(), 1)),
                new KeyFrame(Duration.millis(2050), new KeyValue(item.opacityProperty(), 1)),
                new KeyFrame(Duration.millis(2450), new KeyValue(item.opacityProperty(), 0)));
        t.setOnFinished(e -> notices.getChildren().remove(item));
        t.play();
    }

    public void showIntro() {
        sound.start();
        showSaves(SaveMenu.Mode.START);
    }

    private void showSaves(SaveMenu.Mode mode) {
        new SaveMenu(dialogLayer, engine, tutorial, mode, this::beginNewGame, progress -> {
            tutorial.stop();
            closeDocuments();
            notices.getChildren().clear();
            messenger.close();
            stats.close();
            settingsWindow.close();
            Spot spot = spots.get(requests);
            requests.open(windowLayer, spot.x(), spot.y());
            tutorial.resume(progress);
            engine.setPaused(false);
            toast("Игра загружена");
        }, this::toast).show();
    }

    private void beginNewGame() {
        if (settings.getBool(WELCOME_SEEN, false)) startGame();
        else showWelcome();
    }

    private void showWelcome() {
        DialogOverlay.show(dialogLayer, "ДОБРО ПОЖАЛОВАТЬ", null, List.of(
                "# Вы - сотрудник кредитного отдела",
                "В «Алтын Банке» клиенты просят кредит или рассрочку. Заявка всегда одна: решите по ней - появится следующая. Очереди нет.",
                "# Как принять решение",
                "Изучите анкету и сверьтесь с приказами руководства: одобряйте тех, кто вернёт деньги, и отказывайте тем, кому платёж не по силам. "
                        + "Красивая анкета ничего не гарантирует: верное решение зависит от финансовой состоятельности клиента.",
                "# Что вас ждёт",
                "Репутация зависит от качества решений и от того, вернули ли клиенты деньги, а не от скорости. Один день - "
                        + (GameConfig.DAY_SECONDS / 60) + " минут, всего 30 дней. Со временем появятся выписки, новые приказы и проверка документов.",
                "Сейчас - короткое обучение прямо на рабочем столе. Его можно пропустить."),
                "К ОБУЧЕНИЮ", () -> {
                    settings.put(WELCOME_SEEN, "true");
                    startGame();
                }, null, null);
    }

    private void startGame() {
        closeDocuments();
        tutorial.stop();
        notices.getChildren().clear();
        messenger.close();
        engine.newGame();
        Spot spot = spots.get(requests);
        requests.open(windowLayer, spot.x(), spot.y());
        tutorial.startIfNeeded(); // только на первом дне и пока обучение не пройдено и не пропущено
    }

    private void confirmTutorialRestart() {
        boolean wasPaused = engine.isPaused();
        engine.setPaused(true);
        DialogOverlay.show(dialogLayer, "ОБУЧЕНИЕ", List.of("Начать новую игру и пройти обучение заново? Несохранённый прогресс будет потерян."),
                "ДА, ЗАНОВО", () -> {
                    settings.put(Tutorial.KEY_DONE, "false");
                    startGame();
                }, "ОТМЕНА", () -> {
                    if (!wasPaused) engine.setPaused(false);
                });
    }

    private void confirmNewGame() {
        boolean wasPaused = engine.isPaused();
        engine.setPaused(true);
        // «Отмена» возвращает игру в то состояние, в котором она была до вопроса
        DialogOverlay.show(dialogLayer, "НОВАЯ ИГРА", List.of("Начать заново? Несохранённый прогресс будет потерян."),
                "ДА, ЗАНОВО", this::startGame, "ОТМЕНА", () -> {
                    if (!wasPaused) engine.setPaused(false);
                });
    }

    private static String sign(int v) {
        return v > 0 ? "+" + v : String.valueOf(v);
    }

    private void showDaySummary(DaySummary s) {
        boolean first = s.day() == 1;
        List<String> lines = new ArrayList<>();
        if (first) lines.add("# Итоги первой смены");
        lines.add("Верных решений: " + s.correct() + " из " + s.served() + ".");
        if (s.served() > 0 && s.correct() < s.served()) {
            lines.add("Ошибки: одобрено опасных заявок - " + s.dangerApproved()
                    + ", отказано надёжным клиентам - " + s.goodDenied() + ".");
        } else if (s.served() > 0) {
            lines.add("Ошибок нет.");
        }
        if (s.unfinished() > 0) lines.add("Одна заявка осталась без решения: смена закончилась.");
        lines.add("Принято решений: " + s.served() + " (одобрено " + s.approved() + ", отказано " + s.denied()
                + "). Количество на репутацию не влияет, важно качество.");
        lines.add("Исходы кредитов за день: вернули " + s.repaid() + ", не вернули " + s.defaulted() + ".");
        lines.add("Репутация: " + s.reputation() + " (" + sign(s.repChange()) + ")."
                + (first ? " Она растёт, когда клиенты возвращают деньги, и падает, когда не возвращают: исходы видны в уведомлениях. Ноль к концу дня означает увольнение." : ""));
        lines.add("Капитал банка: " + Fmt.money(s.capital()));
        if (first) {
            lines.add("# Что открылось");
            lines.add("Теперь на рабочем столе доступна «Статистика».");
        }
        for (DocumentKind k : DocumentKind.values()) {
            if (k.unlockDay() == s.day() + 1) lines.add("Завтра к заявкам добавится документ: «" + k.label() + "».");
        }
        if (!engine.rules().unlockedOn(s.day() + 1).isEmpty()) {
            lines.add("Утром проверьте новый приказ в «Новостях банка».");
        }
        DialogOverlay.show(dialogLayer, "ДЕНЬ " + s.day() + " ЗАВЕРШЁН", lines, "К СЛЕДУЮЩЕМУ ДНЮ", () -> {
            engine.beginNextDay();
            if (first) showHint("Открыта «Статистика»", 110, 565);
        });
    }

    private void showGameEnd(DaySummary s) {
        int pct = s.served() == 0 ? 0 : Math.round(s.correct() * 100f / s.served());
        List<String> lines = List.of(
                engine.isFired() ? "В конце смены ваша репутация равна нулю. Сдайте пропуск. День " + s.day() + "."
                        : "Все 30 рабочих дней позади.",
                "Обслужено: " + s.served() + ", верных решений: " + s.correct() + " (" + pct + "%)",
                "Кредитов возвращено: " + s.repaid() + ", не возвращено: " + s.defaulted(),
                "Итоговая репутация: " + s.reputation() + " - «" + ReputationTier.of(s.reputation()).title() + "»",
                "Капитал банка: " + Fmt.money(s.capital()));
        DialogOverlay.show(dialogLayer, engine.isFired() ? "ВЫ УВОЛЕНЫ" : "СМЕНА ОКОНЧЕНА", lines, "НОВАЯ ИГРА", this::startGame, "ВЫЙТИ", Platform::exit);
    }
}
