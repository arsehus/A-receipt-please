package kz.iitu.banker.model;

/** Одна строка банковской выписки. */
public record Transaction(String date, String description, long amount, long balanceAfter, TxKind kind) {}
