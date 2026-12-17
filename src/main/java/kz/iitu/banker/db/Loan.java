package kz.iitu.banker.db;

/** Выданный кредит, исход которого (вернул / не вернул) определяется заранее, но объявляется позже. */
public record Loan(long id, String clientName, boolean vip, long amount, int dayIssued, long dueTick,
                   boolean willRepay, String note) {}
