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

    /** Вероятность «двойников» стоп-листа (одинаковая фамилия, другое имя). */
    public static double decoyChance(int day) {
        return day >= 20 ? 0.18 : 0.0;
    }
}
