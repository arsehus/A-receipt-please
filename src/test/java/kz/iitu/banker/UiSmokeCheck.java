package kz.iitu.banker;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Labeled;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.StackPane;
import javafx.scene.robot.Robot;
import javafx.scene.shape.Polygon;
import javafx.stage.Stage;
import kz.iitu.banker.db.Database;
import kz.iitu.banker.db.SettingsDao;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.KeyBindings;
import kz.iitu.banker.ui.DesktopView;
import kz.iitu.banker.ui.Fonts;
import kz.iitu.banker.ui.PixelWindow;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/**
 * Ручная проверка интерфейса (не JUnit): запускается под Xvfb, кликает настоящей мышью-роботом по окнам,
 * проверяет паузу, открытие/закрытие окон и масштаб, делает снимки экрана.
 * Запуск: см. docs/UI_SMOKE_CHECK.md. Использует временную базу, а не banker.db.
 */
public class UiSmokeCheck extends Application {
    private static final String SHOTS = System.getProperty("smoke.shots", "/tmp/smoke-shots");

    private Stage stage;
    private Scene scene;
    private Robot robot;
    private GameEngine engine;
    private DesktopView desktop;
    private Database db;
    private final List<String> results = new ArrayList<>();
    private int failures;

    @Override
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        Fonts.load();
        Path dbFile = Path.of(System.getProperty("smoke.db", "/tmp/smoke-ui.db"));
        Files.deleteIfExists(dbFile);
        db = new Database(dbFile.toString());
        SettingsDao settings = new SettingsDao(db);
        // этот тест проверяет рабочий стол, а не обучение (его проверяет Stage4Checks): отмечаем и приветствие, и обучение как пройденные
        settings.put(DesktopView.WELCOME_SEEN, "true");
        settings.put("tutorial.done", "true");
        KeyBindings keys = new KeyBindings(settings);
        engine = new GameEngine(db);
        desktop = new DesktopView(engine, settings, keys);
        StackPane root = new StackPane(new Group(desktop));
        root.setStyle("-fx-background-color: #05050e;");
        DoubleBinding scale = Bindings.createDoubleBinding(
                () -> Math.min(root.getWidth() / DesktopView.W, root.getHeight() / DesktopView.H),
                root.widthProperty(), root.heightProperty());
        desktop.scaleXProperty().bind(scale);
        desktop.scaleYProperty().bind(scale);
        scene = new Scene(root, DesktopView.W, DesktopView.H);
        scene.getStylesheets().add(Main.class.getResource("/css/style.css").toExternalForm());
        desktop.attach(scene);
        stage.setTitle("A receipt, please");
        stage.setX(0);
        stage.setY(0);
        stage.setScene(scene);
        stage.show();
        robot = new Robot();
        desktop.showIntro();
        Files.createDirectories(Path.of(SHOTS));
        Thread t = new Thread(this::run, "smoke");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ сценарий

