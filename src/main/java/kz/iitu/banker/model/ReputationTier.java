package kz.iitu.banker.model;

/** Уровень репутации: от него зависит, как с игроком разговаривают шеф и коллеги. */
public enum ReputationTier {
    LOW("Главный риск отдела"),
    MID("Обычный сотрудник"),
    HIGH("Гордость отдела");

    private final String title;

    ReputationTier(String title) { this.title = title; }

    public String title() { return title; }

    public static ReputationTier of(int reputation) {
        if (reputation >= 70) return HIGH;
        if (reputation >= 40) return MID;
        return LOW;
    }
}
