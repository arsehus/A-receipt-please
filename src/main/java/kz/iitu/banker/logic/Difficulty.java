package kz.iitu.banker.logic;

/** Кривые сложности: чем дальше день, тем чаще среди клиентов нарушители и сложнее документы. Темп заявок от дня не зависит. */
public final class Difficulty {
    private Difficulty() {}

    /** Вероятность того, что клиент нарушает хотя бы один приказ. */
    public static double badChance(int day) {
        return 0.35 + 0.25 * (day - 1) / 29.0;
    }

    /** Вероятность прихода VIP-клиента (с третьего дня). */
    public static double vipChance(int day) {
        return day >= 3 ? 0.08 : 0.0;
    }

    /** Подсказки в выписке (средний доход, число штрафов) пропадают на поздних днях. */
    public static boolean statementSummary(int day) {
        return day <= 11;
    }

    /** Обучающий день: самые понятные заявки, решение видно из анкеты без выписки. */
    public static boolean isTutorialDay(int day) {
        return day == 1;
    }

    /** Пока выписка закрыта (до её открытия), доход клиента указан в анкете со слов клиента. */
    public static boolean declaredIncomeShown(int day) {
        return day < kz.iitu.banker.model.DocumentKind.STATEMENT.unlockDay();
    }

    /** Граница «понятной» заявки обучающего дня: надёжная - платёж до 33% дохода, опасная - от 55% (лимит приказа №1 - 40%). */
    public static final double TUTORIAL_CLEAN_MAX_RATIO = 0.33;
    public static final double TUTORIAL_BAD_MIN_RATIO = 0.55;

    /** Вероятность «двойников» стоп-листа (одинаковая фамилия, другое имя). */
    public static double decoyChance(int day) {
        return day >= 20 ? 0.18 : 0.0;
    }
}
