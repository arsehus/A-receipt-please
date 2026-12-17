package kz.iitu.banker.logic;

import javafx.scene.input.KeyCode;

/** Действия, на которые можно назначить клавиши. */
public enum KeyAction {
    APPROVE("Одобрить", KeyCode.A),
    DENY("Отказать", KeyCode.D),
    NEXT("Следующий клиент", KeyCode.TAB),
    STATEMENT("Выписка", KeyCode.S),
    CERTIFICATE("Справка о доходе", KeyCode.C),
    ID_CARD("Удостоверение", KeyCode.I),
    REQUESTS("Окно заявок", KeyCode.R),
    MESSENGER("Мессенджер", KeyCode.M),
    PAUSE("Пауза", KeyCode.P);

    private final String label;
    private final KeyCode defaultKey;

    KeyAction(String label, KeyCode defaultKey) {
        this.label = label;
        this.defaultKey = defaultKey;
    }

    public String label() { return label; }
    public KeyCode defaultKey() { return defaultKey; }
}
