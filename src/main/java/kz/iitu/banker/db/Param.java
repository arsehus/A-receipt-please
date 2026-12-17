package kz.iitu.banker.db;

/** Одна строка справочника параметров клиента. */
public record Param(String category, String value, double num1, double num2, String tag) {}
