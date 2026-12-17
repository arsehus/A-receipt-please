package kz.iitu.banker.logic;

import java.time.LocalDate;
import java.util.List;

/** Всё, что нужно правилу для проверки клиента: текущий день, дата и стоп-лист. */
public record RuleContext(int day, LocalDate today, List<String> stopList) {}
