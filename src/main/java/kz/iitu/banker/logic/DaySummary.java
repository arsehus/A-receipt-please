package kz.iitu.banker.logic;

/**
 * Итоги рабочего дня для окна «День завершён». {@code unfinished} - заявка, оставшаяся без решения к концу смены (0 или 1).
 * {@code dangerApproved} - одобрены опасные заявки, {@code goodDenied} - отказано надёжным клиентам (две виды ошибок).
 */
public record DaySummary(int day, int served, int approved, int denied, int correct, int repaid, int defaulted,
                         int unfinished, int repChange, int reputation, long capital, int dangerApproved, int goodDenied) {}
