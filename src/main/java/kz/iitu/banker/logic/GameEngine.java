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
import kz.iitu.banker.db.Portfolio;
import kz.iitu.banker.db.SaveDao;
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

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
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
    private final SaveDao saves;
    private final RuleBook rules = new RuleBook();
    private final Random rnd = new Random();
    private final ClientGenerator generator;
    private ChatScript script = new ChatScript(rnd);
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
    private Sender nextSpeaker;
    private final java.util.Set<Integer> reported = new java.util.HashSet<>();
    private boolean fired;
    public boolean isFired() { return fired; }
    private int seq;
    private int shownMinute;

    // подготовка следующей заявки (только FX-поток)
    private long generation;
    private Client readyClient;
    private CompletableFuture<Client> generated;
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
        this.saves = new SaveDao(db);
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
        lastDecision.set(null);
        script = new ChatScript(rnd);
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
        fired = false;
        tServed = tApproved = tDenied = tCorrect = tRepaid = tDefaulted = tDangerApproved = tGoodDenied = 0;
        clockHeld = false;
        startDay();
    }

    // Снимок делаем на паузе. Все операции с архивом проходят через ту же очередь, что и решения.
    public List<SaveDao.Entry> saves() { return saves.list(); }

    public CompletableFuture<Void> deleteSave(long id) {
        return CompletableFuture.runAsync(() -> saves.delete(id), dbExec);
    }

    public CompletableFuture<Long> saveGame(String name, GameState.TutorialProgress tutorial) {
        if (!isRunning() || !isPaused()) throw new IllegalStateException("Для сохранения остановите смену");
        // Между штампом и показом следующей анкеты её генерация ещё может быть в очереди.
        return generated.thenApply(client -> {
            Map<Sender, Integer> counts = new EnumMap<>(Sender.class);
            unread.forEach((sender, count) -> counts.put(sender, count.get()));
            return new GameState(1, dayStats(), totals(), minute.get(), totalTick, seq, shownMinute,
                    client, active.get() == null, pendingLoans, stopPersons, messages, counts,
                    chatIn, nextSpeaker, reported, tutorial);
        }).thenApplyAsync(state -> saves.create(name, state), dbExec);
    }

    public CompletableFuture<GameState.TutorialProgress> loadGame(long id) {
        if (isRunning() && !isPaused()) throw new IllegalStateException("Для загрузки остановите смену");
        return CompletableFuture.supplyAsync(() -> saves.restore(id), dbExec)
                .thenApplyAsync(state -> {
                    restore(state);
                    return state.tutorial();
                }, Platform::runLater);
    }

    /** После загрузки остаёмся на паузе до обновления окон и подсказок обучения. */
    private void restore(GameState state) {
        clock.stop();
        gap.stop();
        generation++;
        running.set(false);
        paused.set(true);
        clockHeld = fired = errorShown = false;
        active.set(null);
        lastDecision.set(null);
        DaySummary d = state.today();
        day.set(d.day());
        completedDays.set(d.day() - 1);
        minute.set(state.minute());
        totalTick = state.totalTick();
        reputation.set(d.reputation());
        capital.set(d.capital());
        served = d.served();
        approved = d.approved();
        denied = d.denied();
        correct = d.correct();
        repaid = d.repaid();
        defaulted = d.defaulted();
        repChange = d.repChange();
        unfinished = d.unfinished();
        dangerApproved = d.dangerApproved();
        goodDenied = d.goodDenied();
        DaySummary t = state.totals();
        tServed = t.served();
        tApproved = t.approved();
        tDenied = t.denied();
        tCorrect = t.correct();
        tRepaid = t.repaid();
        tDefaulted = t.defaulted();
        tDangerApproved = t.dangerApproved();
        tGoodDenied = t.goodDenied();
        pendingLoans.clear();
        pendingLoans.addAll(state.pendingLoans());
        stopPersons = state.stopPersons();
        stopNames.setAll(stopPersons.stream().map(PersonName::full).toList());
        script = new ChatScript(rnd);
        chatIn = state.chatIn();
        nextSpeaker = state.nextSpeaker();
        reported.clear();
        reported.addAll(state.reported());
        messages.setAll(state.messages());
        unread.forEach((sender, count) -> count.set(state.unread().getOrDefault(sender, 0)));
        applicationNumber.set(seq = state.seq());
        shownMinute = state.shownMinute();
        generatedToday = served + 1;
        gapDone = true;
        generated = CompletableFuture.completedFuture(state.client());
        readyClient = state.waiting() ? state.client() : null;
        if (!state.waiting()) active.set(state.client());
        running.set(true);
    }

    public void beginNextDay() {
        if (!running.get() && !fired && day.get() < TOTAL_DAYS) {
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
        chatIn = chatDelay();
        reported.clear();
        nextSpeaker = rnd.nextBoolean() ? Sender.DINARA : Sender.VADIM;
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
            post(nextSpeaker, script.line(nextSpeaker, tier()), 0);
            nextSpeaker = nextSpeaker == Sender.DINARA ? Sender.VADIM : Sender.DINARA;
            chatIn = chatDelay();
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
        }
        dbRun("очистка активной заявки", clients::deleteAll);

        if (day.get() >= TOTAL_DAYS) {
            List<Loan> rest = new ArrayList<>(pendingLoans);
            rest.sort(Comparator.comparingLong(Loan::dueTick));
            pendingLoans.clear();
            for (Loan l : rest) resolveLoan(l);
        }
        fired = reputation.get() == 0;
        if (fired || day.get() >= TOTAL_DAYS) {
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
        generated = new CompletableFuture<>();
        startGeneration(gen, 0);
    }

    /** Обучающий день: первая заявка надёжная, вторая - опасная (с красивой анкетой, но неподъёмным платежом), дальше по случаю. */
    private static Boolean forcedKind(int day, int index) {
        if (day == 2) return index == 0 ? Boolean.TRUE : index == 1 ? Boolean.FALSE : null;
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
        // Сброс, конец дня и загрузка уже очищают старую заявку в очереди БД.
        if (gen != generation || !running.get()) return;
        readyClient = c;
        generated.complete(c);
        tryShow(gen);
    }

    private void onGenerationFailed(long gen, int attempt, Throwable t) {
        if (gen != generation) return;
        if (attempt < GameConfig.GENERATION_RETRIES) startGeneration(gen, attempt + 1);
        else {
            generated.completeExceptionally(t);
            reportError("Не удалось подготовить заявку", t);
        }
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
        if (c.isVip()) post(Sender.BOSS, "К тебе " + c.getFullName()
                + ". Сумма " + Fmt.money(c.getAmount()) + ". Документы проверь лично. За убыток отвечаешь ты.", 0);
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

        dbRun("сохранить решение", () -> applications.archive(c, info));
        active.set(null);
        lastDecision.set(new DecisionEvent(c, approve));
        if (approve && !shouldApprove) changeReputation(ReputationRules.BAD_APPROVAL, "BAD_APPROVAL", c.getId());
        if (!approve && shouldApprove) {
            changeReputation(ReputationRules.COMPLAINT, "COMPLAINT", c.getId());
            if (c.isVip()) capital.set(capital.get() - Math.round(c.getAmount() * VIP_MISSED));
        }
        requestNextApplication(true);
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
        int old = reputation.get();
        if (l.willRepay()) {
            repaid++; tRepaid++;
            changeReputation(l.vip() ? ReputationRules.REPAID_VIP : ReputationRules.REPAID,
                    l.vip() ? "REPAID_VIP" : "REPAID", l.id());
            if (l.vip()) capital.set(capital.get() + Math.round(l.amount() * VIP_PROFIT));
        } else {
            defaulted++; tDefaulted++;
            changeReputation(ReputationRules.DEFAULT, "DEFAULT", l.id());
            if (l.vip()) capital.set(capital.get() - Math.round(l.amount() * VIP_LOSS));
        }
        onOutcome.accept(l.clientName() + (l.willRepay() ? " • возврат" : " • невозврат")
                + "  " + String.format("%+d", reputation.get() - old));
    }

    private Consumer<String> onOutcome = text -> {};
    public void setOnOutcome(Consumer<String> callback) { onOutcome = callback; }

    /** Меняет репутацию и записывает событие в БД, чтобы каждое изменение можно было объяснить. */
    private void changeReputation(int delta, String reason, long applicationId) {
        int old = reputation.get();
        int now = Math.max(0, Math.min(100, old + delta));
        reputation.set(now);
        repChange += now - old;
        final int d = day.get();
        final int m = minute.get();
        final int applied = now - old;
        int level = ChatScript.threshold(old, now);
        if (level != 0 && reported.add(level)) post(Sender.BOSS, ChatScript.boss(level), applied);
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
        clock.stop();
        gap.stop();
        generation++;
        dbExec.shutdown();
        try {
            if (!dbExec.awaitTermination(5, TimeUnit.SECONDS)) System.err.println("Запись в базу не завершилась за 5 секунд");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------ сообщения

    private int chatDelay() {
        return (45 + rnd.nextInt(31)) * 1000 / GameConfig.TICK_MILLIS;
    }

    private void postMorning() {
        int d = day.get();
        Rule rule = rules.unlockedOn(d).get(0);
        String extra = switch (d) {
            case 2 -> "С этого дня проверяйте выписку до принятия решения. ";
            case 3 -> "Открыт доступ к реестру. ";
            case 6 -> "Теперь требуйте справку о доходах. ";
            case 9 -> "К заявкам прикреплено удостоверение. ";
            default -> "";
        };
        post(Sender.NEWS, "Правление • Приказ №" + rule.unlockDay() + "\n" + extra + rule.description()
                + (d >= 12 ? "\nСтоп-лист на сегодня: " + String.join(", ", stopNames) + "." : ""), 0);
    }

    private void post(Sender sender, String text, int delta) {
        unread.get(sender).set(unread.get(sender).get() + 1);
        messages.add(new ChatMessage(sender, text, Fmt.clock(minute.get()), day.get(), delta));
    }

    public void markRead(Sender sender) {
        unread.get(sender).set(0);
    }

    public void portfolio(boolean week, Consumer<Portfolio> callback) {
        int today = day.get();
        dbRun("статистика", () -> {
            Portfolio result = Portfolio.read(db, today, week);
            Platform.runLater(() -> callback.accept(result));
        });
    }

    // Сводки

    private DaySummary dayStats() {
        return new DaySummary(day.get(), served, approved, denied, correct, repaid, defaulted, unfinished,
                repChange, reputation.get(), capital.get(), dangerApproved, goodDenied);
    }

    private DaySummary totals() {
        return new DaySummary(day.get(), tServed, tApproved, tDenied, tCorrect, tRepaid, tDefaulted, 0,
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
