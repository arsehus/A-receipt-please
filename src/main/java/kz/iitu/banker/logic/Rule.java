package kz.iitu.banker.logic;

import kz.iitu.banker.model.Client;

/** Один приказ руководства. Проверка возвращает причину нарушения или null, если всё в порядке. */
public final class Rule {
    @FunctionalInterface
    public interface Check {
        String test(Client client, RuleContext ctx);
    }

    private final int id;
    private final int unlockDay;
    private final String title;
    private final String description;
    private final Check check;

    public Rule(int id, int unlockDay, String title, String description, Check check) {
        this.id = id;
        this.unlockDay = unlockDay;
        this.title = title;
        this.description = description;
        this.check = check;
    }

    public int id() { return id; }
    public int unlockDay() { return unlockDay; }
    public String title() { return title; }
    public String description() { return description; }

    public String violation(Client client, RuleContext ctx) {
        return check.test(client, ctx);
    }
}
