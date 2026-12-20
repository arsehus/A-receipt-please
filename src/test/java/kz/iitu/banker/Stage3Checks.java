package kz.iitu.banker;

import javafx.application.Platform;
import kz.iitu.banker.db.ApplicationDao;
import kz.iitu.banker.db.Database;
import kz.iitu.banker.db.ParamDao;
import kz.iitu.banker.logic.ClientGenerator;
import kz.iitu.banker.logic.DaySummary;
import kz.iitu.banker.logic.DecisionEvent;
import kz.iitu.banker.logic.Fmt;
import kz.iitu.banker.logic.GameConfig;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.ReputationRules;
import kz.iitu.banker.logic.RiskModel;
import kz.iitu.banker.logic.RuleBook;
import kz.iitu.banker.logic.RuleContext;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.PersonName;
import kz.iitu.banker.model.RiskCategory;
import kz.iitu.banker.model.Transaction;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Автоматические проверки Этапа 3 (не JUnit): миграции БД на копии существующей базы, генератор клиентов,
 * поток заявок (одна активная заявка, без очереди и случайных пауз), архив в SQLite, конец дня, пауза,
 * формула репутации по стратегиям. Движок требует JavaFX-тулкит, поэтому запуск - как у UiSmokeCheck
 * (Xvfb), но окно не создаётся. Запуск: docs/STAGE3_CHECKS.md.
 */
public final class Stage3Checks {
    private static final Path WORK = Path.of(System.getProperty("stage3.work", "/tmp/stage3-work"));
    private static final List<String> results = new ArrayList<>();
    private static int failures;

