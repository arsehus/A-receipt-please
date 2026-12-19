package kz.iitu.banker.model;

/** Скрытая категория риска клиента (игроку не показывается). */
public enum RiskCategory {
    LOW("Низкий"), MEDIUM("Средний"), HIGH("Высокий");

    private final String label;

    RiskCategory(String label) {
        this.label = label;
    }

    public String label() { return label; }

    public static RiskCategory of(int score) {
        return score < 35 ? LOW : score < 60 ? MEDIUM : HIGH;
    }
}
