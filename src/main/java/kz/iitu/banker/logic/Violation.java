package kz.iitu.banker.logic;

/** Нарушение приказа: номер приказа и причина. */
public record Violation(int ruleId, String reason) {}
