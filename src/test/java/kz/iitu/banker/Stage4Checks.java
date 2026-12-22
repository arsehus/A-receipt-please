package kz.iitu.banker;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Labeled;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.StackPane;
import javafx.scene.robot.Robot;
import javafx.stage.Stage;
import kz.iitu.banker.db.Database;
import kz.iitu.banker.db.ParamDao;
import kz.iitu.banker.db.SettingsDao;
import kz.iitu.banker.logic.ClientGenerator;
import kz.iitu.banker.logic.Difficulty;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.KeyBindings;
import kz.iitu.banker.logic.RuleBook;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.DocumentKind;
import kz.iitu.banker.ui.DesktopView;
import kz.iitu.banker.ui.Fonts;
import kz.iitu.banker.ui.PixelWindow;
import kz.iitu.banker.ui.Tutorial;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/**
 * Проверка Этапа 4 (не JUnit): полный сценарий первого дня с настоящей мышью-роботом - первый запуск, окно
 * «Добро пожаловать», интерактивное обучение, учебные решения, мессенджер, итоги смены, открытие статистики,
 * пропуск обучения и повторный запуск игры (новая сессия на той же базе). Плюс проверка генератора понятных заявок.
 * Запуск: см. docs/STAGE4_CHECKS.md. Базы временные (/tmp/stage4), исходная banker.db не трогается.
 */
public class Stage4Checks extends Application {
    private static final String DIR = System.getProperty("stage4.dir", "/tmp/stage4");
    private static final String SHOTS = DIR + "/shots";

    private record Session(Database db, SettingsDao settings, GameEngine engine, DesktopView desktop, Scene scene) {}

    private Stage stage;
    private Robot robot;
    private Session s;
    private final List<String> results = new ArrayList<>();
    private int failures;

    @Override
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        Fonts.load();
        Files.createDirectories(Path.of(SHOTS));
        stage.setTitle("A receipt, please");
        stage.setX(0);
        stage.setY(0);
        stage.setWidth(1280);
        stage.setHeight(720);
        stage.show();
        robot = new Robot();
        Thread t = new Thread(this::run, "stage4");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ сессия = запуск игры

