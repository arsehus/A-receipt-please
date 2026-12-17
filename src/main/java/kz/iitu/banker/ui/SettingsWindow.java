package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import kz.iitu.banker.db.SettingsDao;

import java.util.function.Consumer;

/** Настройки: тема (светлая/тёмная) и плавные анимации. Работают и во время паузы. */
public final class SettingsWindow extends PixelWindow {
    private final Button light = new Button("СВЕТЛАЯ");
    private final Button dark = new Button("ТЁМНАЯ");
    private final Button animOn = new Button("ВКЛ");
    private final Button animOff = new Button("ВЫКЛ");

    public SettingsWindow(SettingsDao settings, Consumer<Boolean> onTheme) {
        super("Настройки", 440, 270);
        boolean isDark = settings.getBool("dark", false);
        boolean anim = settings.getBool("animations", true);
        PixelWindow.animations = anim;

        VBox root = new VBox(14);
        root.setPadding(new Insets(14));
        root.getStyleClass().add("panel");

        Label themeTitle = new Label("Тема оформления");
        light.getStyleClass().add("pixel-button");
        dark.getStyleClass().add("pixel-button");
        light.setFocusTraversable(false);
        dark.setFocusTraversable(false);
        light.setOnAction(e -> {
            settings.put("dark", "false");
            mark(light, dark, true);
            onTheme.accept(false);
        });
        dark.setOnAction(e -> {
            settings.put("dark", "true");
            mark(light, dark, false);
            onTheme.accept(true);
        });
        mark(light, dark, !isDark);

        Label animTitle = new Label("Плавные анимации окон");
        animOn.getStyleClass().add("pixel-button");
        animOff.getStyleClass().add("pixel-button");
        animOn.setFocusTraversable(false);
        animOff.setFocusTraversable(false);
        animOn.setOnAction(e -> {
            settings.put("animations", "true");
            PixelWindow.animations = true;
            mark(animOn, animOff, true);
        });
        animOff.setOnAction(e -> {
            settings.put("animations", "false");
            PixelWindow.animations = false;
            mark(animOn, animOff, false);
        });
        mark(animOn, animOff, anim);

        Label note = new Label("Настройки применяются сразу и сохраняются в базе данных.");
        note.getStyleClass().addAll("tiny", "muted");
        note.setWrapText(true);

        root.getChildren().addAll(themeTitle, new HBox(10, light, dark), animTitle, new HBox(10, animOn, animOff), note);
        setCenter(root);
    }

    private static void mark(Button a, Button b, boolean firstActive) {
        a.getStyleClass().remove("active");
        b.getStyleClass().remove("active");
        (firstActive ? a : b).getStyleClass().add("active");
    }
}
