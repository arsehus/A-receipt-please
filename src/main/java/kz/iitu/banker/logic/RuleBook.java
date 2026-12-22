package kz.iitu.banker.logic;

import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.ProductType;
import kz.iitu.banker.model.TxKind;

import java.util.ArrayList;
import java.util.List;

/** Каждый день открывается один новый приказ. Номера прежних приказов сохранены для архива. */
public final class RuleBook {
    public static final double MAX_PAYMENT_RATIO = 0.40;
    public static final int MAX_PENALTIES = 2;
    public static final double CERT_TOLERANCE = 0.15;
    public static final long BIG_LOAN = 2_000_000;
    public static final int MIN_AGE = 21;
    public static final int MAX_AGE = 65;

    private final List<Rule> rules = new ArrayList<>();

    public RuleBook() {
        rules.add(new Rule(1, 1, "Платёж",
                "Ежемесячный платёж не должен превышать 40% дохода клиента.",
                (c, ctx) -> {
                    long avg = c.avgMonthlyIncome();
                    long pay = c.monthlyPayment();
                    if (avg <= 0 || pay > avg * MAX_PAYMENT_RATIO) {
                        return "платёж " + Math.round(pay * 100.0 / Math.max(avg, 1)) + "% дохода при лимите 40%";
                    }
                    return null;
                }));
        rules.add(new Rule(2, 2, "Просрочки",
                "Больше двух штрафов за просрочку в выписке за полгода — отказ.",
                (c, ctx) -> c.penaltyCount() > MAX_PENALTIES
                        ? "в выписке " + c.penaltyCount() + " штрафов за просрочку" : null));
        rules.add(new Rule(3, 4, "Казино",
                "Переводы на казино и букмекеров в выписке — отказ.",
                (c, ctx) -> c.suspiciousCount() > 0 ? "в выписке переводы на казино/ставки" : null));
        rules.add(new Rule(4, 6, "Справка о доходе",
                "Доход в справке должен совпадать с выпиской (допуск 15%).",
                (c, ctx) -> {
                    long avg = c.avgMonthlyIncome();
                    if (avg <= 0) return "нет зарплатных поступлений";
                    double ratio = c.getCertIncome() / (double) avg;
                    if (ratio > 1 + CERT_TOLERANCE || ratio < 1 - CERT_TOLERANCE) {
                        return "в справке доход " + Fmt.money(c.getCertIncome()) + ", в выписке около " + Fmt.money(avg);
                    }
                    return null;
                }));
        rules.add(new Rule(5, 9, "Удостоверение",
                "Удостоверение не должно быть просрочено; ФИО и дата рождения - как в заявке.",
                (c, ctx) -> {
                    if (c.getIdExpiry().isBefore(ctx.today())) return "удостоверение просрочено";
                    if (!c.getIdName().equals(c.getFullName())) return "ФИО в удостоверении не совпадает с заявкой";
                    if (!c.getIdBirthDate().equals(c.getBirthDate())) return "дата рождения в удостоверении не совпадает";
                    return null;
                }));
        rules.add(new Rule(6, 12, "Стоп-лист",
                "Клиентов из стоп-листа не обслуживать. Список обновляется каждый день.",
                (c, ctx) -> ctx.stopList().contains(c.getFullName()) ? "клиент из стоп-листа" : null));
        rules.add(new Rule(7, 16, "Крупная сумма",
                "Сумма свыше 2 000 000 ₸ - только если в выписке нет ни одной просрочки.",
                (c, ctx) -> c.getAmount() > BIG_LOAN && c.penaltyCount() > 0
                        ? "крупная сумма при наличии просрочек" : null));
        rules.add(new Rule(8, 20, "Сроки",
                "Рассрочка - не более 12 месяцев, кредит - не более 60.",
                (c, ctx) -> c.getTermMonths() > c.getProduct().maxTerm()
                        ? "срок " + c.getTermMonths() + " мес. больше допустимых " + c.getProduct().maxTerm() : null));
        rules.add(new Rule(9, 24, "Возраст",
                "Клиент должен быть в возрасте от 21 до 65 лет.",
                (c, ctx) -> c.getAge() < MIN_AGE || c.getAge() > MAX_AGE ? "возраст " + c.getAge() + " лет" : null));
        rules.add(new Rule(10, 3, "Подлинность",
                "Сверяйте выписку лупой. Любое расхождение с реестром — отказ.",
                (c, ctx) -> c.inspection().forgery() != null ? "Подлинность" : null));
        rules.add(new Rule(11, 5, "Долги",
                "Все платежи по кредитам вместе с новым — до 50% среднего дохода.",
                (c, ctx) -> c.getExistingDebtPayment() + c.monthlyPayment() > c.avgMonthlyIncome() * .5 ? "Долги" : null));
        rules.add(new Rule(12, 7, "Стаж поступлений",
                "Нет зарплаты или дивидендов хотя бы в одном месяце — отказ.",
                (c, ctx) -> StatementReport.of(c).months().stream().anyMatch(m -> m.in() == 0) ? "Стаж поступлений" : null));
        rules.add(new Rule(13, 8, "Остаток",
                "После расходов и нового платежа средний остаток не может быть отрицательным.",
                (c, ctx) -> StatementReport.of(c).free() < 0 ? "Остаток" : null));
        rules.add(new Rule(14, 10, "Работодатель",
                "Место работы в справке и анкете должно совпадать.",
                (c, ctx) -> !c.getEmployer().equals(c.getCertEmployer()) ? "Работодатель" : null));
        rules.add(new Rule(15, 11, "Короткий срок",
                "На срок до 6 месяцев платёж не выше 30% среднего дохода.",
                (c, ctx) -> c.getTermMonths() <= 6 && c.monthlyPayment() > .30 * c.avgMonthlyIncome() ? "Короткий срок" : null));
        rules.add(new Rule(16, 13, "Резерв",
                "На счёте должно остаться не меньше одного нового платежа.",
                (c, ctx) -> c.getBalance() < c.monthlyPayment() ? "Резерв" : null));
        rules.add(new Rule(17, 14, "Штрафы осенью",
                "Два штрафа или больше за сентябрь–ноябрь — отказ.",
                (c, ctx) -> c.getStatement().stream().filter(t -> t.kind() == TxKind.PENALTY && t.date().substring(3).compareTo("09") >= 0).count() >= 2 ? "Штрафы осенью" : null));
        rules.add(new Rule(18, 15, "Рассрочка",
                "Рассрочка только без действующего кредита.",
                (c, ctx) -> c.getProduct() == ProductType.INSTALLMENT && c.getExistingDebtPayment() > 0 ? "Рассрочка" : null));
        rules.add(new Rule(19, 17, "Длинный кредит",
                "При сроке свыше 36 месяцев нужен стабильный доход по анализу.",
                (c, ctx) -> c.getTermMonths() > 36 && !StatementReport.of(c).regular() ? "Длинный кредит" : null));
        rules.add(new Rule(20, 18, "Размер кредита",
                "Сумма не должна превышать 9 среднемесячных доходов.",
                (c, ctx) -> c.getAmount() > 9 * c.avgMonthlyIncome() ? "Размер кредита" : null));
        rules.add(new Rule(21, 19, "Документ",
                "Если удостоверение истекает в ближайшие 3 месяца — отказ.",
                (c, ctx) -> c.getIdExpiry().isBefore(ctx.today().plusMonths(3)) ? "Документ" : null));
        rules.add(new Rule(22, 21, "VIP",
                "Для VIP требуется резерв на счёте от трёх новых платежей.",
                (c, ctx) -> c.isVip() && c.getBalance() < 3 * c.monthlyPayment() ? "VIP" : null));
        rules.add(new Rule(23, 22, "Обязательные траты",
                "Обязательные расходы без долгов — до 25% среднего дохода.",
                (c, ctx) -> StatementReport.of(c).fixed() > .25 * c.avgMonthlyIncome() ? "Обязательные траты" : null));
        rules.add(new Rule(24, 23, "Повторный долг",
                "При действующем кредите даже один штраф — отказ.",
                (c, ctx) -> c.getExistingDebtPayment() > 0 && c.penaltyCount() > 0 ? "Повторный долг" : null));
        rules.add(new Rule(25, 25, "Ноябрь",
                "Расходы ноября выше поступлений ноября — отказ.",
                (c, ctx) -> deficitInNovember(c) ? "Ноябрь" : null));
        rules.add(new Rule(26, 26, "Срок действия",
                "На срок свыше 24 месяцев нужен документ, действующий ещё минимум год.",
                (c, ctx) -> c.getTermMonths() > 24 && c.getIdExpiry().isBefore(ctx.today().plusYears(1)) ? "Срок действия" : null));
        rules.add(new Rule(27, 27, "Первый взнос",
                "Для рассрочки на счёте нужно от 25% суммы покупки.",
                (c, ctx) -> c.getProduct() == ProductType.INSTALLMENT && c.getBalance() < c.getAmount() * .25 ? "Первый взнос" : null));
        rules.add(new Rule(28, 28, "Нерегулярный доход",
                "При нестабильном доходе новый платёж — до 20% среднего дохода.",
                (c, ctx) -> !StatementReport.of(c).regular() && c.monthlyPayment() > .2 * c.avgMonthlyIncome() ? "Нерегулярный доход" : null));
        rules.add(new Rule(29, 29, "Лимит по штрафам",
                "При двух штрафах сумма не выше одного среднего дохода.",
                (c, ctx) -> c.penaltyCount() >= 2 && c.getAmount() > c.avgMonthlyIncome() ? "Лимит по штрафам" : null));
        rules.add(new Rule(30, 30, "Запас прочности",
                "По анализу должно оставаться хотя бы 5% дохода после нового платежа.",
                (c, ctx) -> StatementReport.of(c).free() < c.avgMonthlyIncome() * .05 ? "Запас прочности" : null));
        rules.sort(java.util.Comparator.comparingInt(Rule::unlockDay));
    }

    private static boolean deficitInNovember(Client c) {
        StatementReport.Month m = StatementReport.of(c).months().get(5);
        return m.out() > m.in();
    }

    public List<Rule> all() {
        return rules;
    }

    public List<Rule> active(int day) {
        List<Rule> list = new ArrayList<>();
        for (Rule r : rules) if (r.unlockDay() <= day) list.add(r);
        return list;
    }

    public List<Rule> unlockedOn(int day) {
        List<Rule> list = new ArrayList<>();
        for (Rule r : rules) if (r.unlockDay() == day) list.add(r);
        return list;
    }

    /** Причины, по которым клиенту следовало бы отказать (только по действующим приказам). */
    public List<String> violations(Client client, RuleContext ctx) {
        List<String> list = new ArrayList<>();
        for (Violation v : violationsDetailed(client, ctx)) list.add(v.reason());
        return list;
    }

    /** То же, но с номерами нарушенных приказов (нужны для модели риска и архива). */
    public List<Violation> violationsDetailed(Client client, RuleContext ctx) {
        List<Violation> list = new ArrayList<>();
        for (Rule r : active(ctx.day())) {
            String v = r.violation(client, ctx);
            if (v != null) list.add(new Violation(r.id(), v));
        }
        return list;
    }
}
