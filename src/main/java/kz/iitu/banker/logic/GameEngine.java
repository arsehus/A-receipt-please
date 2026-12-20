package kz.iitu.banker.logic;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.util.Duration;
import kz.iitu.banker.db.ApplicationDao;
import kz.iitu.banker.db.ClientDao;
import kz.iitu.banker.db.Database;
import kz.iitu.banker.db.Loan;
import kz.iitu.banker.db.ParamDao;
import kz.iitu.banker.model.ChatMessage;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.ClientTruth;
import kz.iitu.banker.model.DocumentKind;
import kz.iitu.banker.model.PersonName;
import kz.iitu.banker.model.ReputationTier;
import kz.iitu.banker.model.Sender;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Ядро игры: часы, ровно одна активная заявка, решения игрока, исход кредитов, репутация и сообщения.
 * <p>
 * Поток заявок (без очереди): решение -> {@code active = null} -> короткая анимация штампа
 * ({@link GameConfig#DECISION_PAUSE_MS}) и одновременно генерация следующего клиента -> новая заявка.
 * Клиент создаётся только после решения по предыдущему (just-in-time), случайных интервалов нет.
 * <p>
 * Потоки: свойства и интерфейс меняются только на JavaFX-потоке. Работа с SQLite (генерация клиента, запись
 * архива, исходы кредитов) выполняется на отдельном потоке {@code db-writer}, результаты возвращаются через
 * {@link Platform#runLater(Runnable)}. Очерёдность операций БД сохраняется (один поток, FIFO).
 */
public final class GameEngine {
    public static final int TOTAL_DAYS = GameConfig.TOTAL_DAYS;
    public static final int START_REPUTATION = 50;
    public static final long START_CAPITAL = 50_000_000L;

    private static final double VIP_PROFIT = 0.08;
    private static final double VIP_LOSS = 0.35;
    private static final double VIP_MISSED = 0.03;

    private final Database db;
    private final ClientDao clients;
    private final ApplicationDao applications;
    private final RuleBook rules = new RuleBook();
    private final Random rnd = new Random();
    private final ClientGenerator generator;
    private final ChatScript script = new ChatScript(rnd);
    private final Timeline clock;
    /** Короткая пауза между решением и следующей заявкой (анимация штампа); замирает вместе с игрой. */
    private final PauseTransition gap = new PauseTransition(Duration.millis(GameConfig.DECISION_PAUSE_MS));
    private final ExecutorService dbExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "db-writer");
        t.setDaemon(true);
        return t;
    });

    private final IntegerProperty day = new SimpleIntegerProperty(1);
    private final IntegerProperty minute = new SimpleIntegerProperty(0);
    private final IntegerProperty reputation = new SimpleIntegerProperty(START_REPUTATION);
    private final LongProperty capital = new SimpleLongProperty(START_CAPITAL);
    private final BooleanProperty paused = new SimpleBooleanProperty(false);
    private final BooleanProperty running = new SimpleBooleanProperty(false);
    /** Сколько рабочих дней уже полностью завершено в текущей партии (нужно, чтобы открыть статистику). */
    private final IntegerProperty completedDays = new SimpleIntegerProperty(0);
    /** Единственная активная заявка (null, пока готовится следующая или смена не идёт). */
    private final ObjectProperty<Client> active = new SimpleObjectProperty<>();
    /** Порядковый номер текущей заявки в этом дне (1, 2, 3 ...). */
    private final IntegerProperty applicationNumber = new SimpleIntegerProperty(0);
    private final ObjectProperty<DecisionEvent> lastDecision = new SimpleObjectProperty<>();
    private final ObservableList<ChatMessage> messages = FXCollections.observableArrayList();
    private final Map<Sender, IntegerProperty> unread = new EnumMap<>(Sender.class);
    private final ObservableList<String> stopNames = FXCollections.observableArrayList();
    private List<PersonName> stopPersons = new ArrayList<>();
    /** Выданные кредиты, исход которых ещё не объявлен (только FX-поток; id = номер заявки). */
    private final List<Loan> pendingLoans = new ArrayList<>();

    private long totalTick;
    private int chatIn;
    private int seq;
    private int shownMinute;

    // подготовка следующей заявки (только FX-поток)
    private long generation;
    private Client readyClient;
    private boolean gapDone = true;

    // счётчики текущего дня и всей игры
    private int served, approved, denied, correct, repaid, defaulted, repChange, unfinished, dangerApproved, goodDenied;
    private int tServed, tApproved, tDenied, tCorrect, tRepaid, tDefaulted, tDangerApproved, tGoodDenied;
    /** Сколько заявок текущего дня уже запрошено у генератора (нужно обучающему дню: надёжная, затем опасная). */
    private int generatedToday;
    private int indexOfGeneration;
    /** Часы остановлены обучением (это не пауза: интерфейс не блокируется). */
    private boolean clockHeld;

    private Consumer<DaySummary> onDayEnd = s -> { };
    private Consumer<DaySummary> onGameEnd = s -> { };
    private Consumer<String> onError = m -> { };
    private boolean errorShown;

    public GameEngine(Database db) {
        this.db = db;
        this.clients = new ClientDao(db);
        this.applications = new ApplicationDao(db);
        this.generator = new ClientGenerator(new ParamDao(db), rules, rnd);
        for (Sender s : Sender.values()) unread.put(s, new SimpleIntegerProperty(0));
        clock = new Timeline(new KeyFrame(Duration.millis(GameConfig.TICK_MILLIS), e -> tick()));
        clock.setCycleCount(Animation.INDEFINITE);
    }

    // ------------------------------------------------------------------ управление игрой

    public void newGame() {
        clock.stop();
        gap.stop();
        generation++;
        readyClient = null;
        dbRun("сброс партии", db::resetGame); // выполнится раньше генерации первого клиента (общая очередь потока БД)
        active.set(null);
        pendingLoans.clear();
        messages.clear();
        for (IntegerProperty p : unread.values()) p.set(0);
        stopNames.clear();
        stopPersons = new ArrayList<>();
        day.set(1);
        reputation.set(START_REPUTATION);
        capital.set(START_CAPITAL);
        paused.set(false);
        completedDays.set(0);
        totalTick = 0;
        errorShown = false;
        tServed = tApproved = tDenied = tCorrect = tRepaid = tDefaulted = tDangerApproved = tGoodDenied = 0;
        clockHeld = false;
        startDay();
    }

    public void beginNextDay() {
        if (day.get() < TOTAL_DAYS) {
            day.set(day.get() + 1);
            startDay();
        }
    }

    private void startDay() {
        minute.set(0);
        served = approved = denied = correct = repaid = defaulted = repChange = unfinished = dangerApproved = goodDenied = 0;
        generatedToday = 0;
        seq = 0;
        applicationNumber.set(0);
        chatIn = 45 + rnd.nextInt(30);
        if (day.get() >= 12) {
            stopPersons = generator.randomStopList(5);
            List<String> names = new ArrayList<>();
            for (PersonName n : stopPersons) names.add(n.full());
            stopNames.setAll(names);
        }
        running.set(true);
        postMorning();
        clock.play();
        requestNextApplication(false); // первая заявка дня - сразу, без ожидания
    }

    public void setPaused(boolean value) {
        if (!running.get() || paused.get() == value) return;
        paused.set(value);
        if (value) {
            clock.pause();
            if (gap.getStatus() == Animation.Status.RUNNING) gap.pause();
        } else {
            if (!clockHeld) clock.play();
            if (gap.getStatus() == Animation.Status.PAUSED) gap.play();
            tryShow(generation); // заявка могла быть готова во время паузы
        }
    }

    /**
     * Останавливает игровые часы на время обучения. В отличие от паузы, интерфейс остаётся доступным,
     * а заявки продолжают приходить: на первом дне обучение не должно съедать время смены.
     */
    public void holdClock(boolean hold) {
        clockHeld = hold;
        if (!running.get()) return;
        if (hold) clock.pause();
        else if (!paused.get()) clock.play();
    }

    public boolean isClockHeld() { return clockHeld; }

    public void togglePause() {
        setPaused(!paused.get());
    }

    // ------------------------------------------------------------------ тик часов

    private void tick() {
        if (!running.get() || paused.get()) return;
        totalTick++;
        minute.set(minute.get() + 1);
        processLoans();
        if (--chatIn <= 0) {
            chatter();
            chatIn = 70 + rnd.nextInt(70);
        }
        if (minute.get() >= GameConfig.WORK_DAY_MINUTES) endDay();
    }

    private void endDay() {
        clock.stop();
        gap.stop();
        generation++; // запоздавший результат генерации будет отброшен
        readyClient = null;
        running.set(false);
        completedDays.set(Math.max(completedDays.get(), day.get()));
        Client open = active.get();
        active.set(null);
        unfinished = 0;
        if (open != null) {
            // заявка, оставшаяся без решения, архивируется как EXPIRED и репутацию не меняет
            unfinished = 1;
            ApplicationDao.ArchiveInfo info = new ApplicationDao.ArchiveInfo(day.get(), seq, shownMinute,
                    GameConfig.WORK_DAY_MINUTES, ApplicationDao.ArchiveInfo.EXPIRED, null, null, false, 0, null);
            dbRun("сохранить незавершённую заявку", () -> applications.archive(open, info));
            post(Sender.BOSS, script.line(Sender.BOSS, ChatScript.Event.UNFINISHED, tier(), vars("c", open.getFullName())));
        }
        dbRun("очистка активной заявки", clients::deleteAll);

        if (day.get() >= TOTAL_DAYS) {
            List<Loan> rest = new ArrayList<>(pendingLoans);
            rest.sort(Comparator.comparingLong(Loan::dueTick));
            pendingLoans.clear();
            for (Loan l : rest) resolveLoan(l);
            onGameEnd.accept(totals());
        } else {
            onDayEnd.accept(dayStats());
        }
    }

    // ------------------------------------------------------------------ поток заявок (без очереди)

    /**
     * Готовит следующую заявку. Клиент генерируется на потоке БД сейчас, а не заранее; после решения показ
     * откладывается лишь на время анимации штампа ({@link GameConfig#DECISION_PAUSE_MS}).
     */
    private void requestNextApplication(boolean withGap) {
        final long gen = ++generation;
        readyClient = null;
        gap.stop();
        gapDone = !withGap;
        if (withGap) {
            gap.setOnFinished(e -> {
                if (gen != generation) return;
                gapDone = true;
                tryShow(gen);
            });
            gap.playFromStart();
        }
        indexOfGeneration = generatedToday++;
        startGeneration(gen, 0);
    }

    /** Обучающий день: первая заявка надёжная, вторая - опасная (с красивой анкетой, но неподъёмным платежом), дальше по случаю. */
    private static Boolean forcedKind(int day, int index) {
        if (!Difficulty.isTutorialDay(day)) return null;
        return index == 0 ? Boolean.FALSE : index == 1 ? Boolean.TRUE : null;
    }

    private void startGeneration(long gen, int attempt) {
        final int d = day.get();
        final List<PersonName> stops = List.copyOf(stopPersons);
        final Boolean forceBad = forcedKind(d, indexOfGeneration);
        dbExec.execute(() -> {
            try {
                Client c = generator.generate(d, stops, forceBad);
                clients.insert(c);
                Platform.runLater(() -> onGenerated(gen, c));
            } catch (Throwable t) {
                Platform.runLater(() -> onGenerationFailed(gen, attempt, t));
            }
        });
    }

    private void onGenerated(long gen, Client c) {
        if (gen != generation || !running.get()) {
            dbRun("удаление неиспользованного клиента", () -> clients.delete(c.getId()));
            return;
        }
        readyClient = c;
        tryShow(gen);
    }

    private void onGenerationFailed(long gen, int attempt, Throwable t) {
        if (gen != generation) return;
        if (attempt < GameConfig.GENERATION_RETRIES) startGeneration(gen, attempt + 1);
        else reportError("Не удалось подготовить заявку", t);
    }

    /** Показывает готового клиента, когда анимация закончилась, игра не на паузе и смена идёт. */
    private void tryShow(long gen) {
        if (gen != generation || !running.get() || paused.get() || readyClient == null || !gapDone) return;
        Client c = readyClient;
        readyClient = null;
        seq++;
        applicationNumber.set(seq);
        shownMinute = minute.get();
        active.set(c);
    }

    // ------------------------------------------------------------------ решение игрока

    /**
     * Решение по текущей заявке. Результат фиксируется сразу: счётчики, отложенный исход кредита, запись в
     * архив (в фоне, одной транзакцией). Следующая заявка появится после короткой анимации.
     */
    public void decide(boolean approve) {
        Client c = active.get();
        if (!running.get() || paused.get() || c == null) return;
        ClientTruth truth = c.getTruth();
        boolean shouldApprove = truth.shouldApprove();
        boolean right = approve == shouldApprove;

        served++; tServed++;
        if (approve) { approved++; tApproved++; } else { denied++; tDenied++; }
        if (right) { correct++; tCorrect++; }
        if (approve && !shouldApprove) { dangerApproved++; tDangerApproved++; }
        if (!approve && shouldApprove) { goodDenied++; tGoodDenied++; }

        boolean willRepay = false;
        long due = 0;
        String note = null;
        if (approve) {
            // исход определён заранее по скрытой вероятности возврата, но станет известен через несколько игровых часов
            willRepay = rnd.nextDouble() < truth.repayProbability();
            due = totalTick + 150 + rnd.nextInt(180);
            note = shouldApprove ? "по документам всё было чисто - не повезло" : String.join("; ", truth.violations());
            pendingLoans.add(new Loan(c.getId(), c.getFullName(), c.isVip(), c.getAmount(), day.get(), due, willRepay, note));
        }
        ApplicationDao.ArchiveInfo info = new ApplicationDao.ArchiveInfo(day.get(), seq, shownMinute, minute.get(),
                ApplicationDao.ArchiveInfo.DECIDED, approve, right, willRepay, due, note);

        active.set(null);
        lastDecision.set(new DecisionEvent(c, approve));
        dbRun("сохранить решение", () -> applications.archive(c, info));
        if (!approve && shouldApprove) complaint(c);
        requestNextApplication(true);
    }

    private void complaint(Client c) {
        changeReputation(ReputationRules.COMPLAINT, "COMPLAINT", c.getId());
        if (c.isVip()) {
            long loss = Math.round(c.getAmount() * VIP_MISSED);
            capital.set(capital.get() - loss);
            post(Sender.BOSS, script.line(Sender.BOSS, ChatScript.Event.VIP_DENIED, tier(),
                    vars("c", c.getFullName(), "g", Fmt.money(loss))));
        } else {
            post(Sender.BOSS, script.line(Sender.BOSS, ChatScript.Event.COMPLAINT, tier(), vars("c", c.getFullName())));
        }
    }

    // ------------------------------------------------------------------ исход кредитов

    private void processLoans() {
        if (pendingLoans.isEmpty()) return;
        List<Loan> due = new ArrayList<>();
        for (Loan l : pendingLoans) if (l.dueTick() <= totalTick) due.add(l);
        if (due.isEmpty()) return;
        due.sort(Comparator.comparingLong(Loan::dueTick));
        pendingLoans.removeAll(due);
        for (Loan l : due) resolveLoan(l);
    }

    private void resolveLoan(Loan l) {
        final int resolvedDay = day.get();
        dbRun("записать исход кредита", () -> applications.setOutcome(l.id(), l.willRepay(), resolvedDay));
        Map<String, String> v = vars("c", l.clientName(), "a", Fmt.money(l.amount()), "r", l.note());
        if (l.willRepay()) {
            repaid++; tRepaid++;
            changeReputation(l.vip() ? ReputationRules.REPAID_VIP : ReputationRules.REPAID,
                    l.vip() ? "REPAID_VIP" : "REPAID", l.id());
            if (l.vip()) {
                long gain = Math.round(l.amount() * VIP_PROFIT);
                capital.set(capital.get() + gain);
                v.put("g", Fmt.money(gain));
                post(Sender.BOSS, script.line(Sender.BOSS, ChatScript.Event.VIP_OK, tier(), v));
            } else if (rnd.nextDouble() < 0.5) {
                post(Sender.BOSS, script.line(Sender.BOSS, ChatScript.Event.REPAID, tier(), v));
            }
            colleagueReaction(ChatScript.Event.REPAID, v, 0.7);
        } else {
            defaulted++; tDefaulted++;
            changeReputation(ReputationRules.DEFAULT, "DEFAULT", l.id());
            if (l.vip()) {
                long loss = Math.round(l.amount() * VIP_LOSS);
                capital.set(capital.get() - loss);
                v.put("g", Fmt.money(loss));
                post(Sender.BOSS, script.line(Sender.BOSS, ChatScript.Event.VIP_BAD, tier(), v));
            } else {
                post(Sender.BOSS, script.line(Sender.BOSS, ChatScript.Event.DEFAULT, tier(), v));
            }
            colleagueReaction(ChatScript.Event.DEFAULT, v, 0.85);
        }
    }

    private void colleagueReaction(ChatScript.Event event, Map<String, String> v, double chance) {
        if (rnd.nextDouble() >= chance) return;
        Sender s = rnd.nextBoolean() ? Sender.DINARA : Sender.VADIM;
        post(s, script.line(s, event, tier(), v));
    }

    /** Меняет репутацию и записывает событие в БД, чтобы каждое изменение можно было объяснить. */
    private void changeReputation(int delta, String reason, long applicationId) {
        int old = reputation.get();
        int now = Math.max(0, Math.min(100, old + delta));
        reputation.set(now);
        repChange += now - old;
        final int d = day.get();
        final int m = minute.get();
        final int applied = now - old;
        dbRun("записать изменение репутации", () -> applications.addReputationEvent(d, m, applied, reason, applicationId));
    }

    // ------------------------------------------------------------------ работа с БД в фоне

    private void dbRun(String what, Runnable work) {
        dbExec.execute(() -> {
            try {
                work.run();
            } catch (Throwable t) {
                reportError(what, t);
            }
        });
    }

    private void reportError(String what, Throwable t) {
        String reason = t.getMessage() == null ? t.toString() : t.getMessage();
        String text = what + ": " + reason;
        System.err.println("Ошибка БД - " + text);
        Platform.runLater(() -> {
            if (errorShown) return; // одно сообщение на партию, чтобы не засыпать игрока окнами
            errorShown = true;
            onError.accept(text);
        });
    }

    /** Дожидается записи всех поставленных в очередь операций БД (для выхода из игры и проверок). */
    public void flush() {
        try {
            dbExec.submit(() -> { }).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            System.err.println("Не удалось дождаться записи в базу: " + e);
        }
    }

    /** Завершает поток БД после записи всего, что накопилось; вызывать перед закрытием соединения. */
    public void shutdown() {
        dbExec.shutdown();
        try {
            if (!dbExec.awaitTermination(5, TimeUnit.SECONDS)) System.err.println("Запись в базу не завершилась за 5 секунд");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------ сообщения

    private void postMorning() {
        int d = day.get();
        if (d == 1) {
            for (String s : script.introLines()) post(Sender.BOSS, s);
            post(Sender.DINARA, script.dinaraIntro());
            post(Sender.VADIM, script.vadimIntro());
        } else {
            post(Sender.BOSS, "День " + d + ". " + morningRemark());
        }
        for (Rule r : rules.unlockedOn(d)) {
            post(Sender.BOSS, "ПРИКАЗ №" + r.id() + ": " + r.description());
        }
        for (DocumentKind k : DocumentKind.values()) {
            if (k.unlockDay() == d && d > 1) {
                post(Sender.BOSS, "С сегодняшнего дня к заявкам прикладывают новый документ: «" + k.label() + "». Проверяй и его.");
            }
        }
        if (d >= 12) {
            post(Sender.NEWS, "Стоп-лист на сегодня: " + String.join(", ", stopNames) + ".");
        }
    }

    private String morningRemark() {
        return switch (tier()) {
            case HIGH -> "Ты у нас на хорошем счету. Не подведи, пока я занят своими делами.";
            case MID -> "Работаем как обычно. Часть моих дел сегодня опять на тебе.";
            case LOW -> "Репутация у тебя так себе. Постарайся сегодня никого не подвести.";
        };
    }

    private void chatter() {
        ReputationTier t = tier();
        double r = rnd.nextDouble();
        Sender s;
        if (t == ReputationTier.LOW) s = r < 0.25 ? Sender.BOSS : r < 0.55 ? Sender.DINARA : r < 0.85 ? Sender.VADIM : Sender.NEWS;
        else if (t == ReputationTier.HIGH) s = r < 0.35 ? Sender.BOSS : r < 0.65 ? Sender.DINARA : r < 0.8 ? Sender.VADIM : Sender.NEWS;
        else s = r < 0.30 ? Sender.BOSS : r < 0.55 ? Sender.DINARA : r < 0.8 ? Sender.VADIM : Sender.NEWS;
        String text = script.line(s, ChatScript.Event.IDLE, t, new HashMap<>());
        if (text != null) post(s, text);
    }

    private void post(Sender sender, String text) {
        if (text == null) return;
        messages.add(new ChatMessage(sender, text, Fmt.clock(minute.get()), day.get()));
        unread.get(sender).set(unread.get(sender).get() + 1);
    }

    public void markRead(Sender sender) {
        unread.get(sender).set(0);
    }

    private static Map<String, String> vars(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    // ------------------------------------------------------------------ сводки

    private DaySummary dayStats() {
        return new DaySummary(day.get(), served, approved, denied, correct, repaid, defaulted, unfinished,
                repChange, reputation.get(), capital.get(), dangerApproved, goodDenied);
    }

    private DaySummary totals() {
        return new DaySummary(TOTAL_DAYS, tServed, tApproved, tDenied, tCorrect, tRepaid, tDefaulted, 0,
                reputation.get() - START_REPUTATION, reputation.get(), capital.get(), tDangerApproved, tGoodDenied);
    }

    // ------------------------------------------------------------------ доступ для интерфейса

    public ReputationTier tier() { return ReputationTier.of(reputation.get()); }
    public RuleContext context() { return new RuleContext(day.get(), Fmt.dateOfDay(day.get()), new ArrayList<>(stopNames)); }
    public RuleBook rules() { return rules; }
    public List<Rule> activeRules() { return rules.active(day.get()); }

    public boolean isUnlocked(DocumentKind kind) { return kind.unlockDay() <= day.get(); }

    public IntegerProperty dayProperty() { return day; }
    public IntegerProperty minuteProperty() { return minute; }
    public IntegerProperty reputationProperty() { return reputation; }
    public LongProperty capitalProperty() { return capital; }
    public BooleanProperty pausedProperty() { return paused; }
    public BooleanProperty runningProperty() { return running; }
    public IntegerProperty completedDaysProperty() { return completedDays; }
    /** Тикают ли сейчас игровые часы (для проверки паузы). */
    public boolean isClockRunning() { return clock.getStatus() == Animation.Status.RUNNING; }
    /** Единственная активная заявка; null, пока готовится следующая. */
    public ObjectProperty<Client> activeProperty() { return active; }
    public IntegerProperty applicationNumberProperty() { return applicationNumber; }
    /** Последнее принятое решение (для анимации штампа). */
    public ObjectProperty<DecisionEvent> lastDecisionProperty() { return lastDecision; }
    public ObservableList<ChatMessage> messages() { return messages; }
    public IntegerProperty unreadProperty(Sender s) { return unread.get(s); }
    public ObservableList<String> stopList() { return stopNames; }

    public boolean isPaused() { return paused.get(); }
    public boolean isRunning() { return running.get(); }

    public void setOnDayEnd(Consumer<DaySummary> c) { this.onDayEnd = c; }
    public void setOnGameEnd(Consumer<DaySummary> c) { this.onGameEnd = c; }
    /** Сообщение об ошибке БД, которое нужно показать игроку (вызывается на FX-потоке, один раз за партию). */
    public void setOnError(Consumer<String> c) { this.onError = c; }
}
