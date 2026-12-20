package kz.iitu.banker.model;

import java.util.EnumSet;
import java.util.Set;

/** Сверка печатных реквизитов выписки с реестром. Операции реестра неизменны. */
public final class Inspection {
    public enum Field {
        OWNER("Владелец"), ACCOUNT("Счёт"), DATE("Дата выдачи"), INCOME("Доход в месяц"),
        TOTAL("Приход за полгода"), BALANCE("Итоговый остаток");

        public final String label;
        Field(String label) { this.label = label; }
    }

    private Field replaced;
    private final Set<Field> checked = EnumSet.noneOf(Field.class);
    public void forge(Field field) { replaced = field; }
    public Field forgery() { return replaced; }
    public boolean checked(Field field) { return checked.contains(field); }
    public void inspect(Field field) { checked.add(field); }
    public String progress() { return checked.toString(); }
    public boolean detected() { return replaced != null && checked.contains(replaced); }
}
