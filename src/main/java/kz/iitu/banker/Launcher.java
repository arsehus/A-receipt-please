package kz.iitu.banker;

/** Обычный main-класс: нужен, чтобы игру можно было запускать из jar без module-path. */
public final class Launcher {
    private Launcher() {}

    public static void main(String[] args) {
        Main.main(args);
    }
}
