package kz.iitu.banker.model;

/** Отправители сообщений в мессенджере. У каждого свой характер (см. ChatScript). */
public enum Sender {
    BOSS("Ержан Маратович", "Шеф отдела", "#d6453d", 11, false),
    DINARA("Динара", "Кредитный отдел", "#8e44ad", 23, true),
    VADIM("Вадим", "Служба безопасности", "#e08e0b", 37, false),
    NEWS("Новости банка", "Рассылка", "#2f6fdb", 0, false);

    private final String displayName;
    private final String role;
    private final String color;
    private final int avatarSeed;
    private final boolean female;

    Sender(String displayName, String role, String color, int avatarSeed, boolean female) {
        this.displayName = displayName;
        this.role = role;
        this.color = color;
        this.avatarSeed = avatarSeed;
        this.female = female;
    }

    public String displayName() { return displayName; }
    public String role() { return role; }
    public String color() { return color; }
    public int avatarSeed() { return avatarSeed; }
    public boolean female() { return female; }
}
