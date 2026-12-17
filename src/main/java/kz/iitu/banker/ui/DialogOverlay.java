package kz.iitu.banker.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.List;

/** Затемнение экрана и диалог по центру (приветствие, итоги дня, финал). */
public final class DialogOverlay extends StackPane {
    private final Pane layer;

    private DialogOverlay(Pane layer, String title, List<String> lines, String b1, Runnable a1, String b2, Runnable a2) {
        this.layer = layer;
        getStyleClass().add("dim");
        setPrefSize(1280, 720);

        VBox box = new VBox(0);
        box.getStyleClass().add("pixel-window");
        box.setMaxSize(600, VBox.USE_PREF_SIZE);
        box.setPrefWidth(600);

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("title-text");
        HBox bar = new HBox(titleLabel);
        bar.getStyleClass().add("title-bar");

        VBox body = new VBox(12);
        body.setPadding(new Insets(18));
        for (String line : lines) {
            Label l = new Label(line);
            l.setWrapText(true);
            l.setMaxWidth(550);
            body.getChildren().add(l);
        }
        HBox buttons = new HBox(12);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        buttons.setPadding(new Insets(8, 0, 0, 0));
        buttons.getChildren().add(button(b1, a1, "btn-accent"));
        if (b2 != null) buttons.getChildren().add(button(b2, a2, "pixel-button"));
        body.getChildren().add(buttons);
        box.getChildren().addAll(bar, body);
        getChildren().add(box);

        setOpacity(0);
        box.setScaleX(0.9);
        box.setScaleY(0.9);
        new Timeline(new KeyFrame(Duration.millis(PixelWindow.animations ? 260 : 1),
                new KeyValue(opacityProperty(), 1, Interpolator.EASE_OUT),
                new KeyValue(box.scaleXProperty(), 1, Interpolator.EASE_OUT),
                new KeyValue(box.scaleYProperty(), 1, Interpolator.EASE_OUT))).play();
    }

    private Button button(String text, Runnable action, String extraClass) {
        Button b = new Button(text);
        b.getStyleClass().addAll("pixel-button", extraClass);
        b.setOnAction(e -> dismiss(action));
        return b;
    }

    private void dismiss(Runnable after) {
        Timeline t = new Timeline(new KeyFrame(Duration.millis(PixelWindow.animations ? 180 : 1),
                new KeyValue(opacityProperty(), 0, Interpolator.EASE_IN)));
        t.setOnFinished(e -> {
            layer.getChildren().remove(this);
            if (after != null) after.run();
        });
        t.play();
    }

    public static void show(Pane layer, String title, List<String> lines, String b1, Runnable a1, String b2, Runnable a2) {
        layer.getChildren().add(new DialogOverlay(layer, title, lines, b1, a1, b2, a2));
    }

    public static void show(Pane layer, String title, List<String> lines, String b1, Runnable a1) {
        show(layer, title, lines, b1, a1, null, null);
    }
}
