package kz.iitu.banker.model;

/** Документы клиента. Новые открываются с ростом сложности (днём игры). */
public enum DocumentKind {
    STATEMENT("Выписка", "Выписка", 1),
    CERTIFICATE("Справка о доходе", "Справка", 6),
    ID_CARD("Удостоверение", "ID-карта", 9);

    private final String label;
    private final String shortLabel;
    private final int unlockDay;

    DocumentKind(String label, String shortLabel, int unlockDay) {
        this.label = label;
        this.shortLabel = shortLabel;
        this.unlockDay = unlockDay;
    }

    public String label() { return label; }
    public String shortLabel() { return shortLabel; }
    public int unlockDay() { return unlockDay; }
}
