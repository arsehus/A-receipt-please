package kz.iitu.banker.logic;

import kz.iitu.banker.db.Param;
import kz.iitu.banker.db.ParamDao;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.Inspection.Field;
import kz.iitu.banker.model.PersonName;
import kz.iitu.banker.model.ProductType;
import kz.iitu.banker.model.TxKind;
import kz.iitu.banker.model.Transaction;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Собирает нового клиента из случайных параметров (профессия, состояние, причина, жизненная ситуация)
 * и строит ему выписку и документы. Параметры, которые только что были у других клиентов,
 * не выдаются повторно (см. ParamDao.pickFresh), поэтому пятый клиент не похож на первого.
 */
public final class ClientGenerator {
    /** Сколько последних клиентов «помнит» генератор, чтобы не повторять параметры. */
    public static final int RECENT_WINDOW = 8;

    private static final String[] MALE = {"Азамат", "Данияр", "Ерлан", "Руслан", "Сергей", "Тимур", "Максим",
            "Нурлан", "Берик", "Андрей", "Айдар", "Виктор", "Арман", "Бауыржан", "Санжар", "Дмитрий", "Олжас",
            "Игорь", "Алихан", "Артём", "Марат", "Кирилл", "Ильяс", "Тамерлан"};
    private static final String[] FEMALE = {"Алия", "Мадина", "Асель", "Ольга", "Айгуль", "Дарья", "Жанна",
            "Лейла", "Камила", "Ирина", "Елена", "Динара", "Назерке", "Светлана", "Айгерим", "Татьяна",
            "Гульнара", "Салтанат", "Анна", "Карина", "Аружан", "Наталья", "Мерей", "Виктория"};
    private static final String[] LAST = {"Ахметов", "Сериков", "Омаров", "Иванов", "Касымов", "Нурпеисов",
            "Смагулов", "Попов", "Жумабаев", "Соколов", "Бекмуратов", "Ким", "Петров", "Алиев", "Сапаров",
            "Волков", "Тулегенов", "Кузнецов", "Мусин", "Абдрахманов", "Ли", "Белов", "Оспанов", "Ержанов",
            "Сатыбалдиев", "Морозов", "Пак", "Зайцев"};

    private static final Map<String, String[]> EMPLOYERS = Map.ofEntries(
            Map.entry("SCHOOL", new String[]{"Школа-лицей №12", "Гимназия №5", "Школа №77"}),
            Map.entry("TAXI", new String[]{"Таксопарк «Алатау»", "Таксопарк «Тулпар»", "Такси «Сункар»"}),
            Map.entry("IT", new String[]{"ТОО «Кодекс»", "ТОО «Байтерек Софт»", "IT-студия «Пиксель»"}),
            Map.entry("SHOP", new String[]{"Магазин «Алма»", "Супермаркет «Жулдыз»", "ТЦ «Мега»"}),
            Map.entry("CLINIC", new String[]{"Городская больница №7", "Поликлиника №3", "Клиника «Дарын»"}),
            Map.entry("BUILD", new String[]{"ТОО «СтройАльянс»", "ТОО «Арай-Строй»", "ТОО «Монтаж-Алматы»"}),
            Map.entry("OFFICE", new String[]{"ТОО «Горизонт»", "АО «Казторг»", "ТОО «Нур-Групп»"}),
            Map.entry("COURIER", new String[]{"Курьерская служба «Жылдам»", "ТОО «ЭкспрессДос»"}),
            Map.entry("CAFE", new String[]{"Кафе «Достык»", "Ресторан «Самал»", "Кофейня «Зерно»"}),
            Map.entry("FACTORY", new String[]{"Завод «Металлист»", "ТОО «АлматыПромТех»", "Фабрика «Заря»"}),
            Map.entry("SALON", new String[]{"Салон «Шарм»", "Барбершоп «Борода»"}),
            Map.entry("FARM", new String[]{"К/Х «Береке»", "Агрофирма «Колос»"}),
            Map.entry("LAW", new String[]{"Юрфирма «Правовед»", "Коллегия «Закон»"}),
            Map.entry("STUDIO", new String[]{"Студия «Палитра»", "Агентство «Крео»"}),
            Map.entry("SECURITY", new String[]{"ЧОП «Щит»", "ТОО «Страж»"}),
            Map.entry("MEDIA", new String[]{"Газета «Вечерний город»", "Портал «Город-Новости»"}));

