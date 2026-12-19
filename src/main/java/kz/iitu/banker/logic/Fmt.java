package kz.iitu.banker.logic;

import java.time.LocalDate;

/** Небольшие помощники для форматирования денег, времени и дат. */
public final class Fmt {
    public static final LocalDate GAME_START = LocalDate.of(2026, 12, 1);

    private Fmt() {}

    public static String group(long v) {
        String s = Long.toString(Math.abs(v));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) b.append(' ');
            b.append(s.charAt(i));
        }
        return (v < 0 ? "-" : "") + b;
    }

    public static String money(long v) {
        return group(v) + " ₸";
    }

    /** Короткая запись для маленьких карточек: 450к, 1.2М. */
    public static String shortMoney(long v) {
        if (v >= 1_000_000) {
            double m = v / 1_000_000.0;
            return (m == Math.floor(m) ? String.valueOf((long) m) : String.format("%.1f", m).replace(',', '.')) + "М";
        }
        return (v / 1000) + "к";
    }

    /** Игровое время: смена начинается в 09:00, дальше идут игровые минуты (см. GameConfig.WORK_DAY_MINUTES). */
    public static String clock(int minute) {
        return String.format("%02d:%02d", 9 + minute / 60, minute % 60);
    }

    public static LocalDate dateOfDay(int day) {
        return GAME_START.plusDays(day - 1L);
    }

    public static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    public static String ddmmyyyy(LocalDate d) {
        return String.format("%02d.%02d.%04d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }
}
