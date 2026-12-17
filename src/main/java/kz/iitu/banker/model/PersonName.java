package kz.iitu.banker.model;

/** Фамилия + имя + пол (нужен, чтобы правильно склонять фамилию). */
public record PersonName(String last, String first, boolean female) {
    public String full() {
        return last + " " + first;
    }
}