    private static final String[] VIP_JOBS = {"Владелец сети магазинов", "Топ-менеджер холдинга", "Девелопер",
            "Владелец логистической компании", "Инвестор", "Основатель IT-компании"};
    private static final String[] VIP_COMPANIES = {"ТОО «Алтын-Холдинг»", "ТОО «Тау-Инвест»", "АО «Сарыарка Групп»",
            "ТОО «Евразия-Девелопмент»"};

    private static final String[] SHOPS = {"Magnum - продукты", "Small - продукты", "Yandex Go", "Wolt доставка",
            "Kaspi Магазин", "Helios АЗС", "Beeline связь", "Europharma", "Technodom", "Dodo Pizza", "Starbucks",
            "Arbuz.kz"};
    private static final String[] CASINO = {"Перевод: 1xBet", "Перевод: Pin-Up Bet", "Casino Vulkan", "Ставки Fonbet",
            "Перевод: Parimatch", "Пополнение Melbet"};

    private final ParamDao params;
    private final RuleBook rules;
    private final Random rnd;

    public ClientGenerator(ParamDao params, RuleBook rules, Random rnd) {
        this.params = params;
        this.rules = rules;
        this.rnd = rnd;
    }

    // ------------------------------------------------------------------ публичное API

    public List<PersonName> randomStopList(int count) {
        List<PersonName> list = new ArrayList<>();
        while (list.size() < count) list.add(randomName(rnd.nextBoolean()));
        return list;
    }

    public Client generate(int day, List<PersonName> stopList) {
        return generate(day, stopList, null);
    }

    /**
     * @param forceBad {@code TRUE} - клиент намеренно нарушает приказ, {@code FALSE} - надёжный, {@code null} - по случаю.
     *                 Нужен обучающему дню: первая заявка надёжная, вторая нет.
     */
    public Client generate(int day, List<PersonName> stopList, Boolean forceBad) {
        LocalDate today = Fmt.dateOfDay(day);
        List<String> stopNames = new ArrayList<>();
        for (PersonName n : stopList) stopNames.add(n.full());
        RuleContext ctx = new RuleContext(day, today, stopNames);

        boolean wantBad = forceBad != null ? forceBad : rnd.nextDouble() < Difficulty.badChance(day);
        boolean vip = rnd.nextDouble() < Difficulty.vipChance(day);

        Draft best = null;
        List<Violation> violations = List.of();
        for (int attempt = 0; attempt < 30; attempt++) {
            Draft d = draft(day, today, stopList, stopNames, vip, wantBad, ctx);
            List<Violation> found = rules.violationsDetailed(d.client, ctx);
            best = d;
            violations = found;
            // в обучающий день берём только «понятные» заявки: платёж явно ниже или явно выше лимита
            if (found.isEmpty() != wantBad && (!Difficulty.isTutorialDay(day) || isClearCut(d.client, wantBad))) break;
        }
        // скрытая правда: нарушения приказов, риск, вероятность возврата (игроку не показывается)
        best.client.setTruth(RiskModel.assess(best.client, violations));
        // запоминаем выданные параметры: ближайшие клиенты их не получат
        if (!vip) params.markUsed("PROFESSION", best.profession.value());
        params.markUsed("STATE", best.state.value());
        params.markUsed("REASON", best.reason.value());
        params.markUsed("LIFE", best.life.value());
        return best.client;
    }

    /** Обучающий день: надёжный клиент - платёж не выше 33% дохода, опасный - не ниже 55% (лимит приказа - 40%). */
    private static boolean isClearCut(Client c, boolean bad) {
        double ratio = c.monthlyPayment() / (double) Math.max(1, c.getMonthlyIncome());
        return bad ? ratio >= Difficulty.TUTORIAL_BAD_MIN_RATIO : ratio <= Difficulty.TUTORIAL_CLEAN_MAX_RATIO;
    }

