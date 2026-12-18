package kz.iitu.banker.logic;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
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
import kz.iitu.banker.db.ClientDao;
import kz.iitu.banker.db.Database;
import kz.iitu.banker.db.Loan;
import kz.iitu.banker.db.LoanDao;
import kz.iitu.banker.db.ParamDao;
import kz.iitu.banker.model.ChatMessage;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.DocumentKind;
import kz.iitu.banker.model.PersonName;
import kz.iitu.banker.model.ReputationTier;
import kz.iitu.banker.model.Sender;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

/**
 * Ядро игры: часы, очередь клиентов, решения игрока, исход кредитов, репутация и сообщения.
 * Интерфейс только наблюдает за свойствами движка и вызывает его методы.
 */
public final class GameEngine {
    public static final int TOTAL_DAYS = 30;
    /** 600 секунд = 10 часов рабочего дня: одна реальная секунда - одна игровая минута. */
    public static final int DAY_SECONDS = 600;
    public static final int QUEUE_MAX = 6;
    public static final int START_REPUTATION = 50;
    public static final long START_CAPITAL = 50_000_000L;

    private static final int REP_REPAID = 2;
    private static final int REP_REPAID_VIP = 5;
    private static final int REP_DEFAULT = -6;
    private static final int REP_COMPLAINT = -2;
    private static final double VIP_PROFIT = 0.08;
    private static final double VIP_LOSS = 0.35;
    private static final double VIP_MISSED = 0.03;

    private final Database db;
    private final ClientDao clients;
    private final LoanDao loans;
    private final RuleBook rules = new RuleBook();
    private final Random rnd = new Random();
    private final ClientGenerator generator;
    private final ChatScript script = new ChatScript(rnd);
    private final Timeline clock;

    private final IntegerProperty day = new SimpleIntegerProperty(1);
    private final IntegerProperty minute = new SimpleIntegerProperty(0);
    private final IntegerProperty reputation = new SimpleIntegerProperty(START_REPUTATION);
    private final LongProperty capital = new SimpleLongProperty(START_CAPITAL);
    private final BooleanProperty paused = new SimpleBooleanProperty(false);
    private final BooleanProperty running = new SimpleBooleanProperty(false);
    /** Сколько рабочих дней уже полностью завершено в текущей партии (нужно, чтобы открыть статистику). */
    private final IntegerProperty completedDays = new SimpleIntegerProperty(0);
    private final ObservableList<Client> queue = FXCollections.observableArrayList();
    private final ObjectProperty<Client> selected = new SimpleObjectProperty<>();
    private final ObservableList<ChatMessage> messages = FXCollections.observableArrayList();
    private final Map<Sender, IntegerProperty> unread = new EnumMap<>(Sender.class);
    private final ObservableList<String> stopNames = FXCollections.observableArrayList();
    private List<PersonName> stopPersons = new ArrayList<>();

    private long totalTick;
    private int spawnIn;
    private int chatIn;

    // счётчики текущего дня и всей игры
    private int served, approved, denied, correct, repaid, defaulted, repChange, notServed;
    private int tServed, tApproved, tDenied, tCorrect, tRepaid, tDefaulted;

    private Consumer<DaySummary> onDayEnd = s -> { };
    private Consumer<DaySummary> onGameEnd = s -> { };

    public GameEngine(Database db) {
        this.db = db;
        this.clients = new ClientDao(db);
        this.loans = new LoanDao(db);
        this.generator = new ClientGenerator(new ParamDao(db), rules, rnd);
        for (Sender s : Sender.values()) unread.put(s, new SimpleIntegerProperty(0));
        clock = new Timeline(new KeyFrame(Duration.seconds(1), e -> tick()));
        clock.setCycleCount(Animation.INDEFINITE);
    }

    // ------------------------------------------------------------------ управление игрой

    public void newGame() {
        clock.stop();
        db.resetGame();
        queue.clear();
        selected.set(null);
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
        tServed = tApproved = tDenied = tCorrect = tRepaid = tDefaulted = 0;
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
        served = approved = denied = correct = repaid = defaulted = repChange = notServed = 0;
        spawnIn = 3;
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
    }

    public void setPaused(boolean value) {
        if (!running.get() || paused.get() == value) return;
        paused.set(value);
        if (value) clock.pause();
        else clock.play();
    }

    public void togglePause() {
        setPaused(!paused.get());
    }

    // ------------------------------------------------------------------ тик часов

    private void tick() {
        if (!running.get() || paused.get()) return;
        totalTick++;
        minute.set(minute.get() + 1);

        if (--spawnIn <= 0) {
            spawnClient();
            int base = Difficulty.spawnInterval(day.get());
            spawnIn = Math.max(15, base - 8 + rnd.nextInt(17));
        }
        processLoans();
        if (--chatIn <= 0) {
            chatter();
            chatIn = 70 + rnd.nextInt(70);
        }
        if (minute.get() >= DAY_SECONDS) endDay();
    }

