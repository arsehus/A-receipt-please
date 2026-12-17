package kz.iitu.banker.logic;

/** Итоги рабочего дня для окна «День завершён». */
public record DaySummary(int day, int served, int approved, int denied, int correct, int repaid, int defaulted,
                         int notServed, int repChange, int reputation, long capital) {}