    // ------------------------------------------------------------------ сборка черновика

    private record Draft(Client client, Param profession, Param state, Param reason, Param life) {}

    private Draft draft(int day, LocalDate today, List<PersonName> stopList, List<String> stopNames,
                        boolean vip, boolean wantBad, RuleContext ctx) {
        Param prof = params.pickFresh("PROFESSION", RECENT_WINDOW, rnd);
        Param state = params.pickFresh("STATE", RECENT_WINDOW, rnd);
        // обучающий день: без «закредитованных» состояний, иначе у надёжной заявки анкета выглядела бы подозрительно
        for (int i = 0; i < 12 && (day == 1 || day == 2 && !wantBad) && (state.tag().equals("DEBT") || state.value().equals("Платит ипотеку")); i++) {
            state = params.pickFresh("STATE", RECENT_WINDOW, rnd);
        }
        Param reason = params.pickFresh("REASON", RECENT_WINDOW, rnd);
        Param life = params.pickFresh("LIFE", RECENT_WINDOW, rnd);

        Client c = new Client();
        c.setVip(vip);
        c.setAvatarSeed(rnd.nextInt(1_000_000));

        // --- личность ---
        boolean female = rnd.nextBoolean();
        PersonName name = chooseName(female, stopList, stopNames, day);
        c.setFemale(name.female());
        c.setFullName(name.full());
        int age = vip ? 38 + rnd.nextInt(24) : 22 + rnd.nextInt(43);
        setAge(c, age, today);
        c.setProfession(vip ? VIP_JOBS[rnd.nextInt(VIP_JOBS.length)] : prof.value());
        c.setFinancialState(vip ? "Крупный клиент банка" : state.value());
        c.setReason(reason.value());
        c.setLifeSituation(life.value());

        // --- доход ---
        long income;
        if (vip) {
            income = round(3_000_000 + rnd.nextInt(5_000_000), 50_000);
            c.setEmployer(VIP_COMPANIES[rnd.nextInt(VIP_COMPANIES.length)]);
        } else {
            double base = prof.num1() + (prof.num2() - prof.num1()) * rnd.nextDouble();
            income = round((long) (base * state.num1()), 5_000);
            String[] list = EMPLOYERS.getOrDefault(prof.tag(), new String[]{"ТОО «Алматы-Сервис»"});
            c.setEmployer(list[rnd.nextInt(list.length)]);
        }
        c.setMonthlyIncome(income);
        // существующий кредит: у «закредитованных» клиентов в выписке каждый месяц виден платёж по нему
        boolean indebted = day == 2 ? wantBad : !vip && state.tag().equals("DEBT");
        c.setExistingDebtPayment(indebted ? round((long) (income * (0.15 + 0.15 * rnd.nextDouble())), 1_000) : 0);

        // --- продукт: сумма и срок подбираются так, чтобы по умолчанию клиент был «чистым» ---
        ProductType product = vip ? ProductType.CREDIT : ProductType.valueOf(reason.tag());
        c.setProduct(product);
        long price = vip ? round(10_000_000 + rnd.nextInt(30_000_000), 500_000)
                : round((long) (reason.num1() + (reason.num2() - reason.num1()) * rnd.nextDouble()), 5_000);
        fitCleanProduct(c, price, income);

        // --- документы по умолчанию без ошибок ---
        c.setCertIncome(round(income, 1_000));
        c.setCertEmployer(c.getEmployer());
        c.setIdName(c.getFullName());
        c.setIdBirthDate(c.getBirthDate());
        c.setIdNumber(String.format("%09d", 100_000_000 + rnd.nextInt(899_999_999)));
        c.setIdExpiry(today.plusMonths(8 + rnd.nextInt(90)));

        int overdue = (state.tag().equals("DEBT") ? rnd.nextDouble() < 0.5 : rnd.nextDouble() < 0.15) ? 1 : 0;
        c.setOverdueCount(overdue);
        c.setCasinoCount(0);

        // --- намеренное нарушение одного из действующих приказов ---
        if (wantBad) {
            List<Rule> active = rules.active(day);
            // Часть нарушений возникает из сочетаний суммы, срока, платежей и расходов.
            int id = active.get(rnd.nextInt(active.size())).id();
            if (day >= 3 && rnd.nextDouble() < (day == 3 ? .65 : .24)) id = 10;
            inject(c, id, today, stopList);
        }

        if (day == 2) {
            c.setOverdueCount(wantBad ? 3 : 0);
            c.setExistingDebtPayment(wantBad ? round((long)(income * .4), 100) : 0);
        }
        buildStatement(c, life, state, vip, day);
        return new Draft(c, prof, state, reason, life);
    }