    private void spawnClient() {
        if (queue.size() >= QUEUE_MAX) return;
        Client c = generator.generate(day.get(), stopPersons);
        clients.insert(c);
        queue.add(c);
        if (selected.get() == null) selected.set(c);
    }

    private void endDay() {
        clock.stop();
        running.set(false);
        completedDays.set(Math.max(completedDays.get(), day.get()));
        notServed = queue.size();
        if (notServed > 0) {
            post(Sender.BOSS, script.line(Sender.BOSS, ChatScript.Event.QUEUE_LEFT, tier(), vars("n", String.valueOf(notServed))));
        }
        clients.deleteAll();
        queue.clear();
        selected.set(null);

        if (day.get() >= TOTAL_DAYS) {
            for (Loan l : loans.active()) resolveLoan(l);
            onGameEnd.accept(totals());
        } else {
            onDayEnd.accept(dayStats());
        }
    }

    // ------------------------------------------------------------------ решения игрока

    public void select(Client c) {
        if (c != null && queue.contains(c)) selected.set(c);
    }

    public void selectNext() {
        if (queue.isEmpty()) return;
        int i = queue.indexOf(selected.get());
        selected.set(queue.get((i + 1) % queue.size()));
    }

    public void decide(Client c, boolean approve) {
        if (!running.get() || paused.get() || c == null || !queue.contains(c)) return;
        List<String> violations = rules.violations(c, context());
        boolean shouldApprove = violations.isEmpty();
        boolean right = approve == shouldApprove;
        loans.addHistory(day.get(), c.getFullName(), c.getProduct().label(), c.getAmount(), approve, right);

        served++; tServed++;
        if (approve) { approved++; tApproved++; } else { denied++; tDenied++; }
        if (right) { correct++; tCorrect++; }

        if (approve) {
            // исход выдачи известен заранее, но станет понятен только через несколько игровых часов
            boolean willRepay = shouldApprove ? rnd.nextDouble() < 0.93 : rnd.nextDouble() < 0.10;
            long due = totalTick + 150 + rnd.nextInt(180);
            String note = shouldApprove ? "по документам всё было чисто - не повезло" : String.join("; ", violations);
            loans.insert(c.getFullName(), c.isVip(), c.getAmount(), day.get(), due, willRepay, note);
        } else if (shouldApprove) {
            complaint(c);
        }

        // данные клиента обнуляются: строка и выписка удаляются из БД
        clients.delete(c.getId());
        int idx = queue.indexOf(c);
        queue.remove(c);
        if (selected.get() == c) {
            selected.set(queue.isEmpty() ? null : queue.get(Math.min(idx, queue.size() - 1)));
        }
    }

    private void complaint(Client c) {
        changeReputation(REP_COMPLAINT);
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
        for (Loan l : loans.due(totalTick)) resolveLoan(l);
    }

    private void resolveLoan(Loan l) {
        loans.close(l.id(), l.willRepay());
        Map<String, String> v = vars("c", l.clientName(), "a", Fmt.money(l.amount()), "r", l.note());
        if (l.willRepay()) {
            repaid++; tRepaid++;
            changeReputation(l.vip() ? REP_REPAID_VIP : REP_REPAID);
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
            changeReputation(REP_DEFAULT);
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

    private void changeReputation(int delta) {
        int old = reputation.get();
        int now = Math.max(0, Math.min(100, old + delta));
        reputation.set(now);
        repChange += now - old;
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
        return new DaySummary(day.get(), served, approved, denied, correct, repaid, defaulted, notServed,
                repChange, reputation.get(), capital.get());
    }

    private DaySummary totals() {
        return new DaySummary(TOTAL_DAYS, tServed, tApproved, tDenied, tCorrect, tRepaid, tDefaulted, 0,
                reputation.get() - START_REPUTATION, reputation.get(), capital.get());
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
    public ObservableList<Client> queue() { return queue; }
    public ObjectProperty<Client> selectedProperty() { return selected; }
    public ObservableList<ChatMessage> messages() { return messages; }
    public IntegerProperty unreadProperty(Sender s) { return unread.get(s); }
    public ObservableList<String> stopList() { return stopNames; }

    public boolean isPaused() { return paused.get(); }
    public boolean isRunning() { return running.get(); }

    public void setOnDayEnd(Consumer<DaySummary> c) { this.onDayEnd = c; }
    public void setOnGameEnd(Consumer<DaySummary> c) { this.onGameEnd = c; }
}