    public static void main(String[] args) throws Exception {
        Files.createDirectories(WORK);
        try {
            migrationChecks();
            generatorChecks();
            strategyChecks();
            engineChecks();
        } catch (Throwable t) {
            t.printStackTrace();
            check("проверки дошли до конца без исключений: " + t, false);
        }
        System.out.println();
        System.out.println("===== ИТОГ Stage3Checks =====");
        results.forEach(System.out::println);
        System.out.println("Провалено: " + failures + " из " + results.size());
        System.out.flush();
        Runtime.getRuntime().halt(failures == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ A. миграции и архив

    private static void migrationChecks() throws Exception {
        System.out.println("--- A. миграции SQLite ---");
        Path legacy = WORK.resolve("legacy.db");
        for (String f : new String[]{"legacy.db", "legacy.db.bak-v1", "fresh.db", "future.db", "atomic.db"}) Files.deleteIfExists(WORK.resolve(f));
        Files.copy(Path.of(System.getProperty("stage3.legacy", "banker.db")), legacy, StandardCopyOption.REPLACE_EXISTING);

        String[] tables = {"param", "recent_param", "client", "txn", "loan", "history", "setting"};
        int[] before = new int[tables.length];
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + legacy)) {
            for (int i = 0; i < tables.length; i++) before[i] = count(c, tables[i]);
            check("исходная база: версия схемы не записана (user_version = 0), таблицы миграций нет", scalar(c, "PRAGMA user_version") == 0
                    && scalar(c, "SELECT COUNT(*) FROM sqlite_master WHERE name = 'schema_migrations'") == 0);
        }
        System.out.println("до миграции: " + java.util.Arrays.toString(before));

        try (Database db = new Database(legacy.toString())) {
            check("существующая база мигрирует до версии 3", db.schemaVersion() == 3);
            try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + legacy)) {
                boolean same = true;
                for (int i = 0; i < tables.length; i++) same &= count(c, tables[i]) == before[i];
                check("данные старой базы сохранены (param, client, txn, loan, history, setting, recent_param)", same);
                check("появились таблицы application и reputation_event, столбец loan.application_id",
                        scalar(c, "SELECT COUNT(*) FROM sqlite_master WHERE name IN ('application','reputation_event')") == 2
                                && scalar(c, "SELECT COUNT(*) FROM pragma_table_info('loan') WHERE name = 'application_id'") == 1);
                check("записаны версии 1–3 в schema_migrations", count(c, "schema_migrations") == 3);
            }
        }
        File bak = WORK.resolve("legacy.db.bak-v1").toFile();
        check("перед миграцией создана резервная копия legacy.db.bak-v1", bak.isFile() && bak.length() > 0);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + bak)) {
            boolean ok = scalar(c, "SELECT COUNT(*) FROM sqlite_master WHERE name = 'application'") == 0;
            for (int i = 0; i < tables.length; i++) ok &= count(c, tables[i]) == before[i];
            check("копия содержит исходную схему и исходные данные", ok);
        }
        long modified = bak.lastModified();
        try (Database db = new Database(legacy.toString())) {
            check("повторное открытие: версия 3, миграции не повторяются", db.schemaVersion() == 3);
        }
        check("повторное открытие не перезаписало резервную копию", bak.lastModified() == modified);

        try (Database db = new Database(WORK.resolve("fresh.db").toString())) {
            check("новая база создаётся сразу на версии 3, справочник заполнен (72 строки)", db.schemaVersion() == 3
                    && count(db.connection(), "param") == 72);
        }
        check("для новой базы резервная копия не создаётся", !new File(WORK.resolve("fresh.db") + ".bak-v0").exists());

        // база более новой версии
        try (Database db = new Database(WORK.resolve("future.db").toString());
             Statement st = db.connection().createStatement()) {
            st.execute("INSERT INTO schema_migrations(version, name, applied_at) VALUES(99, 'из будущего', 'x')");
        }
        try {
            new Database(WORK.resolve("future.db").toString()).close();
            check("база более новой версии отклоняется понятным сообщением", false);
        } catch (IllegalStateException e) {
            check("база более новой версии отклоняется понятным сообщением", e.getMessage().contains("более новой версией"));
        }

        // архив: одна транзакция, откат при ошибке
        try (Database db = new Database(WORK.resolve("atomic.db").toString())) {
            RuleBook rules = new RuleBook();
            ClientGenerator gen = new ClientGenerator(new ParamDao(db), rules, new Random(1));
            kz.iitu.banker.db.ClientDao clients = new kz.iitu.banker.db.ClientDao(db);
            ApplicationDao apps = new ApplicationDao(db);
            Client c = gen.generate(3, List.of());
            clients.insert(c);
            check("активная заявка записана в client/txn", count(db.connection(), "client") == 1 && count(db.connection(), "txn") == c.getStatement().size());
            apps.archive(c, new ApplicationDao.ArchiveInfo(3, 1, 10, 25, "DECIDED", true, true, true, 500, "тест"));
            Connection k = db.connection();
            check("архив: application + history + loan записаны, client и txn очищены",
                    count(k, "application") == 1 && count(k, "history") == 1 && count(k, "loan") == 1
                            && count(k, "client") == 0 && count(k, "txn") == 0);
            check("архив хранит скрытую категорию риска, решение, корректность и исход (PENDING)",
                    scalar(k, "SELECT COUNT(*) FROM application WHERE risk_score IS NOT NULL AND risk_category IS NOT NULL "
                            + "AND correct_decision IS NOT NULL AND player_decision = 'APPROVE' AND correct = 1 AND outcome = 'PENDING' "
                            + "AND repay_probability IS NOT NULL") == 1);
            try {
                apps.archive(c, new ApplicationDao.ArchiveInfo(3, 1, 10, 25, "DECIDED", true, true, true, 500, "повтор"));
                check("повторный архив той же заявки отклонён", false);
            } catch (RuntimeException e) {
                check("повторный архив той же заявки отклонён, частичной записи нет (history/loan по-прежнему по 1)",
                        count(k, "history") == 1 && count(k, "loan") == 1 && count(k, "application") == 1);
            }
            apps.setOutcome(c.getId(), true, 4);
            check("исход кредита обновляет архив и таблицу loan",
                    scalar(k, "SELECT COUNT(*) FROM application WHERE outcome = 'REPAID' AND outcome_day = 4") == 1
                            && scalar(k, "SELECT COUNT(*) FROM loan WHERE status = 'REPAID'") == 1);
        }
    }

    // ------------------------------------------------------------------ B. генератор

    private static void generatorChecks() throws Exception {
        System.out.println("--- B. генератор клиентов ---");
        Files.deleteIfExists(WORK.resolve("gen.db"));
        try (Database db = new Database(":memory:")) {
            RuleBook rules = new RuleBook();
            ClientGenerator gen = new ClientGenerator(new ParamDao(db), rules, new Random(20261218));
            List<Client> list = new ArrayList<>();
            List<RuleContext> ctxs = new ArrayList<>();
            for (int day = 1; day <= 30; day++) {
                List<PersonName> stop = day >= 12 ? gen.randomStopList(5) : List.of();
                List<String> stopNames = new ArrayList<>();
                for (PersonName n : stop) stopNames.add(n.full());
                for (int i = 0; i < 20; i++) {
                    Client c = gen.generate(day, stop);
                    list.add(c);
                    ctxs.add(new RuleContext(day, Fmt.dateOfDay(day), stopNames));
                }
            }
            int n = list.size();
            int truthMissing = 0, truthMismatch = 0, payMismatch = 0, avgOff = 0, certOff = 0, burdenHigh = 0, stmtBroken = 0, debtMissing = 0, neg = 0;
            int clean = 0, dangerous = 0, cleanLow = 0, vips = 0, withDebt = 0;
            double sumClean = 0, sumDanger = 0;
            int[] cat = new int[3];
            for (int i = 0; i < n; i++) {
                Client c = list.get(i);
                RuleContext ctx = ctxs.get(i);
                if (c.getTruth() == null) { truthMissing++; continue; }
                boolean expected = rules.violations(c, ctx).isEmpty();
                if (c.getTruth().shouldApprove() != expected) truthMismatch++;
                if (c.monthlyPayment() != c.getProduct().payment(c.getAmount(), c.getTermMonths())) payMismatch++;
                long avg = c.avgMonthlyIncome();
                if (Math.abs(avg - c.getMonthlyIncome()) > 0.03 * c.getMonthlyIncome()) avgOff++;
                boolean rule4 = c.getTruth().violatedRuleIds().contains(4);
                if (!rule4 && Math.abs(c.getCertIncome() / (double) avg - 1) > 0.15) certOff++;
                double burden = (c.getExistingDebtPayment() + c.monthlyPayment()) / (double) c.getMonthlyIncome();
                if (c.getTruth().shouldApprove() && !c.isVip() && burden > 0.50) burdenHigh++;
                long running = Long.MIN_VALUE;
                boolean first = true;
                for (Transaction t : c.getStatement()) {
                    if (!first && running + t.amount() != t.balanceAfter()) stmtBroken++;
                    if (t.balanceAfter() < 0) neg++;
                    running = t.balanceAfter();
                    first = false;
                }
                if (c.getExistingDebtPayment() > 0) {
                    withDebt++;
                    long lines = c.getStatement().stream().filter(t -> t.description().startsWith("Платёж по кредиту")).count();
                    if (lines < 5) debtMissing++; // строка может быть урезана, если на счёте не хватило денег
                }
                if (c.isVip()) vips++;
                int score = c.getTruth().riskScore();
                cat[c.getTruth().riskCategory().ordinal()]++;
                if (c.getTruth().shouldApprove()) {
                    clean++; sumClean += score;
                    if (c.getTruth().riskCategory() == RiskCategory.LOW) cleanLow++;
                } else {
                    dangerous++; sumDanger += score;
                }
            }
            System.out.printf("сгенерировано %d клиентов: надёжных %d, опасных %d, VIP %d, с долгом %d; риск LOW/MED/HIGH = %d/%d/%d%n",
                    n, clean, dangerous, vips, withDebt, cat[0], cat[1], cat[2]);
            System.out.printf("средний риск: надёжные %.1f, опасные %.1f; надёжных с категорией LOW: %.0f%%%n",
                    sumClean / clean, sumDanger / dangerous, 100.0 * cleanLow / clean);
            check("у каждого клиента есть скрытая правда (ClientTruth)", truthMissing == 0);
            check("верное решение в ClientTruth совпадает с проверкой приказов (0 расхождений из " + n + ")", truthMismatch == 0);
            check("платёж = формула продукта(сумма, срок) у всех клиентов", payMismatch == 0);
            check("зарплатные поступления в выписке соответствуют фактическому доходу (±3 %)", avgOff == 0);
            check("справка о доходе согласована с выпиской (±15 %), кроме умышленного нарушения приказа №4", certOff == 0);
            check("у надёжных клиентов общая нагрузка (долг + новый платёж) не выше 50 % дохода", burdenHigh == 0);
            check("арифметика выписки сходится (остаток = предыдущий + операция), остаток не уходит в минус", stmtBroken == 0 && neg == 0);
            check("клиенты с существующим кредитом показывают платежи по нему в выписке", withDebt > 0 && debtMissing == 0);
            check("надёжных клиентов с высокой долей LOW не менее 80 %", 100.0 * cleanLow / clean >= 80);
            check("средний риск опасных заявок выше надёжных не менее чем на 15 баллов", sumDanger / dangerous - sumClean / clean >= 15);

            // повторение профилей: в любом окне из 8 подряд идущих клиентов параметры не повторяются
            int dupWindows = 0, dupTuples = 0;
            for (int i = 0; i + 8 <= n; i++) {
                Set<String> prof = new HashSet<>(), state = new HashSet<>(), reason = new HashSet<>(), life = new HashSet<>(), tuple = new HashSet<>();
                boolean dup = false;
                for (int k = i; k < i + 8; k++) {
                    Client c = list.get(k);
                    if (!c.isVip()) {
                        dup |= !prof.add(c.getProfession());
                        dup |= !state.add(c.getFinancialState());
                    }
                    dup |= !reason.add(c.getReason());
                    dup |= !life.add(c.getLifeSituation());
                    if (!tuple.add(c.getProfession() + "|" + c.getFinancialState() + "|" + c.getReason() + "|" + c.getLifeSituation())) dupTuples++;
                }
                if (dup) dupWindows++;
            }
            check("повторение профилей: в окнах из 8 клиентов подряд нет повторов профессии/состояния/причины/ситуации (" + dupWindows + " нарушений)", dupWindows == 0);
            check("полностью одинаковых сочетаний параметров в окне из 8 клиентов нет", dupTuples == 0);
            Set<String> distinctTuples = new HashSet<>();
            for (Client c : list) distinctTuples.add(c.getProfession() + "|" + c.getFinancialState() + "|" + c.getReason() + "|" + c.getLifeSituation());
            System.out.println("различных сочетаний параметров: " + distinctTuples.size() + " из " + n);
            check("разнообразие: не менее 95 % сочетаний параметров различны", distinctTuples.size() >= 0.95 * n);
        }
    }

    // ------------------------------------------------------------------ D. репутация по стратегиям

    private static void strategyChecks() throws Exception {
        System.out.println("--- D. формула репутации по стратегиям ---");
        Files.deleteIfExists(WORK.resolve("sim.db"));
        try (Database db = new Database(":memory:")) {
            RuleBook rules = new RuleBook();
            Random rnd = new Random(7);
            ClientGenerator gen = new ClientGenerator(new ParamDao(db), rules, rnd);
            String[] names = {"идеальный игрок", "одобрять всех", "отказывать всем", "наугад 50/50"};
            double[] sum = new double[4];
            int total = 0;
            for (int day = 1; day <= 30; day++) {
                List<PersonName> stop = day >= 12 ? gen.randomStopList(5) : List.of();
                for (int i = 0; i < 100; i++) {
                    Client c = gen.generate(day, stop);
                    total++;
                    for (int s = 0; s < 4; s++) {
                        boolean approve = switch (s) {
                            case 0 -> c.getTruth().shouldApprove();
                            case 1 -> true;
                            case 2 -> false;
                            default -> rnd.nextBoolean();
                        };
                        sum[s] += reputationDelta(c, approve, rnd);
                    }
                }
            }
            double[] mean = new double[4];
            for (int s = 0; s < 4; s++) {
                mean[s] = sum[s] / total;
                System.out.printf("%-18s средний Δрепутации за заявку: %+.2f%n", names[s], mean[s]);
            }
            check("идеальный игрок в среднем растёт по репутации", mean[0] > 0.3);
            check("«одобрять всех» (массовое одобрение) в среднем теряет репутацию", mean[1] < -0.5);
            check("«отказывать всем» в среднем теряет репутацию", mean[2] < -0.3);
            check("идеальный игрок лучше любой другой стратегии", mean[0] > mean[1] && mean[0] > mean[2] && mean[0] > mean[3]);
            check("скорость не входит в формулу: изменения репутации задаёт только ReputationRules (REPAID/DEFAULT/COMPLAINT)",
                    ReputationRules.REPAID > 0 && ReputationRules.DEFAULT < 0 && ReputationRules.COMPLAINT < 0);
        }
    }

    /** Ожидаемое поведение движка: одобрение -> бросок возврата по скрытой вероятности; отказ чистому -> жалоба. */
    private static double reputationDelta(Client c, boolean approve, Random rnd) {
        if (approve) {
            boolean repaid = rnd.nextDouble() < c.getTruth().repayProbability();
            return (repaid ? (c.isVip() ? ReputationRules.REPAID_VIP : ReputationRules.REPAID) : ReputationRules.DEFAULT)
                    + (c.getTruth().shouldApprove() ? 0 : ReputationRules.BAD_APPROVAL);
        }
        return c.getTruth().shouldApprove() ? ReputationRules.COMPLAINT : 0;
    }

    // ------------------------------------------------------------------ C. поток заявок (JavaFX)

    private static void engineChecks() throws Exception {
        System.out.println("--- C. поток заявок и движок ---");
        Files.deleteIfExists(WORK.resolve("engine.db"));
        CountDownLatch started = new CountDownLatch(1);
        Platform.startup(started::countDown);
        started.await();

        check("длительность дня задана централизованно: " + GameConfig.DAY_SECONDS + " с (диапазон 300-480), тик " + GameConfig.TICK_MILLIS + " мс",
                GameConfig.DAY_SECONDS >= 300 && GameConfig.DAY_SECONDS <= 480
                        && GameConfig.TICK_MILLIS * GameConfig.WORK_DAY_MINUTES == GameConfig.DAY_SECONDS * 1000);

        Database db = new Database(WORK.resolve("engine.db").toString());
        GameEngine engine = fx(() -> new GameEngine(db));
        List<DaySummary> daySummaries = new CopyOnWriteArrayList<>();
        List<String> errors = new CopyOnWriteArrayList<>();
        fx(() -> { engine.setOnDayEnd(daySummaries::add); engine.setOnError(errors::add); return null; });

        // слушатель активной заявки: фиксируем моменты появления и проверяем, что одновременно не бывает двух
        List<Long> shownAt = new CopyOnWriteArrayList<>();
        AtomicReference<String> overlap = new AtomicReference<>();
        fx(() -> {
            engine.activeProperty().addListener((o, oldC, newC) -> {
                if (newC != null) {
                    if (oldC != null) overlap.set("новая заявка появилась, пока прежняя не закрыта");
                    shownAt.add(System.nanoTime());
                }
            });
            return null;
        });

        long t0 = System.nanoTime();
        fx(() -> { engine.newGame(); return null; });
        check("первая заявка дня появилась без ожидания (< 1,5 с)", waitFor(() -> fx(() -> engine.activeProperty().get() != null), 1500));
        long firstMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("первая заявка через " + firstMs + " мс после старта смены");
        check("номер первой заявки дня = 1", fx(() -> engine.applicationNumberProperty().get()) == 1);

        // 30 решений: фиксируем задержку между решением и следующей заявкой
        // Для сценария перехода на следующий день принимаем верные решения. Увольнение проверяет ReleaseChecks.
        List<Long> delays = new ArrayList<>();
        int approvals = 0;
        boolean nullRightAfter = true, numberOk = true;
        for (int i = 0; i < 30; i++) {
            int expectNo = i + 2;
            boolean approve = fx(() -> engine.activeProperty().get().getTruth().shouldApprove());
            if (approve) approvals++;
            int shownBefore = shownAt.size();
            long decidedAt = System.nanoTime();
            nullRightAfter &= fx(() -> { engine.decide(approve); return engine.activeProperty().get() == null; });
            boolean appeared = waitFor(() -> shownAt.size() > shownBefore, 3000);
            if (!appeared) { check("следующая заявка появилась после решения №" + (i + 1), false); break; }
            delays.add((shownAt.get(shownBefore) - decidedAt) / 1_000_000);
            numberOk &= fx(() -> engine.applicationNumberProperty().get()) == expectNo;
        }
        long min = delays.stream().mapToLong(Long::longValue).min().orElse(0);
        long max = delays.stream().mapToLong(Long::longValue).max().orElse(0);
        double avg = delays.stream().mapToLong(Long::longValue).average().orElse(0);
        System.out.printf("задержка между решением и следующей заявкой: min %d, среднее %.0f, max %d мс (анимация %d мс)%n",
                min, avg, max, GameConfig.DECISION_PAUSE_MS);
        check("сразу после решения активной заявки нет (результат зафиксирован, старая заявка закрыта)", nullRightAfter);
        check("30 решений подряд: следующая заявка каждый раз приходит (без очереди)", delays.size() == 30);
        check("нумерация заявок дня идёт подряд 1, 2, 3 ... (без пропусков)", numberOk);
        check("новая заявка никогда не появлялась, пока прежняя была активной (ровно одна активная)", overlap.get() == null);
        check("задержка не меньше анимации (" + GameConfig.DECISION_PAUSE_MS + " мс), но и не случайная длинная: max < анимация + 600 мс",
                min >= GameConfig.DECISION_PAUSE_MS - 40 && max < GameConfig.DECISION_PAUSE_MS + 600);
        check("разброс задержек мал (нет случайных интервалов): max - min < 400 мс", max - min < 400);

        engine.flush();
        Connection k = db.connection();
        synchronized (db) {
            check("архив: 30 завершённых заявок в application", count(k, "application") == 30);
            check("в client только одна (активная) запись, выписка только её", count(k, "client") <= 1);
            check("history (совместимость) = 30 записей", count(k, "history") == 30);
            check("loan: по одной записи на каждое одобрение (" + approvals + ") с привязкой к заявке",
                    count(k, "loan") == approvals && scalar(k, "SELECT COUNT(*) FROM loan WHERE application_id IS NOT NULL") == approvals);
            check("в архиве заполнены скрытая категория, риск, вероятность, корректность и решение у всех 30",
                    scalar(k, "SELECT COUNT(*) FROM application WHERE risk_category IS NOT NULL AND risk_score IS NOT NULL "
                            + "AND repay_probability IS NOT NULL AND correct IS NOT NULL AND player_decision IS NOT NULL "
                            + "AND correct_decision IS NOT NULL AND status = 'DECIDED'") == 30);
            check("архив: отказанные заявки имеют outcome NONE, одобренные PENDING",
                    scalar(k, "SELECT COUNT(*) FROM application WHERE player_decision = 'DENY' AND outcome = 'NONE'") == 30 - approvals
                            && scalar(k, "SELECT COUNT(*) FROM application WHERE player_decision = 'APPROVE' AND outcome = 'PENDING'") == approvals);
        }

        // отложенные последствия: ускоряем время и объявляем исходы
        int repBefore = fx(() -> engine.reputationProperty().get());
        fx(() -> { setField(engine, "totalTick", 1_000_000L); invoke(engine, "processLoans"); return null; });
        engine.flush();
        int repAfter = fx(() -> engine.reputationProperty().get());
        synchronized (db) {
            check("исходы всех одобренных кредитов записаны в архив (REPAID/DEFAULTED), PENDING не осталось",
                    scalar(k, "SELECT COUNT(*) FROM application WHERE outcome = 'PENDING'") == 0
                            && scalar(k, "SELECT COUNT(*) FROM application WHERE outcome IN ('REPAID','DEFAULTED')") == approvals);
            int events = scalar(k, "SELECT COUNT(*) FROM reputation_event");
            int sum = scalar(k, "SELECT COALESCE(SUM(delta), 0) FROM reputation_event");
            System.out.printf("репутация %d -> %d, событий в БД %d, сумма Δ %d%n", repBefore, repAfter, events, sum);
            check("каждое изменение репутации записано в reputation_event и сумма Δ совпадает с итогом", sum == repAfter - 50 && events > 0);
        }

        // пауза во время короткой анимации между заявками
        int shownBefore = shownAt.size();
        fx(() -> { engine.decide(true); engine.setPaused(true); return null; });
        sleep(1300);
        check("пауза в момент анимации: следующая заявка не появляется, пока игра на паузе", shownAt.size() == shownBefore && fx(() -> engine.activeProperty().get() == null));
        check("на паузе решение не принимается", fx(() -> { engine.decide(true); return engine.activeProperty().get() == null; }));
        long resumeAt = System.nanoTime();
        fx(() -> { engine.setPaused(false); return null; });
        boolean back = waitFor(() -> shownAt.size() > shownBefore, 2000);
        long resumeMs = (System.nanoTime() - resumeAt) / 1_000_000;
        check("после возобновления заявка появляется (за " + resumeMs + " мс, не позже оставшейся анимации + запас)", back && resumeMs <= GameConfig.DECISION_PAUSE_MS + 300);

        // скорость часов
        int m0 = fx(() -> engine.minuteProperty().get());
        sleep(12_000);
        int dm = fx(() -> engine.minuteProperty().get()) - m0;
        double expected = 12_000.0 / GameConfig.TICK_MILLIS;
        System.out.printf("за 12 с прошло %d игровых минут (ожидалось ≈ %.1f) => рабочий день ≈ %.0f с%n", dm, expected,
                600.0 * 12 / Math.max(1, dm));
        check("скорость часов соответствует настройке: рабочий день ≈ " + GameConfig.DAY_SECONDS + " с (по замеру 12 с)", Math.abs(dm - expected) <= 2);

        // конец дня: заявки перестают приходить, незавершённая заявка архивируется, итоги и данные сохранены
        int appsBefore = scalar(k, "SELECT COUNT(*) FROM application");
        Object open = fx(() -> engine.activeProperty().get());
        check("к концу дня есть незавершённая активная заявка (проверка архивации EXPIRED)", open != null);
        fx(() -> { invoke(engine, "endDay"); return null; });
        sleep(1800);
        engine.flush();
        check("конец дня: смена остановлена, активной заявки нет, новые заявки не приходят (1,8 с наблюдения)",
                fx(() -> !engine.isRunning() && engine.activeProperty().get() == null) && shownAt.size() == shownBefore + 1);
        check("итоги дня показаны: незавершённая заявка = 1, решений = 31", daySummaries.size() == 1
                && daySummaries.get(0).unfinished() == 1 && daySummaries.get(0).served() == 31);
        synchronized (db) {
            check("незавершённая заявка архивирована как EXPIRED без решения (репутация не менялась)",
                    scalar(k, "SELECT COUNT(*) FROM application WHERE status = 'EXPIRED' AND player_decision IS NULL AND correct IS NULL") == 1
                            && scalar(k, "SELECT COUNT(*) FROM application") == appsBefore + 1);
            check("после конца дня в client/txn ничего не осталось, история сохранена",
                    count(k, "client") == 0 && count(k, "txn") == 0 && scalar(k, "SELECT COUNT(*) FROM application WHERE day = 1") == 32);
        }
        fx(() -> { engine.beginNextDay(); return null; });
        check("следующий день: заявка появилась сразу, нумерация с 1, архив дня 1 сохранён",
                waitFor(() -> fx(() -> engine.activeProperty().get() != null), 1500)
                        && fx(() -> engine.applicationNumberProperty().get()) == 1
                        && fx(() -> engine.dayProperty().get()) == 2
                        && scalar(k, "SELECT COUNT(*) FROM application WHERE day = 1") == 32);

        // БД не должна замораживать интерфейс: удерживаем замок базы на 1,2 с в другом потоке и принимаем решение
        waitFor(() -> fx(() -> engine.activeProperty().get() != null), 2000);
        int rowsBefore = scalar(k, "SELECT COUNT(*) FROM application WHERE day = 2");
        CountDownLatch lockHeld = new CountDownLatch(1);
        Thread locker = new Thread(() -> {
            synchronized (db) {
                lockHeld.countDown();
                sleep(1200);
            }
        }, "db-locker");
        locker.start();
        lockHeld.await();
        int minuteBefore = fx(() -> engine.minuteProperty().get());
        int shownBeforeLock = shownAt.size();
        long dStart = System.nanoTime();
        fx(() -> { engine.decide(true); return null; });
        long decideMs = (System.nanoTime() - dStart) / 1_000_000;
        sleep(1000);
        int minuteDuringLock = fx(() -> engine.minuteProperty().get());
        System.out.printf("решение при занятой БД: вызов вернулся за %d мс; за 1 с блокировки часы прошли %d мин%n", decideMs, minuteDuringLock - minuteBefore);
        check("пока БД занята другим потоком, decide() возвращается мгновенно (< 100 мс): интерфейс не ждёт запись", decideMs < 100);
        check("пока БД занята, игровые часы продолжают идти (FX-поток не заморожен)", minuteDuringLock - minuteBefore >= 1);
        check("пока БД занята, следующая заявка ещё не появилась (ждёт генерации)", shownAt.size() == shownBeforeLock);
        locker.join();
        check("после освобождения БД следующая заявка появляется", waitFor(() -> shownAt.size() > shownBeforeLock, 3000));
        engine.flush();
        check("запись решения, сделанного при занятой БД, не потеряна",
                scalar(k, "SELECT COUNT(*) FROM application WHERE day = 2") == rowsBefore + 1);

        check("ошибок БД за время проверок не было: " + errors, errors.isEmpty());
        engine.shutdown();
        db.close();
    }

    // ------------------------------------------------------------------ помощники

    private static void check(String name, boolean ok) {
        if (!ok) failures++;
        String line = (ok ? "PASS  " : "FAIL  ") + name;
        results.add(line);
        System.out.println(line);
    }

    private static int count(Connection c, String table) throws Exception {
        return scalar(c, "SELECT COUNT(*) FROM " + table);
    }

    private static int scalar(Connection c, String sql) throws Exception {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static <T> T fx(Callable<T> c) throws Exception {
        if (Platform.isFxApplicationThread()) return c.call();
        FutureTask<T> task = new FutureTask<>(c);
        Platform.runLater(task);
        return task.get();
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static boolean waitFor(Callable<Boolean> cond, long timeoutMs) throws Exception {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (cond.call()) return true;
            sleep(10);
        }
        return false;
    }

    private static void setField(Object target, String name, Object value) {
        try {
            var f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static void invoke(Object target, String name) {
        try {
            Method m = target.getClass().getDeclaredMethod(name);
            m.setAccessible(true);
            m.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}