    private PersonName chooseName(boolean female, List<PersonName> stopList, List<String> stopNames, int day) {
        if (!stopList.isEmpty() && rnd.nextDouble() < Difficulty.decoyChance(day)) {
            // двойник: фамилия как в стоп-листе, но имя другое
            PersonName src = stopList.get(rnd.nextInt(stopList.size()));
            String first = pickFirst(src.female(), src.first());
            return new PersonName(src.last(), first, src.female());
        }
        for (int i = 0; i < 20; i++) {
            PersonName n = randomName(female);
            if (!stopNames.contains(n.full())) return n;
        }
        return randomName(female);
    }

    private PersonName randomName(boolean female) {
        String last = LAST[rnd.nextInt(LAST.length)];
        if (female && (last.endsWith("ов") || last.endsWith("ев") || last.endsWith("ин"))) last += "а";
        return new PersonName(last, pickFirst(female, null), female);
    }

    private String pickFirst(boolean female, String except) {
        String[] pool = female ? FEMALE : MALE;
        String s;
        do {
            s = pool[rnd.nextInt(pool.length)];
        } while (s.equals(except));
        return s;
    }

    private void setAge(Client c, int age, LocalDate today) {
        c.setAge(age);
        LocalDate birth = LocalDate.of(today.getYear() - age, 1 + rnd.nextInt(12), 1 + rnd.nextInt(28));
        if (birth.plusYears(age).isAfter(today)) birth = birth.minusYears(1);
        c.setBirthDate(Fmt.ddmmyyyy(birth));
    }

    /**
     * Подбирает срок и сумму так, чтобы новый платёж был не выше ~32% дохода, а вместе с уже существующим
     * кредитом общая нагрузка не превышала 45% дохода.
     */
    private void fitCleanProduct(Client c, long price, long income) {
        ProductType p = c.getProduct();
        int[] terms = p == ProductType.CREDIT ? new int[]{12, 24, 36, 48, 60} : new int[]{3, 6, 9, 12};
        int term = terms[rnd.nextInt(terms.length)];
        double maxPay = Math.min(income * 0.32, income * 0.45 - c.getExistingDebtPayment());
        long maxAmount = (long) (maxPay * term / p.factor(term));
        // если не влезает — пробуем срок подлиннее
        for (int i = terms.length - 1; i >= 0 && Math.min(price, maxAmount) < 30_000; i--) {
            term = terms[i];
            maxAmount = (long) (maxPay * term / p.factor(term));
        }
        long amount = Math.max(30_000, round(Math.min(price, maxAmount), 5_000));
        c.setAmount(amount);
        c.setTermMonths(term);
    }

    // ------------------------------------------------------------------ нарушения

