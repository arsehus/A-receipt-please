package kz.iitu.banker.logic;

import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.Inspection.Field;

/** Одна и та же печатная строка используется в документе и в лупе. */
public record StatementFields(Client client, int day) {
    public String printed(Field field) { return value(field, client.inspection().forgery() == field); }
    public String registry(Field field) { return value(field, false); }

    private String value(Field field, boolean altered) {
        long diff = altered ? 35000 : 0;
        return switch (field) {
            case OWNER -> client.getFullName() + (altered ? "а" : "");
            case ACCOUNT -> "KZ" + String.format("%016d", Math.abs(client.getAvatarSeed() * 7919L + client.getId() * 31L) + (altered ? 1 : 0));
            case DATE -> Fmt.ddmmyyyy(Fmt.dateOfDay(day).plusDays(altered ? 7 : 0));
            case INCOME -> Fmt.money(client.avgMonthlyIncome() + diff);
            case TOTAL -> Fmt.money(StatementReport.of(client).totalIncome() + diff);
            case BALANCE -> Fmt.money(client.getBalance() + diff);
        };
    }
}
