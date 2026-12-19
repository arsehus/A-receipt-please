package kz.iitu.banker.logic;

/**
 * Централизованные настройки времени и ритма игры. Менять числа нужно только здесь.
 * <p>
 * Игровой день: 09:00-19:00 = {@link #WORK_DAY_MINUTES} игровых минут. Один тик часов равен одной игровой минуте,
 * поэтому длительность реального дня целиком определяется {@link #TICK_MILLIS}.
 */
public final class GameConfig {
    private GameConfig() {}

    public static final int TOTAL_DAYS = 30;

    /** Допустимый диапазон длины рабочего дня в реальных секундах (5-8 минут по ТЗ). */
    public static final int MIN_DAY_SECONDS = 300;
    public static final int MAX_DAY_SECONDS = 480;
    public static final int DEFAULT_DAY_SECONDS = 360;

    /** Длина дня в реальных секундах: 6 минут по умолчанию; можно переопределить -Dreceipt.daySeconds=... (в пределах 300-480). */
    public static final int DAY_SECONDS = clamp(Integer.getInteger("receipt.daySeconds", DEFAULT_DAY_SECONDS),
            MIN_DAY_SECONDS, MAX_DAY_SECONDS);

    /** Рабочий день в игровых минутах (10 часов). */
    public static final int WORK_DAY_MINUTES = 600;

    /** Сколько миллисекунд длится одна игровая минута. */
    public static final int TICK_MILLIS = DAY_SECONDS * 1000 / WORK_DAY_MINUTES;

    /** Короткая пауза между решением и следующей заявкой: время анимации штампа. Это не очередь и не ожидание клиента. */
    public static final int DECISION_PAUSE_MS = 450;

    /** Сколько раз повторить генерацию клиента при ошибке БД, прежде чем сообщить пользователю. */
    public static final int GENERATION_RETRIES = 2;

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
