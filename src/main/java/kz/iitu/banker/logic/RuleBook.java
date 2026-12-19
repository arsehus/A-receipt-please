package kz.iitu.banker.logic;

import kz.iitu.banker.model.Client;

import java.util.ArrayList;
import java.util.List;

/**
 * Свод приказов. Как в Papers, Please: каждые несколько дней добавляется новое правило
 * (и вместе с ним — новый документ), поэтому проверять клиента становится всё сложнее.
 */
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
                "Ежемесячный платёж не должен превышать 40% среднего дохода по выписке.",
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
