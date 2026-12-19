package kz.iitu.banker.logic;

/** Итоги рабочего дня для окна «День завершён». {@code unfinished} - заявка, оставшаяся без решения к концу смены (0 или 1). */
public record DaySummary(int day, int served, int approved, int denied, int correct, int repaid, int defaulted,
                         int unfinished, int repChange, int reputation, long capital) {}
