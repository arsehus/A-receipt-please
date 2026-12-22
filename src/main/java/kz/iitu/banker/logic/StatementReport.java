package kz.iitu.banker.logic;

import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.Transaction;
import kz.iitu.banker.model.TxKind;
import java.util.ArrayList;
import java.util.List;

/** Видимая аналитика за июнь–ноябрь. Не читает скрытое решение, подлинность или исход кредита. */
public record StatementReport(List<Month> months, long totalIncome, long average, long expenses,
                              long fixed, long debt, long free, double pti, boolean regular, int chance) {
    public record Month(int number, long in, long out, long balance) {}

    public static StatementReport of(Client c) {
        List<Month> months = new ArrayList<>();
        long total = 0, spent = 0, fixed = 0, debt = 0, balance = 0;
        long min = Long.MAX_VALUE, max = 0;
        for (int m = 6; m <= 11; m++) {
            long in = 0, out = 0;
            for (Transaction t : c.getStatement()) {
                if (t.date() == null || !t.date().endsWith(m < 10 ? ".0" + m : "." + m)) continue;
                if (t.amount() > 0 && t.kind() == TxKind.SALARY) in += t.amount();
                if (t.amount() < 0) {
                    out -= t.amount();
                    if (t.kind() == TxKind.EXPENSE && t.date().startsWith("08.")) fixed -= t.amount();
                    if (t.description().startsWith("Платёж по кредиту")) debt -= t.amount();
                }
                balance = t.balanceAfter();
            }
            min = Math.min(min, in);
            max = Math.max(max, in);
            total += in;
            spent += out;
            months.add(new Month(m, in, out, balance));
        }
        long avg = total / 6, pay = c.monthlyPayment(), free = avg - spent / 6 - pay;
        boolean regular = min > 0 && min >= max * .85;
        double pti = avg <= 0 ? 0 : (debt / 6.0 + pay) / avg;
        double score = 97 - (regular ? 0 : 18) - 50 * pti - 9 * c.penaltyCount()
                - (free < 0 ? 25 : free < avg * .1 ? 10 : 0);
        int chance = avg <= 0 ? 0 : (int)Math.round(Math.max(1, Math.min(98, score)));
        return new StatementReport(List.copyOf(months), total, avg, spent / 6, fixed / 6, debt / 6,
                free, pti, regular, chance);
    }
}
