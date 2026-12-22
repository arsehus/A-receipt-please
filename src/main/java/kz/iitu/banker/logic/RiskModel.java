package kz.iitu.banker.logic;

import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.ClientTruth;
import kz.iitu.banker.model.RiskCategory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Прозрачная модель риска и вероятности возврата (формулы - в docs/STAGE3_DESIGN.md, раздел 2.3).
 * Одинакова для всех клиентов; случайных чисел здесь нет.
 */
public final class RiskModel {
    private RiskModel() {}

    /** Вес нарушенного приказа в рейтинге риска. */
    private static final Map<Integer, Integer> RULE_WEIGHT = Map.of(
            1, 20, 2, 15, 3, 15, 4, 35, 5, 35, 6, 40, 7, 20, 8, 25, 9, 25);

    private static final int RULES_CAP = 60;

    public static ClientTruth assess(Client c, List<Violation> violations) {
        long income = Math.max(1, c.getMonthlyIncome());
        double burden = (c.getExistingDebtPayment() + c.monthlyPayment()) / (double) income;
        double pBurden = clamp((burden - 0.15) / 0.55 * 50, 0, 50);
        double pOverdue = Math.min(c.penaltyCount() * 8, 24);
        double pCasino = Math.min(c.getCasinoCount() * 7, 21);
        int rules = 0;
        List<Integer> ids = new ArrayList<>();
        List<String> reasons = new ArrayList<>();
        for (Violation v : violations) {
            rules += v.ruleId() == 10 ? 40 : RULE_WEIGHT.getOrDefault(v.ruleId(), 15);
            ids.add(v.ruleId());
            reasons.add(v.reason());
        }
        double pRules = Math.min(rules, RULES_CAP);
        StatementReport report = StatementReport.of(c);
        int cashRisk = (report.regular() ? 0 : 10) + (report.free() < 0 ? 10 : 0);
        int score = (int) Math.round(Math.min(100, pBurden + pOverdue + pCasino + pRules + cashRisk));
        boolean shouldApprove = violations.isEmpty();
        return new ClientTruth(ids, reasons, shouldApprove, score, RiskCategory.of(score), repayProbability(shouldApprove, score));
    }

    /** Вероятность возврата долга при одобрении. */
    public static double repayProbability(boolean reliable, int riskScore) {
        return reliable ? clamp(0.985 - 0.0025 * riskScore, 0.5, 0.985)
                : clamp(0.40 - 0.0055 * riskScore, 0.02, 0.35);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
