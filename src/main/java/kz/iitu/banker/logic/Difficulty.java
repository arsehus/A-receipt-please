package kz.iitu.banker.logic;

/** Кривые сложности: чем дальше день, тем быстрее идут клиенты и тем чаще среди них нарушители. */
public final class Difficulty {
    private Difficulty() {}

    /** Среднее число секунд между клиентами (день 1 ~ 75 с, день 30 ~ 38 с). */
    public static int spawnInterval(int day) {
        return (int) Math.round(75 - (day - 1) * 1.28);
    }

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
