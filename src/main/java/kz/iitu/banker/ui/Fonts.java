package kz.iitu.banker.ui;

import javafx.scene.text.Font;

import java.io.InputStream;

/** Загрузка пиксельного шрифта Press Start 2P (лицензия OFL), он поддерживает кириллицу и ₸. */
public final class Fonts {
    private Fonts() {}

    public static void load() {
        try (InputStream in = Fonts.class.getResourceAsStream("/fonts/PressStart2P-Regular.ttf")) {
            if (in != null) Font.loadFont(in, 10);
        } catch (Exception ignored) {
            // без шрифта игра работает на запасном моноширинном
        }
    }
}