    private void run() {
        try {
            sleep(1200);
            // 1. название
            check("заголовок окна = A receipt, please", "A receipt, please".equals(fx(() -> stage.getTitle())));
            List<String> texts = fx(this::allTexts);
            check("в видимом интерфейсе нет старого названия", texts.stream().noneMatch(s -> {
                String l = s.toLowerCase();
                return l.contains("банкир") || l.contains("banker");
            }));
            check("приветствие с названием показано", texts.contains("A RECEIPT, PLEASE"));
            check("на приветствии нет кнопки паузы", !pauseButtonVisible());
            shot("01_intro");

            // 2. старт смены
            click(fx(() -> button("НАЧАТЬ СМЕНУ")));
            sleep(900);
            check("смена идёт после старта", fx(() -> engine.isRunning()));
            check("окно «Заявки клиентов» открылось", titles().contains("Заявки клиентов"));
            check("кнопка паузы появилась, без текста", pauseButtonVisible() && fx(() -> pauseButton().getText() == null || pauseButton().getText().isEmpty()));
            check("в игре на кнопке значок Pause (две полосы), не Play", fx(() -> !(pauseButton().getGraphic() instanceof Polygon)));

            // дождаться клиента
            check("первая заявка появилась сразу после старта смены (до 2 с)", waitFor(() -> fx(() -> engine.activeProperty().get() != null), 2000));
            sleep(500);
            check("значок Pause по центру кнопки", glyphCentered());
            shot("02_requests_light");

            // 3. открыть/закрыть каждое окно
            for (String icon : List.of("Мессенджер", "Управление")) openCloseByIcon(icon);
            // статистика заблокирована
            click(fx(() -> desktopIcon("Статистика")));
            sleep(400);
            check("«Статистика» заблокирована до конца первого дня", !titles().contains("Статистика"));
            check("при клике по замку показана подсказка", fx(() -> visibleHint() != null));
            shot("03_stats_locked_hint");
            openCloseByStart("Настройки", "Настройки");
            openCloseByStart("О игре", "О игре");

            // 4. «О игре»: одна область прокрутки
            clickStart("О игре");
            sleep(600);
            int sp = fx(() -> countIn(windowByTitle("О игре"), ".scroll-pane"));
            check("в «О игре» ровно одна область прокрутки (без вложенных)", sp == 1);
            check("в «О игре» нет вложенного ScrollPane в ScrollPane", fx(() -> nestedScroll(windowByTitle("О игре")) == 0));
            shot("04_about");
            closeWindow("О игре");
            sleep(400);

            // 5. рабочее управление ДО паузы (контроль): клавиша A одобряет
            Object before = fx(() -> engine.activeProperty().get());
            fx(() -> { fireKey(KeyCode.A); return null; });
            sleep(150);
            check("контроль: после решения (клавиша A) активной заявки нет, пока идёт анимация", fx(() -> engine.activeProperty().get() == null));
            check("контроль: виден штамп «ОДОБРЕНО» на время анимации", fx(() -> allTexts().contains("ОДОБРЕНО")));
            shot("02b_stamp");
            sleep(1300);
            Object after = fx(() -> engine.activeProperty().get());
            check("контроль: следующая заявка появилась сразу после решения (другой клиент)", after != null && after != before);

            // 6. пауза
            check("перед паузой есть активная заявка", waitFor(() -> fx(() -> engine.activeProperty().get() != null), 5000));
            int minute0 = fx(() -> engine.minuteProperty().get());
            click(fx(() -> pauseButton()));
            sleep(400);
            check("пауза: engine.paused = true", fx(() -> engine.isPaused()));
            check("пауза: игровые часы (Timeline) остановлены", fx(() -> !engine.isClockRunning()));
            check("пауза: на кнопке значок Play (треугольник), текста нет",
                    fx(() -> pauseButton().getGraphic() instanceof Polygon && (pauseButton().getText() == null || pauseButton().getText().isEmpty())));
            check("пауза: значок Play по центру кнопки", glyphCentered());
            check("пауза: центрального модального окна «ПАУЗА» нет", fx(() -> allTexts().stream().noneMatch(s -> s.equals("ПАУЗА") || s.equals("ПРОДОЛЖИТЬ"))));
            check("пауза: затемнение рабочего стола видно", fx(() -> visibleNode(".pause-dim") != null));
            int minuteP = fx(() -> engine.minuteProperty().get());
            Object activeP = fx(() -> engine.activeProperty().get());
            shot("05_paused");
            sleep(3500);
            check("пауза 3,5 с: игровая минута не изменилась", fx(() -> engine.minuteProperty().get()) == minuteP);
            check("пауза: активная заявка прежняя (новые клиенты не приходят)", fx(() -> engine.activeProperty().get()) == activeP);

            // блокировки в паузе
            click(fx(() -> desktopIcon("Мессенджер")));
            sleep(400);
            check("пауза: клик по иконке «Мессенджер» не открывает окно", !titles().contains("Мессенджер"));
            click(fx(() -> desktopIcon("Заявки")));
            sleep(400);
            check("пауза: клик по иконке «Заявки» не закрывает окно заявок", titles().contains("Заявки клиентов"));
            Button approve = fx(() -> firstVisibleButtonWithClass("btn-good"));
            if (approve != null) {
                click(approve);
                sleep(300);
                check("пауза: клик по кнопке «Одобрить» не принимает решение", fx(() -> engine.activeProperty().get()) == activeP);
            } else {
                check("пауза: кнопка «Одобрить» найдена", false);
            }
            fx(() -> { fireKey(KeyCode.A); fireKey(KeyCode.D); fireKey(KeyCode.TAB); return null; });
            sleep(300);
            check("пауза: клавиши A/D/Tab не действуют", fx(() -> engine.activeProperty().get()) == activeP && fx(() -> engine.isPaused()));
            Button task = fx(() -> firstTaskButton("Заявки"));
            check("пауза: кнопка окна на панели задач отключена", task != null && fx(task::isDisabled));

            // настройки в паузе доступны и не возобновляют время
            clickStart("Настройки");
            sleep(600);
            check("пауза: «Настройки» открываются через «Пуск»", titles().contains("Настройки"));
            check("пауза: открытие настроек не возобновило игру", fx(() -> engine.isPaused() && !engine.isClockRunning()));
            shot("06_paused_settings");
            clickStart("О игре");
            sleep(600);
            check("пауза: «О игре» открывается через «Пуск»", titles().contains("О игре"));
            closeWindow("О игре");
            closeWindow("Настройки");
            sleep(500);

            // возобновление без скачка
            click(fx(() -> pauseButton()));
            sleep(250);
            check("возобновление: игра идёт, часы тикают", fx(() -> !engine.isPaused() && engine.isClockRunning()));
            int minuteR = fx(() -> engine.minuteProperty().get());
            check("возобновление: минута не прыгнула (≤ +1 к значению на паузе)", minuteR - minuteP <= 1);
            sleep(2500);
            int dm = fx(() -> engine.minuteProperty().get()) - minuteR;
            double expectedMin = 2500.0 / kz.iitu.banker.logic.GameConfig.TICK_MILLIS;
            check("после возобновления время идёт штатно (за 2,5 с прошло " + dm + " мин, ожидалось ≈ "
                    + String.format("%.1f", expectedMin) + ")", Math.abs(dm - expectedMin) <= 1.5);
            check("возобновление: затемнение исчезло", fx(() -> visibleNode(".pause-dim") == null));
            openCloseByIcon("Мессенджер");

            // пауза через меню «Пуск»
            clickStart("Пауза");
            sleep(400);
            check("«Пуск → Пауза» ставит игру на паузу", fx(() -> engine.isPaused()));
            fx(() -> { openStartMenu(); return null; });
            sleep(300);
            check("в паузе пункт меню называется «Продолжить»", fx(() -> menuItem("Продолжить") != null));
            click(fx(() -> menuItem("Продолжить")));
            sleep(400);
            check("«Пуск → Продолжить» возобновляет игру", fx(() -> !engine.isPaused() && engine.isClockRunning()));

            // «Новая игра»: вопрос ставит игру на паузу, «Отмена» возвращает прежнее состояние
            clickStart("Новая игра");
            sleep(600);
            check("«Новая игра»: показан вопрос, игра приостановлена", fx(() -> allTexts().contains("НОВАЯ ИГРА") && engine.isPaused()));
            click(fx(() -> button("ОТМЕНА")));
            sleep(600);
            check("«Отмена» закрывает вопрос и возвращает игру в ход",
                    fx(() -> !allTexts().contains("НОВАЯ ИГРА") && !engine.isPaused() && engine.isClockRunning()));

            // 7. гонка анимаций: быстрые клики по иконке
            Node icon = fx(() -> desktopIcon("Мессенджер"));
            for (int i = 0; i < 9; i++) {
                click(icon);
                sleep(30);
            }
            sleep(700);
            long messengers = titles().stream().filter("Мессенджер"::equals).count();
            check("быстрые клики (9 раз): окно в согласованном состоянии (открыто один раз)", messengers == 1);
            closeWindow("Мессенджер");
            sleep(400);

            // 8. конец дня → статистика открывается
            fx(() -> { endDay(); return null; });
            sleep(800);
            check("конец дня: показан диалог итогов", fx(() -> allTexts().contains("ДЕНЬ 1 ЗАВЕРШЁН")));
            check("конец дня: кнопки паузы нет", !pauseButtonVisible());
            check("completedDays = 1", fx(() -> engine.completedDaysProperty().get()) == 1);
            shot("07_day_end");
            click(fx(() -> button("К СЛЕДУЮЩЕМУ ДНЮ")));
            sleep(900);
            check("следующий день начался", fx(() -> engine.dayProperty().get()) == 2 && fx(() -> engine.isRunning()));
            click(fx(() -> desktopIcon("Статистика")));
            sleep(600);
            check("«Статистика» открывается после первого дня", titles().contains("Статистика"));
            shot("08_stats_unlocked");
            closeWindow("Статистика");
            sleep(400);

            // 9. масштабирование
            shot("09_all_windows");
            for (double[] size : new double[][]{{960, 540}, {1600, 900}, {1000, 800}}) {
                fx(() -> { stage.setWidth(size[0]); stage.setHeight(size[1]); return null; });
                sleep(700);
                double sc = fx(() -> desktop.getScaleX());
                double expected = Math.min(fx(() -> scene.getWidth()) / DesktopView.W, fx(() -> scene.getHeight()) / DesktopView.H);
                boolean taskInside = fx(() -> {
                    Node tb = desktop.lookup(".taskbar");
                    Bounds b = tb.localToScene(tb.getBoundsInLocal());
                    return b.getMaxY() <= scene.getHeight() + 0.6 && b.getMinX() >= -0.6 && b.getMaxX() <= scene.getWidth() + 0.6;
                });
                check(String.format("масштаб %.0fx%.0f: scale=%.2f, панель задач целиком в окне", size[0], size[1], sc),
                        Math.abs(sc - expected) < 0.01 && taskInside);
                shot("10_scale_" + (int) size[0] + "x" + (int) size[1]);
            }
            fx(() -> { stage.setWidth(1280); stage.setHeight(720); return null; });
            sleep(500);

            // 10. тёмная тема
            fx(() -> { desktop.applyTheme(true); return null; });
            sleep(400);
            shot("11_dark");
            fx(() -> { desktop.applyTheme(false); return null; });
        } catch (Throwable e) {
            e.printStackTrace();
            check("сценарий дошёл до конца без исключений: " + e, false);
        }
        summary();
    }

