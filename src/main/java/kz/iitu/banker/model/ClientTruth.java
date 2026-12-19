package kz.iitu.banker.model;

import java.util.List;

/**
 * Скрытая правда о клиенте, вычисляется при генерации и не показывается игроку до решения.
 *
 * @param violatedRuleIds  номера нарушенных действующих приказов
 * @param violations       причины нарушений (для архива и объяснения исхода)
 * @param shouldApprove    верное решение: одобрить, если нарушений нет
 * @param riskScore        риск 0-100 (0 - низкий, 100 - очень высокий)
 * @param riskCategory     категория риска по порогам 35 / 60
 * @param repayProbability вероятность возврата долга, если заявку одобрят
 */
public record ClientTruth(List<Integer> violatedRuleIds, List<String> violations, boolean shouldApprove,
                          int riskScore, RiskCategory riskCategory, double repayProbability) {
    public ClientTruth {
        violatedRuleIds = List.copyOf(violatedRuleIds);
        violations = List.copyOf(violations);
    }

    /** Надёжный клиент или опасная заявка, в терминах диаграммы «Структура решений». */
    public boolean dangerous() {
        return !shouldApprove;
    }
}
