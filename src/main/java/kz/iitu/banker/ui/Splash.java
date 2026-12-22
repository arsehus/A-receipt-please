package kz.iitu.banker.ui;

import javafx.animation.FadeTransition;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/** Перехватывает первую клавишу до подключения горячих клавиш рабочего стола. */
public final class Splash {
    private boolean leaving;
    private EventHandler<KeyEvent> handler;

    public void play(StackPane monitor, Scene scene, Runnable onStart) {
        var image = Assets.image("splash");
        var artwork = new ImageView(image);
        artwork.setFitWidth(DesktopView.W);
        artwork.setFitHeight(DesktopView.H);
        artwork.setSmooth(false);
        artwork.setPreserveRatio(true);
        var prompt = new Label("нажмите любую клавишу чтобы начать");
        prompt.setStyle("-fx-text-fill: black; -fx-background-color: #f6e5c8; -fx-padding: 10 18; -fx-font-size: 10px;");
        StackPane.setAlignment(prompt, Pos.BOTTOM_CENTER);
        StackPane.setMargin(prompt, new Insets(0, 0, 52, 0));
        StackPane card = new StackPane(image == null ? new Label("A RECEIPT, PLEASE") : artwork, prompt);
        card.setStyle("-fx-background-color: #f6e5c8;");
        StackPane cover = new StackPane(card);
        cover.setStyle("-fx-background-color: black;");
        monitor.getChildren().add(cover);
        card.setOpacity(0);
        FadeTransition appear = new FadeTransition(Duration.millis(1150), card);
        appear.setToValue(1);
        appear.play();
        handler = e -> {
            e.consume();
            if (leaving) return;
            leaving = true;
            appear.pause();
            FadeTransition out = new FadeTransition(Duration.millis(620), card);
            out.setToValue(0);
            out.setOnFinished(event -> {
                FadeTransition reveal = new FadeTransition(Duration.millis(380), cover);
                reveal.setToValue(0);
                reveal.setOnFinished(done -> {
                    monitor.getChildren().remove(cover);
                    scene.removeEventFilter(KeyEvent.KEY_PRESSED, handler);
                    onStart.run();
                });
                reveal.play();
            });
            out.play();
        };
        scene.addEventFilter(KeyEvent.KEY_PRESSED, handler);
    }
}