    private void inject(Client c, int ruleId, LocalDate today, List<PersonName> stopList) {
        long income = c.getMonthlyIncome();
        ProductType p = c.getProduct();
        switch (ruleId) {
            case 1 -> {
                // слишком большой платёж
                double ratio = 0.5 + rnd.nextDouble() * 0.45;
                int minTerm = p == ProductType.CREDIT ? 12 : 3;
                int term = (int) Math.ceil(c.getAmount() * p.factor(minTerm) / (ratio * income));
                term = Math.max(minTerm, Math.min(term, p.maxTerm()));
                c.setTermMonths(term);
                if (c.monthlyPayment() < income * 0.45) {
                    long amount = (long) Math.ceil(ratio * income * term / p.factor(term) / 5_000) * 5_000;
                    c.setAmount(amount);
                }
            }
            case 2 -> c.setOverdueCount(3 + rnd.nextInt(3));
            case 3 -> c.setCasinoCount(2 + rnd.nextInt(3));
            case 4 -> c.setCertIncome(round((long) (income * (1.45 + rnd.nextDouble() * 0.9)), 1_000));
            case 5 -> {
                switch (rnd.nextInt(3)) {
                    case 0 -> c.setIdExpiry(today.minusDays(20 + rnd.nextInt(500)));
                    case 1 -> c.setIdName(alter(c));
                    default -> {
                        String[] parts = c.getBirthDate().split("\\.");
                        int year = Integer.parseInt(parts[2]) + (rnd.nextBoolean() ? 1 : -1) * (1 + rnd.nextInt(3));
                        c.setIdBirthDate(parts[0] + "." + parts[1] + "." + year);
                    }
                }
            }
            case 6 -> {
                if (!stopList.isEmpty()) {
                    PersonName n = stopList.get(rnd.nextInt(stopList.size()));
                    c.setFullName(n.full());
                    c.setFemale(n.female());
                    c.setIdName(n.full());
                }
            }
            case 7 -> {
                c.setProduct(ProductType.CREDIT);
                c.setAmount(round(2_100_000 + rnd.nextInt(2_400_000), 5_000));
                c.setTermMonths(48 + 12 * rnd.nextInt(2));
                c.setOverdueCount(1 + rnd.nextInt(2));
            }
            case 8 -> {
                if (p == ProductType.INSTALLMENT) {
                    c.setTermMonths(rnd.nextBoolean() ? 18 : 24);
                } else {
                    c.setTermMonths(rnd.nextBoolean() ? 72 : 84);
                }
            }
            case 9 -> {
                int age = rnd.nextBoolean() ? 18 + rnd.nextInt(3) : 66 + rnd.nextInt(9);
                setAge(c, age, today);
                c.setIdBirthDate(c.getBirthDate());
            }
            case 10 -> c.inspection().forge(Field.values()[rnd.nextInt(Field.values().length)]);
            case 11 -> c.setExistingDebtPayment(round((long)(income * .46), 100));
            case 14 -> c.setCertEmployer("ТОО «Меридиан»");
            case 17, 29 -> c.setOverdueCount(2);
            case 18, 24 -> {
                c.setExistingDebtPayment(round(income / 5, 100));
                c.setOverdueCount(1);
            }
            case 21 -> c.setIdExpiry(today.plusMonths(1));
            case 26 -> c.setIdExpiry(today.plusMonths(7));
            default -> { }
        }
    }

    /** То же ФИО, но с другим именем: так выглядит ошибка в удостоверении. */
    private String alter(Client c) {
        String[] parts = c.getFullName().split(" ");
        String first = pickFirst(c.isFemale(), parts[1]);
        return parts[0] + " " + first;
    }

    // ------------------------------------------------------------------ выписка

    private record Raw(int month, int day, String text, long amount, TxKind kind) {}