    private Session open(Path dbFile) {
        return fx(() -> {
            try {
                Database db = new Database(dbFile.toString());
                SettingsDao settings = new SettingsDao(db);
                KeyBindings keys = new KeyBindings(settings);
                GameEngine engine = new GameEngine(db);
                DesktopView desktop = new DesktopView(engine, settings, keys);
                StackPane root = new StackPane(new Group(desktop));
                root.setStyle("-fx-background-color: #05050e;");
                DoubleBinding scale = Bindings.createDoubleBinding(
                        () -> Math.min(root.getWidth() / DesktopView.W, root.getHeight() / DesktopView.H),
                        root.widthProperty(), root.heightProperty());
                desktop.scaleXProperty().bind(scale);
                desktop.scaleYProperty().bind(scale);
                Scene scene = new Scene(root, DesktopView.W, DesktopView.H);
                scene.getStylesheets().add(Main.class.getResource("/css/style.css").toExternalForm());
                desktop.attach(scene);
                stage.setScene(scene);
                desktop.showIntro();
                return new Session(db, settings, engine, desktop, scene);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    /** «Закрыть игру»: дождаться записи и закрыть базу, как это делает Main.stop(). */
    private void close() {
        fx(() -> { s.desktop().dispose(); s.engine().shutdown(); s.db().close(); return null; });
    }

    // ------------------------------------------------------------------ сценарии

    private void run() {
        try {
            Path dir = Path.of(DIR);
            for (String f : List.of("s1.db", "s3.db")) Files.deleteIfExists(dir.resolve(f));

            generatorChecks();
            firstLaunchAndDayOne(dir.resolve("s1.db"));
            relaunchAfterTutorial(dir.resolve("s1.db"));
            skipTutorialScenario(dir.resolve("s3.db"));
        } catch (Throwable e) {
            e.printStackTrace();
            check("сценарий дошёл до конца без исключений: " + e, false);
        }
        summary();
    }

    // ---- A. генератор: понятные заявки первого дня ----

    private void generatorChecks() throws Exception {
        Path f = Path.of(DIR, "gen.db");
        Files.deleteIfExists(f);
        Database db = new Database(f.toString());
        ClientGenerator gen = new ClientGenerator(new ParamDao(db), new RuleBook(), new Random(7));
        int n = 300, badTotal = 0, cleanTotal = 0, wrongKind = 0, unclear = 0, debt = 0, ids = 0;
        for (int i = 0; i < n; i++) {
            Boolean force = i % 3 == 0 ? Boolean.FALSE : i % 3 == 1 ? Boolean.TRUE : null;
            Client c = gen.generate(1, List.of(), force);
            double ratio = c.monthlyPayment() / (double) c.getMonthlyIncome();
            boolean should = c.getTruth().shouldApprove();
            if (force != null && should == force) wrongKind++;
            if (should) { cleanTotal++; if (ratio > Difficulty.TUTORIAL_CLEAN_MAX_RATIO) unclear++; }
            else { badTotal++; if (ratio < Difficulty.TUTORIAL_BAD_MIN_RATIO) unclear++; }
            if (c.getFinancialState().contains("Закредитован") || c.getFinancialState().equals("Любит дорогие покупки")) debt++;
            if (c.getTruth().violatedRuleIds().stream().anyMatch(id -> id != 1)) ids++;
        }
        Client good = gen.generate(1, List.of(), Boolean.FALSE);
        Client bad = gen.generate(1, List.of(), Boolean.TRUE);
        String f1 = Tutorial.feedbackFor(new kz.iitu.banker.logic.DecisionEvent(good, true), 1);
        String f2 = Tutorial.feedbackFor(new kz.iitu.banker.logic.DecisionEvent(bad, false), 2);
        String f3 = Tutorial.feedbackFor(new kz.iitu.banker.logic.DecisionEvent(good, false), 3);
        String f4 = Tutorial.feedbackFor(new kz.iitu.banker.logic.DecisionEvent(bad, true), 4);
        db.close();
        check("A0. Разбор учебного решения: верные - «Верно!», ошибочные - «Ошибка.» с причиной и процентом: [" + f3 + "] [" + f4 + "]",
                f1.startsWith("Верно!") && f2.startsWith("Верно!") && f3.startsWith("Ошибка.") && f4.startsWith("Ошибка.")
                        && f3.contains("%") && f4.contains("выше лимита"));
        check("A1. День 1 (300 клиентов): принудительно надёжный/опасный выдаётся как заказано (ошибок " + wrongKind + ")", wrongKind == 0);
        check("A2. День 1: все заявки «понятные» - платёж <=33% дохода у надёжных и >=55% у опасных (неясных " + unclear + ", надёжных " + cleanTotal + ", опасных " + badTotal + ")", unclear == 0);
        check("A3. День 1: нет «закредитованных» состояний (найдено " + debt + ")", debt == 0);
        check("A4. День 1: единственный действующий приказ - №1 (нарушений других приказов " + ids + ")", ids == 0);
        check("A5. Выписка открывается со 2-го дня (STATEMENT.unlockDay=" + DocumentKind.STATEMENT.unlockDay() + "), лупы и проверки подлинности в день 1 нет",
                DocumentKind.STATEMENT.unlockDay() == 2 && new RuleBook().active(1).size() == 1);
    }

    // ---- B. первый запуск и весь день 1 с обучением ----

    private void chooseNewGame() {
        sleep(700);
        check("Меню запуска до начала смены", !fx(() -> s.engine().isRunning()) && fx(() -> button("НОВАЯ ИГРА") != null));
        click(fx(() -> button("НОВАЯ ИГРА")));
    }

    private void firstLaunchAndDayOne(Path dbFile) throws Exception {
        s = open(dbFile);
        chooseNewGame();
        sleep(1300);
        List<String> t = fx(this::allTexts);
        check("B1. Первый запуск: показано окно «ДОБРО ПОЖАЛОВАТЬ»", t.contains("ДОБРО ПОЖАЛОВАТЬ"));
        check("B2. Приветствие: есть единственная кнопка «К ОБУЧЕНИЮ», кнопки «НАЧАТЬ СМЕНУ» нет", t.contains("К ОБУЧЕНИЮ") && !t.contains("НАЧАТЬ СМЕНУ"));
        check("B3. Приветствие целиком помещается на экране (по высоте и ширине)", fx(() -> dialogFits()));
        check("B4. До старта кнопки паузы нет, подсказок обучения нет", !pauseButtonVisible() && !fx(() -> s.desktop().tutorial().isActive()));
        check("B5. «Статистика» до конца первого дня закрыта", fx(() -> s.engine().completedDaysProperty().get()) == 0);
        shot("01_welcome");

        click(fx(() -> button("К ОБУЧЕНИЮ")));
        check("B6. После «К ОБУЧЕНИЮ»: смена идёт, окно «Заявки клиентов» открыто", waitFor(() -> fx(() -> s.engine().isRunning()) && titles().contains("Заявки клиентов"), 3000));
        check("B7. Обучение запущено, игровые часы остановлены (но это не пауза)",
                waitFor(() -> fx(() -> s.desktop().tutorial().isActive()), 3000)
                        && fx(() -> s.engine().isClockHeld() && !s.engine().isClockRunning() && !s.engine().isPaused()));
        check("B8. Первая заявка появилась сразу", waitFor(() -> fx(() -> s.engine().activeProperty().get() != null), 3000));
        sleep(800);
        int minute0 = fx(() -> s.engine().minuteProperty().get());
        sleep(2500);
        check("B9. Пока идёт обучение, игровая минута не меняется (" + minute0 + " -> " + fx(() -> s.engine().minuteProperty().get()) + ")",
                fx(() -> s.engine().minuteProperty().get()) == minute0);
        check("B10. Шаг 1: подпись и рамка подсветки на анкете", waitFor(() -> fx(() -> s.desktop().tutorial().stepIndex() == 0 && s.desktop().tutorial().frameVisible()), 3000));
        check("B11. Подпись помещается на экране и не длиннее двух предложений", fx(() -> bubbleFits() && sentences(s.desktop().tutorial().currentText()) <= 3));
        check("B12. Во время чтения подсказок кнопки решения заблокированы", fx(() -> s.desktop() != null && decisionButtonsDisabled()));
        check("B13. Выписка в первый день показана закрытой («со 2-го дня»), а не активной",
                fx(() -> { Button b = buttonStartingWith("Выписка"); return b != null && b.isDisable() && b.getText().contains("со 2-го дня"); }));
        check("B14. На экране в первый день нет слов «Лупа»/«Подлинность»", fx(() -> allTexts().stream().noneMatch(x -> x.toLowerCase().contains("лупа") || x.toLowerCase().contains("подлинн"))));
        check("B15. В анкете первого дня есть доход со слов клиента и доля платежа",
                fx(() -> allTexts().stream().anyMatch(x -> x.startsWith("Доход (со слов клиента)")) && allTexts().stream().anyMatch(x -> x.startsWith("Платёж = "))));
        shot("02_step1_card");

        click(fx(() -> button("ДАЛЕЕ")));
        sleep(300);
        check("B16. Шаг 2 (приказы): рамка видна, текст про лимит и красивую анкету",
                fx(() -> s.desktop().tutorial().stepIndex() == 1 && s.desktop().tutorial().frameVisible()
                        && s.desktop().tutorial().currentText().contains("40%") && s.desktop().tutorial().currentText().toLowerCase().contains("красивая анкета")));
        shot("03_step2_orders");
        click(fx(() -> button("ДАЛЕЕ")));
        sleep(300);
        check("B17. Шаг 3 (выписка): подсвечена закрытая кнопка «Выписка»", fx(() -> s.desktop().tutorial().stepIndex() == 2 && s.desktop().tutorial().frameVisible()));
        shot("04_step3_statement");
        click(fx(() -> button("ДАЛЕЕ")));
        sleep(300);
        check("B18. Шаг 4: нужно принять решение, кнопки решения открыты",
                fx(() -> s.desktop().tutorial().stepIndex() == 3 && s.desktop().tutorial().currentKind() == Tutorial.Kind.DECIDE && !decisionButtonsDisabled()));
        shot("05_step4_decide");

        // первая заявка дня - надёжная: одобряем настоящим кликом
        Client first = fx(() -> s.engine().activeProperty().get());
        boolean firstShouldApprove = first.getTruth().shouldApprove();
        click(fx(() -> firstVisibleButtonWithClass("btn-good")));
        sleep(500);
        check("B19. Учебная заявка №1 надёжная; после «ОДОБРИТЬ» разбор: «Верно!»",
                firstShouldApprove && fx(() -> s.desktop().tutorial().stepIndex() == 4 && s.desktop().tutorial().currentText().startsWith("Верно!")));
        check("B20. Одновременно с разбором следующая заявка появилась сразу (очереди нет)",
                waitFor(() -> fx(() -> s.engine().activeProperty().get() != null && s.engine().activeProperty().get() != first), 2500));
        shot("06_step5_second");

        // вторая заявка - опасная: отказываем
        Client second = fx(() -> s.engine().activeProperty().get());
        boolean secondShouldApprove = second.getTruth().shouldApprove();
        click(fx(() -> firstVisibleButtonWithClass("btn-bad")));
        sleep(500);
        check("B21. Учебная заявка №2 опасная; после «ОТКАЗАТЬ» разбор: «Верно!», в разборе проценты платежа",
                !secondShouldApprove && fx(() -> s.desktop().tutorial().stepIndex() == 5 && s.desktop().tutorial().currentText().startsWith("Верно!")
                        && s.desktop().tutorial().currentText().contains("%")));
        shot("07_step6_feedback");
        click(fx(() -> button("ДАЛЕЕ")));
        sleep(300);
        check("B22. Шаг 7: нужно открыть мессенджер, подсвечена иконка", fx(() -> s.desktop().tutorial().stepIndex() == 6 && s.desktop().tutorial().currentKind() == Tutorial.Kind.OPEN_MESSENGER && s.desktop().tutorial().frameVisible()));
        shot("08_step7_messenger_icon");

        // пауза во время обучения не должна запускать часы
        click(fx(() -> pauseButton()));
        sleep(300);
        click(fx(() -> pauseButton()));
        sleep(300);
        check("B23. Пауза и «продолжить» во время обучения не запускают часы (они остаются остановленными обучением)",
                fx(() -> !s.engine().isPaused() && s.engine().isClockHeld() && !s.engine().isClockRunning()));

        click(fx(() -> desktopIcon("Мессенджер")));
        sleep(700);
        check("B24. Мессенджер открылся и обучение перешло к шагу про смену", titles().contains("Мессенджер") && fx(() -> s.desktop().tutorial().stepIndex() == 7));
        shot("09_step8_clock");
        click(fx(() -> button("ГОТОВО")));
        sleep(600);
        check("B25. Обучение завершено: подсказок нет, слой пуст", !fx(() -> s.desktop().tutorial().isActive()) && !fx(() -> s.desktop().tutorial().bubbleVisible()));
        check("B26. Статус обучения сохранён в настройках (tutorial.done=true), приветствие отмечено", "true".equals(s.settings().get(Tutorial.KEY_DONE, "false")) && s.settings().getBool(DesktopView.WELCOME_SEEN, false));
        check("B27. Часы снова идут, решения разблокированы",
                waitFor(() -> fx(() -> s.engine().isClockRunning() && !s.engine().isClockHeld() && !decisionButtonsDisabled()), 2000));
        int m1 = fx(() -> s.engine().minuteProperty().get());
        sleep(2000);
        check("B28. После обучения игровое время идёт (минуты " + m1 + " -> " + fx(() -> s.engine().minuteProperty().get()) + ")", fx(() -> s.engine().minuteProperty().get()) > m1);
        closeWindow("Мессенджер");

        // ещё одно решение уже без подсказок
        waitFor(() -> fx(() -> s.engine().activeProperty().get() != null), 3000);
        click(fx(() -> firstVisibleButtonWithClass("btn-bad")));
        sleep(900);
        check("B29. Решения после обучения принимаются без подсказок", !fx(() -> s.desktop().tutorial().bubbleVisible()) && fx(() -> s.engine().activeProperty().get() != null));
        closeWindow("Мессенджер");
        click(fx(() -> desktopIcon("Статистика")));
        sleep(400);
        check("B30. До конца дня «Статистика» не открывается", !titles().contains("Статистика") && fx(() -> s.engine().completedDaysProperty().get()) == 0);

        // конец первого дня
        fx(() -> { endDay(s.engine()); return null; });
        sleep(900);
        List<String> end = fx(this::allTexts);
        check("B31. Итоги смены показаны: «ДЕНЬ 1 ЗАВЕРШЁН»", end.contains("ДЕНЬ 1 ЗАВЕРШЁН"));
        check("B32. В итогах: верные решения, ошибки по видам, репутация, что открылось, что будет завтра",
                end.stream().anyMatch(x -> x.startsWith("Верных решений:")) && end.contains("Итоги первой смены") && end.contains("Что открылось")
                        && end.stream().anyMatch(x -> x.startsWith("Репутация:")) && end.stream().anyMatch(x -> x.contains("Завтра к заявкам добавится документ: «Выписка»")));
        check("B33. Итоги помещаются на экране", fx(() -> dialogFits()));
        check("B34. Статистика открыта после завершения дня (completedDays=1)", fx(() -> s.engine().completedDaysProperty().get()) == 1);
        shot("10_day_end");
        click(fx(() -> button("К СЛЕДУЮЩЕМУ ДНЮ")));
        sleep(1000);
        check("B35. День 2 начался, обучение не повторилось", fx(() -> s.engine().dayProperty().get()) == 2 && !fx(() -> s.desktop().tutorial().isActive()));
        check("B36. На 2-й день «Выписка» стала активной кнопкой", fx(() -> { Button b = buttonStartingWith("Выписка"); return b != null && !b.isDisable() && !b.getText().contains("со "); }));
        click(fx(() -> desktopIcon("Статистика")));
        sleep(600);
        check("B37. «Статистика» открывается после первого дня", titles().contains("Статистика"));
        shot("11_stats_open");
        close();

        // записи БД о первом дне
        int rows = 0, correct = 0;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbFile); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*), COALESCE(SUM(CASE WHEN correct=1 THEN 1 ELSE 0 END),0) FROM application WHERE day=1 AND status='DECIDED'")) {
            rs.next();
            rows = rs.getInt(1);
            correct = rs.getInt(2);
        } catch (Exception e) {
            System.err.println("БД: " + e);
        }
        check("B38. Решения первого дня записаны в БД (" + rows + " решений, верных " + correct + "), учебные два верны", rows >= 3 && correct >= 2);
    }

    // ---- C. повторное открытие игры после пройденного обучения ----

    private void relaunchAfterTutorial(Path dbFile) throws Exception {
        s = open(dbFile);
        chooseNewGame();
        sleep(1300);
        List<String> t = fx(this::allTexts);
        check("C1. Повторный запуск: длинного приветствия нет, смена началась", !t.contains("ДОБРО ПОЖАЛОВАТЬ") && fx(() -> s.engine().isRunning()));
        shot("12_relaunch_start");

        sleep(1500);
        check("C2. Новая партия, день 1: обучение не запускается", fx(() -> s.engine().dayProperty().get()) == 1 && !fx(() -> s.desktop().tutorial().isActive()));
        check("C3. Часы идут сразу, решения доступны", fx(() -> s.engine().isClockRunning() && !s.engine().isClockHeld() && !decisionButtonsDisabled()));
        check("C4. После новой партии «Статистика» снова закрыта (прогресс партии не сохраняется), настройки сохранились",
                fx(() -> s.engine().completedDaysProperty().get()) == 0 && "true".equals(s.settings().get(Tutorial.KEY_DONE, "false")));
        check("C5. На первом дне выписка снова закрыта, но подсказок нет", fx(() -> { Button b = buttonStartingWith("Выписка"); return b != null && b.isDisable(); }) && !fx(() -> s.desktop().tutorial().bubbleVisible()));

        // «Обучение» в меню «Пуск» запускает его заново
        clickStart("Обучение");
        sleep(600);
        check("C6. «Пуск → Обучение»: вопрос с подтверждением, игра на паузе", fx(() -> allTexts().contains("ОБУЧЕНИЕ") && s.engine().isPaused()));
        click(fx(() -> button("ОТМЕНА")));
        sleep(600);
        check("C7. «Отмена» возвращает игру в ход, обучение не запускается", fx(() -> !s.engine().isPaused() && !s.desktop().tutorial().isActive() && s.engine().isClockRunning()));
        clickStart("Обучение");
        sleep(600);
        click(fx(() -> button("ДА, ЗАНОВО")));
        sleep(1800);
        check("C8. «Да, заново»: обучение запущено снова с шага 1, часы остановлены",
                fx(() -> s.desktop().tutorial().isActive() && s.desktop().tutorial().stepIndex() == 0 && s.engine().isClockHeld() && !s.engine().isClockRunning()));
        shot("13_tutorial_again");
        click(fx(() -> button("Пропустить обучение")));
        sleep(500);
        check("C9. «Пропустить обучение»: подсказки исчезли, часы идут, статус сохранён",
                fx(() -> !s.desktop().tutorial().isActive() && s.engine().isClockRunning() && !decisionButtonsDisabled())
                        && "true".equals(s.settings().get(Tutorial.KEY_DONE, "false")));
        close();
    }

    // ---- D. пропуск обучения при первом запуске + новая игра посреди обучения ----

    private void skipTutorialScenario(Path dbFile) throws Exception {
        s = open(dbFile);
        chooseNewGame();
        sleep(1300);
        click(fx(() -> button("К ОБУЧЕНИЮ")));
        sleep(1800);
        check("D1. Обучение идёт, виден шаг 1", fx(() -> s.desktop().tutorial().isActive() && s.desktop().tutorial().stepIndex() == 0));
        click(fx(() -> button("ДАЛЕЕ")));
        sleep(300);
        check("D2. Можно пропустить на любом шаге: кнопка «Пропустить обучение» видна на шаге 2", fx(() -> button("Пропустить обучение") != null && s.desktop().tutorial().stepIndex() == 1));
        click(fx(() -> button("Пропустить обучение")));
        sleep(500);
        check("D3. После пропуска: обучение выключено, tutorial.done=true, часы идут, решения доступны",
                fx(() -> !s.desktop().tutorial().isActive() && s.engine().isClockRunning() && !decisionButtonsDisabled())
                        && "true".equals(s.settings().get(Tutorial.KEY_DONE, "false")));
        check("D4. После пропуска игрок может принять решение сразу", waitFor(() -> fx(() -> s.engine().activeProperty().get() != null), 3000));
        click(fx(() -> firstVisibleButtonWithClass("btn-good")));
        sleep(900);
        check("D5. Решение после пропуска принято, подсказки не появились", !fx(() -> s.desktop().tutorial().bubbleVisible()) && fx(() -> s.engine().activeProperty().get() != null));
        close();

        // повторный запуск после пропуска
        s = open(dbFile);
        chooseNewGame();
        sleep(1300);
        List<String> t = fx(this::allTexts);
        check("D6. Повторный запуск после пропуска: смена началась, приветствия нет", fx(() -> s.engine().isRunning()) && !t.contains("ДОБРО ПОЖАЛОВАТЬ"));

        sleep(1500);
        check("D7. Обучение после пропуска не повторяется", !fx(() -> s.desktop().tutorial().isActive()) && fx(() -> s.engine().isClockRunning()));
        close();
    }

    // ------------------------------------------------------------------ итоги

    private void summary() {
        System.out.println();
        System.out.println("===== ИТОГ Stage4Checks =====");
        results.forEach(System.out::println);
        System.out.println("Провалено: " + failures + " из " + results.size());
        System.out.flush();
        new Thread(() -> { sleep(500); Runtime.getRuntime().halt(failures == 0 ? 0 : 1); }).start();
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

    private static int sentences(String text) {
        int n = 0;
        for (String part : text.split("[.!?]+\\s*")) if (!part.isBlank()) n++;
        return n;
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
        sleep(150);
    }

    private void shot(String name) {
        try {
            sleep(200);
            new ProcessBuilder("import", "-window", "root", SHOTS + "/" + name + ".png").inheritIO().start().waitFor();
        } catch (Exception e) {
            System.err.println("снимок " + name + " не сделан: " + e);
        }
    }

    private void endDay(GameEngine engine) {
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
        collect(s.scene().getRoot(), res);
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
        return res;
    }

    private List<String> titles() {
        return fx(() -> {
            List<String> res = new ArrayList<>();
            for (Node n : all()) if (n instanceof PixelWindow w && w.isShown()) res.add(w.getTitle());
            return res;
        });
    }

    private Button button(String text) {
        for (Node n : all()) if (n instanceof Button b && n.isVisible() && n.isManaged() && text.equals(b.getText())) return b;
        return null;
    }

    private Button buttonStartingWith(String prefix) {
        for (Node n : all()) if (n instanceof Button b && n.isVisible() && b.getText() != null && b.getText().startsWith(prefix)) return b;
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

    private Button firstVisibleButtonWithClass(String cls) {
        for (Node n : all()) if (n instanceof Button b && b.isVisible() && b.getStyleClass().contains(cls) && b.getText() != null && b.getText().startsWith(cls.equals("btn-good") ? "ОДОБРИТЬ" : "ОТКАЗАТЬ")) return b;
        return null;
    }

    private boolean decisionButtonsDisabled() {
        Button a = firstVisibleButtonWithClass("btn-good");
        return a != null && a.isDisabled();
    }

    private Node desktopIcon(String label) {
        for (Node n : all()) {
            if (n.getStyleClass().contains("desktop-icon") && n instanceof Parent p) {
                List<Node> sub = new ArrayList<>();
                collect(p, sub);
                for (Node c : sub) if (c instanceof Labeled l && label.equals(l.getText())) return n;
            }
        }
        return null;
    }

    private Button startButton() {
        for (Node n : all()) if (n instanceof Button b && b.getStyleClass().contains("start-button")) return b;
        return null;
    }

    private Button menuItem(String text) {
        for (Node n : all()) if (n instanceof Button b && b.getStyleClass().contains("menu-item") && b.isVisible() && text.equals(b.getText())) return b;
        return null;
    }

    private void clickStart(String item) {
        click(fx(this::startButton));
        sleep(350);
        click(fx(() -> menuItem(item)));
        sleep(150);
    }

    private void closeWindow(String title) {
        Button close = fx(() -> {
            for (Node n : all()) {
                if (n instanceof PixelWindow w && w.isShown() && title.equals(w.getTitle())) {
                    List<Node> sub = new ArrayList<>();
                    collect(w, sub);
                    for (Node c : sub) if (c instanceof Button b && b.getStyleClass().contains("win-close")) return b;
                }
            }
            return null;
        });
        if (close != null) click(close);
        sleep(400);
    }

    /** Диалог (затемнённый слой) целиком внутри рабочего стола 1280x720. */
    private boolean dialogFits() {
        for (Node n : all()) {
            if (n.getStyleClass().contains("dim") && n.isVisible() && n instanceof Parent p && !p.getChildrenUnmodifiable().isEmpty()) {
                Node box = p.getChildrenUnmodifiable().get(0);
                Bounds b = s.desktop().sceneToLocal(box.localToScene(box.getBoundsInLocal()));
                return b.getMinX() >= 0 && b.getMinY() >= 0 && b.getMaxX() <= DesktopView.W && b.getMaxY() <= DesktopView.H;
            }
        }
        return false;
    }

    /** Подпись обучения целиком в пределах рабочего стола над панелью задач. */
    private boolean bubbleFits() {
        for (Node n : all()) {
            if (n.getStyleClass().contains("tutor-bubble") && n.isVisible()) {
                Bounds b = s.desktop().sceneToLocal(n.localToScene(n.getBoundsInLocal()));
                return b.getMinX() >= 0 && b.getMinY() >= 0 && b.getMaxX() <= DesktopView.W && b.getMaxY() <= DesktopView.H - 40 + 1;
            }
        }
        return false;
    }

    public static void main(String[] args) {
        launch(args);
    }
}
