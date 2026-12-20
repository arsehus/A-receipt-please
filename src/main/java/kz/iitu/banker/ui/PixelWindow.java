package kz.iitu.banker.ui;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.util.Duration;

/**
 * Окно «рабочего стола»: заголовок, перетаскивание, плавное открытие и закрытие.
 * Если открывается из какого-то элемента (кнопка «Выписка»), окно «вылетает» из него и в него же уходит.
 */
public class PixelWindow extends BorderPane {
    /** Глобальный переключатель анимаций (настройка игрока). */
    public static boolean animations = true;

    private final Label titleLabel = new Label();
    private final HBox titleBar = new HBox(8);
    private Pane layer;
    private Animation current;
    private boolean shown;
    private boolean closing;
    private double originX = Double.NaN;
    private double originY = Double.NaN;
    private double dragDx;
    private double dragDy;
    private final java.util.List<Runnable> shownHooks = new java.util.ArrayList<>();
    private final java.util.List<Runnable> hiddenHooks = new java.util.ArrayList<>();

    public PixelWindow(String title, double width, double height) {
        getStyleClass().add("pixel-window");
        setPrefSize(width, height);
        setMinSize(width, height);
        setMaxSize(width, height);

        titleLabel.setText(title);
        titleLabel.getStyleClass().add("title-text");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button close = new Button("\u00D7");
        close.getStyleClass().add("win-close");
        close.setFocusTraversable(false);
        close.setOnAction(e -> close());
        titleBar.getChildren().addAll(titleLabel, spacer, close);
        titleBar.getStyleClass().add("title-bar");
        setTop(titleBar);

        addEventFilter(MouseEvent.MOUSE_PRESSED, e -> toFront());
        titleBar.setOnMousePressed(e -> {
            if (getParent() == null) return;
            Point2D p = getParent().sceneToLocal(e.getSceneX(), e.getSceneY());
            dragDx = p.getX() - getLayoutX();
            dragDy = p.getY() - getLayoutY();
        });
        titleBar.setOnMouseDragged(e -> {
            if (getParent() == null) return;
            Point2D p = getParent().sceneToLocal(e.getSceneX(), e.getSceneY());
            position(p.getX() - dragDx, p.getY() - dragDy);
        });
    }

    private void position(double x, double y) {
        relocate(Math.max(0, Math.min(DesktopView.W - getPrefWidth(), Math.round(x))),
                Math.max(0, Math.min(DesktopView.H - DesktopView.TASK_H - getPrefHeight(), Math.round(y))));
    }

    public void setTitle(String title) { titleLabel.setText(title); }
    public String getTitle() { return titleLabel.getText(); }
    public boolean isShown() { return shown && !closing; }
    public void addOnShown(Runnable r) { shownHooks.add(r); }
    public void addOnHidden(Runnable r) { hiddenHooks.add(r); }

    public void open(Pane target, double x, double y) {
        open(target, x, y, null);
    }

    /** Открывает окно; если задан source - плавно «вылетает» из этого элемента. */
    public void open(Pane target, double x, double y, Node source) {
        if (isShown()) {
            toFront();
            return;
        }
        stopAnimation();
        this.layer = target;
        closing = false;
        setMouseTransparent(false);
        if (!target.getChildren().contains(this)) target.getChildren().add(this);
        position(x, y);
        toFront();
        shown = true;
        for (Runnable r : new java.util.ArrayList<>(shownHooks)) r.run();

        double w = getPrefWidth();
        double h = getPrefHeight();
        double tx = 0;
        double ty = 16;
        double startScale = 0.9;
        originX = Double.NaN;
        originY = Double.NaN;
        if (source != null && source.getScene() != null) {
            Bounds b = source.localToScene(source.getBoundsInLocal());
            Point2D p = target.sceneToLocal(b.getCenterX(), b.getCenterY());
            originX = p.getX();
            originY = p.getY();
            tx = originX - (getLayoutX() + w / 2);
            ty = originY - (getLayoutY() + h / 2);
            startScale = 0.12;
        }
        if (!animations) {
            resetVisuals();
            return;
        }
        setOpacity(0);
        setScaleX(startScale);
        setScaleY(startScale);
        setTranslateX(tx);
        setTranslateY(ty);
        Timeline t = new Timeline(new KeyFrame(Duration.millis(220),
                new KeyValue(opacityProperty(), 1, Interpolator.EASE_OUT),
                new KeyValue(scaleXProperty(), 1, Interpolator.EASE_OUT),
                new KeyValue(scaleYProperty(), 1, Interpolator.EASE_OUT),
                new KeyValue(translateXProperty(), 0, Interpolator.EASE_OUT),
                new KeyValue(translateYProperty(), 0, Interpolator.EASE_OUT)));
        t.setOnFinished(e -> current = null);
        current = t;
        t.play();
    }

    public void close() {
        if (!isShown()) return;
        stopAnimation();
        closing = true;
        setMouseTransparent(true);
        for (Runnable r : new java.util.ArrayList<>(hiddenHooks)) r.run();
        Runnable finish = () -> {
            if (layer != null) layer.getChildren().remove(this);
            shown = false;
            closing = false;
            current = null;
            setMouseTransparent(false);
            resetVisuals();
        };
        if (!animations) {
            finish.run();
            return;
        }
        double tx = 0;
        double ty = 14;
        double scale = 0.92;
        if (!Double.isNaN(originX)) {
            tx = originX - (getLayoutX() + getPrefWidth() / 2);
            ty = originY - (getLayoutY() + getPrefHeight() / 2);
            scale = 0.12;
        }
        Timeline t = new Timeline(new KeyFrame(Duration.millis(160),
                new KeyValue(opacityProperty(), 0, Interpolator.EASE_IN),
                new KeyValue(scaleXProperty(), scale, Interpolator.EASE_IN),
                new KeyValue(scaleYProperty(), scale, Interpolator.EASE_IN),
                new KeyValue(translateXProperty(), tx, Interpolator.EASE_IN),
                new KeyValue(translateYProperty(), ty, Interpolator.EASE_IN)));
        t.setOnFinished(e -> finish.run());
        current = t;
        t.play();
    }

    public void toggle(Pane target, double x, double y, Node source) {
        if (isShown()) close();
        else open(target, x, y, source);
    }

    private void stopAnimation() {
        if (current != null) {
            current.stop();
            current = null;
        }
    }

    private void resetVisuals() {
        setOpacity(1);
        setScaleX(1);
        setScaleY(1);
        setTranslateX(0);
        setTranslateY(0);
    }
}