    // ------------------------------------------------------------------ итоги

    private void summary() {
        System.out.println();
        System.out.println("===== ИТОГ UiSmokeCheck =====");
        results.forEach(System.out::println);
        System.out.println("Провалено: " + failures + " из " + results.size());
        System.out.flush();
        Platform.runLater(() -> { db.close(); Platform.exit(); });
        new Thread(() -> { sleep(1500); Runtime.getRuntime().halt(failures == 0 ? 0 : 1); }).start();
    }

    private void check(String name, boolean ok) {
        if (!ok) failures++;
        String line = (ok ? "PASS  " : "FAIL  ") + name;
        results.add(line);
        System.out.println(line);
    }

    // ------------------------------------------------------------------ помощники

    private <T> T fx(Callable<T> c) {
        if (Platform.isFxApplicationThread()) {
            try { return c.call(); } catch (Exception e) { throw new RuntimeException(e); }
        }
        FutureTask<T> task = new FutureTask<>(c);
        Platform.runLater(task);
        try { return task.get(); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    private boolean waitFor(Callable<Boolean> cond, long timeoutMs) throws Exception {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (cond.call()) return true;
            sleep(100);
        }
        return false;
    }

    /** Значок на кнопке находится в её центре (допуск 2 px). */
    private boolean glyphCentered() {
        return fx(() -> {
            Button b = pauseButton();
            Node g = b.getGraphic();
            Bounds bb = b.localToScene(b.getBoundsInLocal());
            // для Pause берём объединение самих полос (.glyph), а не их контейнера
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -1e9, maxY = -1e9;
            List<Node> parts = new ArrayList<>();
            collect(g, parts);
            for (Node n : parts) {
                if (n.getStyleClass().contains("glyph") || n.getStyleClass().contains("glyph-play")) {
                    Bounds nb = n.localToScene(n.getBoundsInLocal());
                    minX = Math.min(minX, nb.getMinX()); maxX = Math.max(maxX, nb.getMaxX());
                    minY = Math.min(minY, nb.getMinY()); maxY = Math.max(maxY, nb.getMaxY());
                }
            }
            Bounds gb = new javafx.geometry.BoundingBox(minX, minY, maxX - minX, maxY - minY);
            return Math.abs(bb.getCenterX() - gb.getCenterX()) <= 2 && Math.abs(bb.getCenterY() - gb.getCenterY()) <= 2;
        });
    }

    private void click(Node n) {
        if (n == null) throw new IllegalStateException("click: узел не найден");
        fx(() -> {
            Bounds b = n.localToScreen(n.getBoundsInLocal());
            robot.mouseMove(b.getCenterX(), b.getCenterY());
            return null;
        });
        sleep(80);
        fx(() -> { robot.mouseClick(MouseButton.PRIMARY); return null; });
        sleep(120);
    }

    private void shot(String name) {
        try {
            sleep(150);
            new ProcessBuilder("import", "-window", "root", SHOTS + "/" + name + ".png").inheritIO().start().waitFor();
        } catch (Exception e) {
            System.err.println("снимок " + name + " не сделан: " + e);
        }
    }

    private void fireKey(KeyCode code) {
        String ch = code.getChar().toLowerCase();
        Event.fireEvent(scene.getRoot(), new KeyEvent(KeyEvent.KEY_PRESSED, ch, ch, code, false, false, false, false));
        Event.fireEvent(scene.getRoot(), new KeyEvent(KeyEvent.KEY_RELEASED, ch, ch, code, false, false, false, false));
    }

    private void endDay() {
        try {
            var m = GameEngine.class.getDeclaredMethod("endDay");
            m.setAccessible(true);
            m.invoke(engine);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private List<Node> all() {
        List<Node> res = new ArrayList<>();
        collect(scene.getRoot(), res);
        return res;
    }

    private static void collect(Node n, List<Node> out) {
        out.add(n);
        if (n instanceof Parent p) for (Node c : p.getChildrenUnmodifiable()) collect(c, out);
    }

    private List<String> allTexts() {
        List<String> res = new ArrayList<>();
        for (Node n : all()) {
            if (n instanceof Labeled l && n.isVisible() && l.getText() != null && !l.getText().isEmpty()) res.add(l.getText());
        }
        stageTitleInto(res);
        return res;
    }

    private void stageTitleInto(List<String> res) { res.add(stage.getTitle()); }

    private List<String> titles() {
        return fx(() -> {
            List<String> res = new ArrayList<>();
            for (Node n : all()) if (n instanceof PixelWindow w && w.isShown()) res.add(w.getTitle());
            return res;
        });
    }

    private PixelWindow windowByTitle(String title) {
        for (Node n : all()) if (n instanceof PixelWindow w && w.isShown() && title.equals(w.getTitle())) return w;
        return null;
    }

    private Button button(String text) {
        for (Node n : all()) if (n instanceof Button b && n.isVisible() && text.equals(b.getText())) return b;
        return null;
    }

    private Button pauseButton() {
        for (Node n : all()) if (n instanceof Button b && b.getStyleClass().contains("task-icon-button")) return b;
        return null;
    }

    private boolean pauseButtonVisible() {
        return fx(() -> {
            Button b = pauseButton();
            return b != null && b.isVisible() && b.isManaged();
        });
    }

    private Node desktopIcon(String label) {
        for (Node n : all()) {
            if (n.getStyleClass().contains("desktop-icon") && n instanceof Parent p) {
                for (Node c : all2(p)) if (c instanceof Labeled l && label.equals(l.getText())) return n;
            }
        }
        return null;
    }

    private static List<Node> all2(Parent p) {
        List<Node> res = new ArrayList<>();
        collect(p, res);
        return res;
    }

    private Node visibleHint() {
        for (Node n : all()) if (n.getStyleClass().contains("hint-label") && n.isVisible() && n.getOpacity() > 0.3) return n;
        return null;
    }

    private Node visibleNode(String cssClass) {
        String c = cssClass.substring(1);
        for (Node n : all()) if (n.getStyleClass().contains(c) && n.isVisible() && n.getOpacity() > 0.3) return n;
        return null;
    }

    private Button firstVisibleButtonWithClass(String cls) {
        for (Node n : all()) if (n instanceof Button b && b.isVisible() && b.getStyleClass().contains(cls)) return b;
        return null;
    }

    private Button firstTaskButton(String text) {
        for (Node n : all()) if (n instanceof Button b && b.getStyleClass().contains("task-button") && text.equals(b.getText())) return b;
        return null;
    }

    private Button menuItem(String text) {
        for (Node n : all()) if (n instanceof Button b && b.getStyleClass().contains("menu-item") && b.isVisible() && text.equals(b.getText())) return b;
        return null;
    }

    private Button startButton() {
        for (Node n : all()) if (n instanceof Button b && b.getStyleClass().contains("start-button")) return b;
        return null;
    }

    private void openStartMenu() {
        Node menu = null;
        for (Node n : all()) if (n.getStyleClass().contains("start-menu")) menu = n;
        if (menu != null && menu.isVisible()) return;
        startButton().fire();
    }

    private void clickStart(String item) {
        click(fx(this::startButton));
        sleep(350);
        click(fx(() -> menuItem(item)));
        sleep(150);
    }

    private void closeWindow(String title) {
        Button close = fx(() -> {
            PixelWindow w = windowByTitle(title);
            if (w == null) return null;
            for (Node n : all2(w)) if (n instanceof Button b && b.getStyleClass().contains("win-close")) return b;
            return null;
        });
        if (close != null) click(close);
    }

    private void openCloseByIcon(String name) {
        click(fx(() -> desktopIcon(name)));
        sleep(600);
        boolean opened = titles().contains(name);
        check("окно «" + name + "» открывается по иконке", opened);
        if (name.equals("Мессенджер")) shot("03_messenger");
        if (name.equals("Управление")) shot("03_controls");
        click(fx(() -> desktopIcon(name)));
        sleep(500);
        check("окно «" + name + "» закрывается по иконке", !titles().contains(name));
    }

    private void openCloseByStart(String menuText, String title) {
        clickStart(menuText);
        sleep(600);
        check("окно «" + title + "» открывается через «Пуск»", titles().contains(title));
        if (title.equals("Настройки")) shot("03_settings");
        closeWindow(title);
        sleep(500);
        check("окно «" + title + "» закрывается кнопкой в заголовке", !titles().contains(title));
    }

    private static int countIn(Node root, String css) {
        if (root == null) return -1;
        int c = 0;
        for (Node n : all2((Parent) root)) if (n.getStyleClass().contains(css.substring(1))) c++;
        return c;
    }

    private static int nestedScroll(Node root) {
        int nested = 0;
        for (Node n : all2((Parent) root)) {
            if (n instanceof ScrollPane sp && sp.getContent() instanceof Parent cp) {
                for (Node c : all2(cp)) if (c instanceof ScrollPane) nested++;
            }
        }
        return nested;
    }

    public static void main(String[] args) {
        launch(args);
    }
}
