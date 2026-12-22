package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.geometry.Pos;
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

    public SettingsWindow(SettingsDao settings, Consumer<Boolean> onTheme, Wallpaper wallpaper, Sound sound,
                          Runnable onSave, Runnable onLoad) {
        super("Настройки", 720, 410);
        boolean isDark = settings.getBool("dark", false);
        boolean anim = settings.getBool("animations", true);
        PixelWindow.animations = anim;

        VBox root = new VBox(16);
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

        HBox thumbs = new HBox(6);
        String current = settings.get("wallpaper", wallpaper.gallery.keySet().stream().findFirst().orElse(""));
        wallpaper.choose(current, isDark);
        int number = 0;
        for (var entry : wallpaper.gallery.entrySet()) {
            ImageView preview = new ImageView(entry.getValue());
            preview.setViewport(Wallpaper.crop(entry.getValue()));
            preview.setFitWidth(81);
            preview.setFitHeight(43);
            Button tile = new Button("", preview);
            tile.getStyleClass().add("pixel-button");
            tile.setStyle("-fx-padding: 4;");
            tile.setTooltip(new Tooltip("Фон " + ++number));
            if (entry.getKey().equals(current)) tile.getStyleClass().add("active");
            tile.setOnAction(e -> {
                thumbs.getChildren().forEach(n -> n.getStyleClass().remove("active"));
                tile.getStyleClass().add("active");
                settings.put("wallpaper", entry.getKey());
                wallpaper.choose(entry.getKey(), settings.getBool("dark", false));
            });
            thumbs.getChildren().add(tile);
        }
        CheckBox music = new CheckBox("Музыка");
        music.setSelected(sound.enabled());
        music.setOnAction(e -> {
            settings.put("music", Boolean.toString(music.isSelected()));
            sound.enable(music.isSelected());
        });
        ComboBox<String> tracks = new ComboBox<>();
        sound.tracks.forEach(p -> tracks.getItems().add(p.getFileName().toString()));
        tracks.setPrefWidth(540);
        tracks.getSelectionModel().select(sound.index());
        tracks.setOnAction(e -> {
            if (tracks.getValue() == null) return;
            settings.put("track", tracks.getValue());
            sound.select(tracks.getSelectionModel().getSelectedIndex());
        });
        Label status = new Label();
        status.textProperty().bind(sound.status);
        status.getStyleClass().add("bad-text");
        HBox controls = new HBox(20, new VBox(9, themeTitle, new HBox(8, light, dark)),
                new VBox(9, animTitle, new HBox(8, animOn, animOff)));
        HBox audio = new HBox(14, music, tracks);
        audio.setAlignment(Pos.CENTER_LEFT);
        Button save = new Button("СОХРАНИТЬ ИГРУ");
        save.getStyleClass().addAll("pixel-button", "btn-accent");
        save.setOnAction(e -> onSave.run());
        Button load = new Button("ЗАГРУЗИТЬ ИГРУ");
        load.getStyleClass().add("pixel-button");
        load.setOnAction(e -> onLoad.run());
        HBox game = new HBox(10, save, load);
        game.getStyleClass().add("panel-flat");
        root.getChildren().addAll(game, controls, new Label("Обои рабочего стола"), thumbs, audio,
                slider("Музыка", "volume", sound.volume(), settings, sound::volume),
                slider("Уведомления", "effects", sound.effects(), settings, sound::effects), status, note);
        setCenter(root);
    }

    private static HBox slider(String label, String key, double value, SettingsDao settings,
                               java.util.function.DoubleConsumer apply) {
        Label name = new Label(label);
        name.setMinWidth(150);
        Slider bar = new Slider(0, 1, value);
        bar.setPrefWidth(400);
        Label pct = new Label();
        pct.textProperty().bind(bar.valueProperty().multiply(100).asString("%.0f%%"));
        bar.valueProperty().addListener((o,a,b) -> {
            apply.accept(b.doubleValue());
            if (!bar.isValueChanging()) settings.put(key, b.toString());
        });
        bar.valueChangingProperty().addListener((o,a,b) -> {
            if (!b) settings.put(key, Double.toString(bar.getValue()));
        });
        return new HBox(18, name, bar, pct);
    }

    private static void mark(Button a, Button b, boolean firstActive) {
        a.getStyleClass().remove("active");
        b.getStyleClass().remove("active");
        (firstActive ? a : b).getStyleClass().add("active");
    }
}