    private void buildStatement(Client c, Param life, Param state, boolean vip, int day) {
        long income = c.getMonthlyIncome();
        List<Raw> raws = new ArrayList<>();
        int[] months = {6, 7, 8, 9, 10, 11};

        boolean irregular = day >= 3 && rnd.nextDouble() < .18;
        boolean gap = day >= 7 && rnd.nextDouble() < .04;
        for (int m : months) {
            long salary = round((long) (income * (0.98 + rnd.nextDouble() * 0.04)), 100);
            if (irregular) salary = round((long)(income * (m % 2 == 0 ? .8 : 1.2)), 100);
            if (gap && m == 7) salary = 0;
            if (gap && m == 8) salary += round((long)(income * (irregular ? 1.2 : 1)), 100);
            String desc = vip ? "Дивиденды " + Fmt.shorten(c.getEmployer(), 12) : "Зарплата " + Fmt.shorten(c.getEmployer(), 12);
            if (salary > 0) raws.add(new Raw(m, 3 + rnd.nextInt(5), desc, salary, TxKind.SALARY));
            raws.add(fixedExpense(m, life.tag(), income));
            if (c.getExistingDebtPayment() > 0) {
                raws.add(new Raw(m, 14, "Платёж по кредиту (другой банк)", -c.getExistingDebtPayment(), TxKind.EXPENSE));
            }
            int n = day == 2 ? 3 : 3 + rnd.nextInt(3);
            for (int i = 0; i < n; i++) {
                long amt = round((long) (income * (0.02 + rnd.nextDouble() * 0.06)), 100);
                raws.add(new Raw(m, 9 + rnd.nextInt(20), SHOPS[rnd.nextInt(SHOPS.length)], -amt, TxKind.EXPENSE));
            }
        }
        for (int i = 0; i < c.getOverdueCount(); i++) {
            raws.add(new Raw(months[rnd.nextInt(months.length)], 10 + rnd.nextInt(18), "Штраф: просрочка платежа",
                    -round(5_000 + rnd.nextInt(20_000), 100), TxKind.PENALTY));
        }
        for (int i = 0; i < c.getCasinoCount(); i++) {
            raws.add(new Raw(months[rnd.nextInt(months.length)], 10 + rnd.nextInt(18), CASINO[rnd.nextInt(CASINO.length)],
                    -round((long) (income * (0.1 + rnd.nextDouble() * 0.3)), 1_000), TxKind.SUSPICIOUS));
        }
        raws.sort(Comparator.comparingInt(Raw::month).thenComparingInt(Raw::day));

        long running = Math.max(20_000, round((long) (income * state.num2() * (0.3 + 0.9 * rnd.nextDouble())), 1_000));
        if (vip || day == 2) running = income * 2;
        if (day >= 21 && vip && rnd.nextBoolean()) {
            long reserve = Math.round(c.monthlyPayment() * 1.5);
            long available = running + raws.stream().mapToLong(Raw::amount).sum();
            if (available > reserve) raws.add(new Raw(11, 29, "Перевод в филиал", reserve - available, TxKind.EXPENSE));
        }
        if (day >= 13 && rnd.nextDouble() < .15) {
            long available = running + raws.stream().mapToLong(Raw::amount).sum();
            if (available > 0) raws.add(new Raw(11, 30, "Перевод на другой счёт", -available, TxKind.EXPENSE));
        }
        c.getStatement().clear();
        for (Raw r : raws) {
            long amt = r.amount();
            if (r.day() == 30) amt = -running;
            if (running + amt < 0) {
                // на счёте не хватает денег: трата урезается, но строку с нарушением сохраняем
                amt = r.kind() == TxKind.EXPENSE ? -Math.max(0, running / 2 / 100 * 100) : -Math.max(0, running);
                if (amt == 0) continue;
            }
            if (amt == 0) continue;
            running += amt;
            c.getStatement().add(new Transaction(String.format("%02d.%02d", r.day(), r.month()), r.text(), amt, running, r.kind()));
        }
        c.setBalance(running);
    }

    private Raw fixedExpense(int month, String tag, long income) {
        return switch (tag) {
            case "RENT" -> new Raw(month, 8, "Аренда жилья", -round((long) (income * (0.2 + rnd.nextDouble() * 0.1)), 1_000), TxKind.EXPENSE);
            case "KIDS" -> new Raw(month, 8, "Детсад / школа", -round((long) (income * (0.1 + rnd.nextDouble() * 0.06)), 1_000), TxKind.EXPENSE);
            case "MEDICAL" -> new Raw(month, 8, "Аптека / клиника", -round((long) (income * (0.06 + rnd.nextDouble() * 0.06)), 1_000), TxKind.EXPENSE);
            case "UTIL" -> new Raw(month, 8, "Коммунальные", -round(30_000 + rnd.nextInt(25_000), 1_000), TxKind.EXPENSE);
            default -> new Raw(month, 8, "Подписки и связь", -round(8_000 + rnd.nextInt(12_000), 1_000), TxKind.EXPENSE);
        };
    }

    private static long round(long v, long step) {
        return Math.round(v / (double) step) * step;
    }
}
