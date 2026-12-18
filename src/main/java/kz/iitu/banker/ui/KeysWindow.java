package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import kz.iitu.banker.logic.KeyAction;
import kz.iitu.banker.logic.KeyBindings;

import java.util.EnumMap;
import java.util.Map;

/** Переназначение клавиш управления. Нажми на кнопку действия, затем на нужную клавишу. */
public final class KeysWindow extends PixelWindow {
    private final KeyBindings keys;
    private final Runnable onChanged;
    private final Map<KeyAction, Button> buttons = new EnumMap<>(KeyAction.class);
    private KeyAction capturing;

    public KeysWindow(KeyBindings keys, Runnable onChanged) {
        super("Управление", 470, 470);
        this.keys = keys;
        this.onChanged = onChanged;

        VBox root = new VBox(7);
        root.setPadding(new Insets(12));
        root.getStyleClass().add("panel");
        Label hint = new Label("Нажми на клавишу справа, затем нажми новую. Esc - отмена.");
        hint.getStyleClass().addAll("tiny", "muted");
        hint.setWrapText(true);
        root.getChildren().add(hint);

        for (KeyAction a : KeyAction.values()) {
            Label name = new Label(a.label());
            name.getStyleClass().add("tiny");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Button b = new Button();
            b.getStyleClass().add("pixel-button");
            b.setStyle("-fx-font-size: 11px; -fx-padding: 5 10;");
            b.setPrefWidth(130);
            b.setFocusTraversable(false);
            b.setOnAction(e -> startCapture(a));
            buttons.put(a, b);
            HBox row = new HBox(8, name, spacer, b);
            row.setAlignment(Pos.CENTER_LEFT);
            root.getChildren().add(row);
        }
        Button reset = new Button("СБРОСИТЬ");
        reset.getStyleClass().add("pixel-button");
        reset.setFocusTraversable(false);
        reset.setOnAction(e -> {
            keys.reset();
            capturing = null;
            refresh();
            onChanged.run();
        });
        root.getChildren().add(reset);
        setCenter(root);
        refresh();
    }

    public boolean isCapturing() {
        return capturing != null;
    }

    private void startCapture(KeyAction a) {
        capturing = a;
        refresh();
    }

    /** Вызывается из общего обработчика клавиш, пока ждём новую клавишу. */
    public void capture(KeyCode code) {
        if (capturing == null) return;
        if (code != KeyCode.ESCAPE) {
            keys.assign(capturing, code);
            onChanged.run();
        }
        capturing = null;
        refresh();
    }

    private void refresh() {
        for (KeyAction a : KeyAction.values()) {
            Button b = buttons.get(a);
            b.setText(a == capturing ? "нажми..." : keys.get(a).getName());
            b.getStyleClass().remove("active");
            if (a == capturing) b.getStyleClass().add("active");
        }
    }
}
