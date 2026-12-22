package kz.iitu.banker.ui;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Line;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.util.Duration;
import kz.iitu.banker.db.SettingsDao;
import kz.iitu.banker.logic.DecisionEvent;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.GameState.TutorialProgress;
import kz.iitu.banker.logic.RuleBook;
import kz.iitu.banker.model.Client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Интерактивное обучение первого дня: на рабочем столе подсвечивается нужная область, рядом стоит короткая
 * подпись со стрелкой, и на каждом шаге игрок делает одно действие (нажать «Далее», принять решение, открыть
 * мессенджер). Игровые часы на время обучения останавливаются ({@link GameEngine#holdClock}), но интерфейс не блокируется.
 * <p>
 * Статус хранится в настройках ({@value #KEY_DONE}); и прохождение, и пропуск считаются завершением,
 * поэтому при повторном запуске подсказок нет. Слой обучения не перехватывает клики, кроме самой подписи.
 */
public final class Tutorial {
    public static final String KEY_DONE = "tutorial.done";

    /** Что нужно сделать на шаге. */
    public enum Kind { INFO, DECIDE, OPEN_MESSENGER }

    /** Откуда брать границы подсвечиваемых областей (в координатах рабочего стола); null - области сейчас нет. */
    public record Targets(Supplier<Bounds> card, Supplier<Bounds> orders, Supplier<Bounds> lockedDoc,
                          Supplier<Bounds> decision, Supplier<Bounds> messengerIcon, Supplier<Bounds> clock) {}

    private enum Place { RIGHT_COLUMN, BELOW_WINDOW }

    private record Step(Kind kind, Supplier<String> text, Supplier<Bounds> target, Place place, String button) {}

    private static final double BUBBLE_W = 300;
    private static final double COLUMN_X = 880;
    private static final double PAD = 6;

    private final GameEngine engine;
    private final SettingsDao settings;
    private final RequestsWindow requests;
    private final PixelWindow messenger;
    private final Targets targets;
    private final Pane layer;

    private final Path dim = new Path();
    private final Rectangle frame = new Rectangle();
    private final Line link = new Line();
    private final Polygon head = new Polygon(0, 0, -12, -6, -12, 6);
    private final Label counter = new Label();
    private final Label text = new Label();
    private final Button next = new Button();
    private final Button skip = new Button("Пропустить обучение");
    private final VBox bubble = new VBox(8);

    private final List<Step> steps = new ArrayList<>();
    private final Timeline relayout = new Timeline(new KeyFrame(Duration.millis(250), e -> layout()));
    private Timeline pulse;
    private Timeline fade;
    private boolean active;
    private int index = -1;
    private int decisions;
    private String feedback1 = "";
    private String feedback2 = "";
    private final ChangeListener<DecisionEvent> decisionListener = (o, a, e) -> onDecision(e);
    private final Runnable messengerHook = this::onMessengerShown;

    public Tutorial(GameEngine engine, SettingsDao settings, RequestsWindow requests, PixelWindow messenger,
                    Targets targets, Pane layer) {
        this.engine = engine;
        this.settings = settings;
        this.requests = requests;
        this.messenger = messenger;
        this.targets = targets;
        this.layer = layer;

        dim.setFill(javafx.scene.paint.Color.rgb(5, 25, 60, 0.32));
        dim.setStroke(null);
        dim.setMouseTransparent(true);
        frame.setFill(javafx.scene.paint.Color.TRANSPARENT);
        frame.setStroke(javafx.scene.paint.Color.web("#ffd24a"));
        frame.setStrokeWidth(3);
        frame.setArcWidth(0);
        frame.setArcHeight(0);
        frame.setMouseTransparent(true);
        link.setStroke(javafx.scene.paint.Color.web("#ffd24a"));
        link.setStrokeWidth(3);
        link.setMouseTransparent(true);
        head.setFill(javafx.scene.paint.Color.web("#ffd24a"));
        head.setMouseTransparent(true);

        counter.getStyleClass().addAll("tiny", "tutor-counter");
        text.getStyleClass().add("tutor-text");
        text.setWrapText(true);
        text.setMaxWidth(BUBBLE_W - 28);
        next.getStyleClass().addAll("pixel-button", "btn-accent");
        next.setFocusTraversable(false);
        next.setOnAction(e -> advance());
        skip.getStyleClass().add("tutor-skip");
        skip.setFocusTraversable(false);
        skip.setOnAction(e -> skip());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox buttons = new HBox(8, skip, spacer, next);
        buttons.setAlignment(Pos.CENTER_LEFT);
        bubble.getStyleClass().add("tutor-bubble");
        bubble.setPadding(new Insets(12));
        bubble.setPrefWidth(BUBBLE_W);
        bubble.setMinWidth(BUBBLE_W);
        bubble.setMaxWidth(BUBBLE_W);
        bubble.getChildren().addAll(counter, text, buttons);

        relayout.setCycleCount(Animation.INDEFINITE);
        messenger.addOnShown(messengerHook); // обработчик сам проверяет, идёт ли обучение
        buildSteps();
    }

    // ------------------------------------------------------------------ шаги

    private void buildSteps() {
        steps.add(new Step(Kind.INFO,
                () -> "Это анкета клиента: кто он, чем зарабатывает, что просит. Сумма, срок и платёж - ниже. Доход указан со слов клиента.",
                targets.card(), Place.RIGHT_COLUMN, "ДАЛЕЕ"));
        steps.add(new Step(Kind.INFO,
                () -> "Здесь приказы. Платёж больше " + Math.round(RuleBook.MAX_PAYMENT_RATIO * 100)
                        + "% дохода - отказ. Красивая анкета не спасает: смотрим, потянет ли клиент платёж.",
                targets.orders(), Place.RIGHT_COLUMN, "ДАЛЕЕ"));
        steps.add(new Step(Kind.INFO,
                () -> "Выписка по счёту появится завтра. Сегодня решаем по анкете.",
                targets.lockedDoc(), Place.RIGHT_COLUMN, "ДАЛЕЕ"));
        steps.add(new Step(Kind.DECIDE,
                () -> "Попробуй сам. Сравни платёж с доходом и нажми ОДОБРИТЬ или ОТКАЗАТЬ.",
                targets.decision(), Place.RIGHT_COLUMN, null));
        steps.add(new Step(Kind.DECIDE,
                () -> feedback1 + "\nСледующая заявка: реши сам.",
                targets.decision(), Place.RIGHT_COLUMN, null));
        steps.add(new Step(Kind.INFO,
                () -> feedback2,
                () -> null, // рамки нет: следующая заявка уже на экране, а разбор относится к предыдущей
                Place.RIGHT_COLUMN, "ДАЛЕЕ"));
        steps.add(new Step(Kind.OPEN_MESSENGER,
                () -> "Нажми «Мессенджер»: там пишут шеф, коллеги и новости.",
                targets.messengerIcon(), Place.BELOW_WINDOW, null));
        steps.add(new Step(Kind.INFO,
                () -> "Смена идёт до 19:00, потом покажем итоги. Время можно остановить кнопкой справа.",
                targets.clock(), Place.RIGHT_COLUMN, "ГОТОВО"));
    }

    // ------------------------------------------------------------------ жизненный цикл

    public static boolean isDone(SettingsDao settings) {
        return settings.getBool(KEY_DONE, false);
    }

    public boolean isActive() { return active; }

    public TutorialProgress progress() {
        return active ? new TutorialProgress(Math.max(0, index), decisions, feedback1, feedback2) : null;
    }

    public void resume(TutorialProgress saved) {
        if (saved == null || saved.step() < 0 || saved.step() >= steps.size()) return;
        begin();
        decisions = saved.decisions();
        feedback1 = saved.first();
        feedback2 = saved.second();
        show(saved.step());
    }
    public int stepCount() { return steps.size(); }
    public int stepIndex() { return index; }
    public Kind currentKind() { return index >= 0 && index < steps.size() ? steps.get(index).kind() : null; }
    public String currentText() { return text.getText(); }
    public boolean frameVisible() { return frame.isVisible(); }
    public boolean bubbleVisible() { return active && bubble.isVisible() && bubble.getParent() == layer; }

    /** Запускает обучение, если оно ещё не пройдено и идёт первый день. */
    public void startIfNeeded() {
        if (active || isDone(settings) || engine.dayProperty().get() != 1 || !engine.isRunning()) return;
        begin();
    }

    private void begin() {
        active = true;
        index = -1;
        decisions = 0;
        feedback1 = feedback2 = "";
        engine.holdClock(true);
        requests.setDecisionLocked(true);
        engine.lastDecisionProperty().addListener(decisionListener);
        layer.getChildren().setAll(dim, frame, link, head, bubble);
        bubble.setVisible(false);
        frame.setVisible(false);
        link.setVisible(false);
        head.setVisible(false);
        dim.setVisible(false);
        relayout.play();
        // даём окну заявок открыться и показать первого клиента
        Timeline start = new Timeline(new KeyFrame(Duration.millis(450), e -> {
            if (active && index < 0) show(0);
        }));
        start.play();
    }

    /** Шаг назад не предусмотрен: только вперёд, пропуск или завершение. */
    public void advance() {
        if (!active || index < 0 || currentKind() != Kind.INFO) return;
        if (index + 1 >= steps.size()) finish(true);
        else show(index + 1);
    }

    /** Пропуск обучения: считается пройденным, подсказки больше не появятся. */
    public void skip() {
        if (active) finish(true);
    }

    /** Прервать обучение без отметки о прохождении (новая партия сама решит, нужно ли оно ещё раз). */
    public void stop() {
        if (active) finish(false);
    }

    private void finish(boolean markDone) {
        active = false;
        index = -1;
        relayout.stop();
        stopPulse();
        if (fade != null) fade.stop();
        engine.lastDecisionProperty().removeListener(decisionListener);
        layer.getChildren().clear();
        requests.setDecisionLocked(false);
        engine.holdClock(false);
        if (markDone) settings.put(KEY_DONE, "true");
    }

    private void show(int i) {
        Step s = steps.get(i);
        if (s.kind() == Kind.OPEN_MESSENGER && messenger.isShown()) {
            // мессенджер уже открыт игроком - шаг выполнен заранее
            if (i + 1 < steps.size()) show(i + 1);
            else finish(true);
            return;
        }
        index = i;
        requests.setDecisionLocked(i < 3);
        counter.setText("ОБУЧЕНИЕ  " + (i + 1) + " / " + steps.size());
        text.setText(s.text().get());
        next.setText(s.button() == null ? "" : s.button());
        next.setVisible(s.button() != null);
        next.setManaged(s.button() != null);
        bubble.setVisible(true);
        layout();
        if (fade != null) fade.stop();
        bubble.setOpacity(0);
        fade = new Timeline(new KeyFrame(Duration.millis(PixelWindow.animations ? 180 : 1),
                new KeyValue(bubble.opacityProperty(), 1, Interpolator.EASE_OUT)));
        fade.play();
        startPulse();
    }

    // ------------------------------------------------------------------ события игры

    private void onDecision(DecisionEvent e) {
        if (!active || e == null || currentKind() != Kind.DECIDE) return;
        decisions++;
        // номер ещё относится к решённой заявке: следующая появится после анимации штампа
        String fb = feedbackFor(e, engine.applicationNumberProperty().get());
        if (decisions == 1) {
            feedback1 = fb;
            show(index + 1);
        } else {
            feedback2 = fb + " Решает платёж, а не красивая анкета.";
            show(index + 1);
        }
    }

    private void onMessengerShown() {
        if (active && currentKind() == Kind.OPEN_MESSENGER) show(index + 1);
    }

    /** Разбор решения после того, как оно принято: теперь скрытую правду клиента показывать можно. */
    public static String feedbackFor(DecisionEvent e, int number) {
        Client c = e.client();
        boolean should = c.getTruth().shouldApprove();
        long share = Math.round(c.monthlyPayment() * 100.0 / Math.max(1, c.getMonthlyIncome()));
        int limit = (int) Math.round(RuleBook.MAX_PAYMENT_RATIO * 100);
        String who = "Заявка № " + number + ": ";
        if (e.approved() == should) {
            return should ? "Верно! " + who + "платёж " + share + "% дохода - клиент потянет."
                    : "Верно! " + who + "платёж " + share + "% дохода - выше лимита " + limit + "%.";
        }
        return should ? "Ошибка. " + who + "платёж " + share + "% дохода - в пределах " + limit + "%, можно было одобрить."
                : "Ошибка. " + who + "платёж " + share + "% дохода - выше лимита " + limit + "%, нужно было отказать.";
    }

    // ------------------------------------------------------------------ раскладка

    private void startPulse() {
        stopPulse();
        if (!PixelWindow.animations) return;
        pulse = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(frame.strokeWidthProperty(), 3), new KeyValue(frame.opacityProperty(), 1)),
                new KeyFrame(Duration.millis(650), new KeyValue(frame.strokeWidthProperty(), 5), new KeyValue(frame.opacityProperty(), 0.65)));
        pulse.setCycleCount(Animation.INDEFINITE);
        pulse.setAutoReverse(true);
        pulse.play();
    }

    private void stopPulse() {
        if (pulse != null) pulse.stop();
        frame.setStrokeWidth(3);
        frame.setOpacity(1);
    }

    /** Расставляет рамку, связь со стрелкой и подпись по текущим границам цели (вызывается и по таймеру). */
    private void layout() {
        if (!active || index < 0) return;
        Step s = steps.get(index);
        Bounds t = s.target().get();
        bubble.applyCss();
        double bh = bubble.prefHeight(BUBBLE_W);
        double bw = BUBBLE_W;
        double bx;
        double by;
        if (s.place() == Place.BELOW_WINDOW) {
            bx = 120;
            by = 500;
        } else {
            bx = COLUMN_X;
            double cy = t != null ? (t.getMinY() + t.getMaxY()) / 2 : 240;
            by = cy - bh / 2;
        }
        by = Math.max(20, Math.min(DesktopView.H - 50 - bh, by));
        bubble.setLayoutX(bx);
        bubble.setLayoutY(by);

        boolean has = t != null && t.getWidth() > 1 && t.getHeight() > 1;
        frame.setVisible(has);
        link.setVisible(has);
        head.setVisible(has);
        dim.setVisible(has);
        if (!has) return;

        double fx = t.getMinX() - PAD;
        double fy = t.getMinY() - PAD;
        double fw = t.getWidth() + 2 * PAD;
        double fh = t.getHeight() + 2 * PAD;
        frame.setX(fx);
        frame.setY(fy);
        frame.setWidth(fw);
        frame.setHeight(fh);

        Rectangle hole = new Rectangle(fx, fy, fw, fh);
        hole.setArcWidth(0);
        hole.setArcHeight(0);
        Shape cut = Shape.subtract(new Rectangle(0, 0, DesktopView.W, DesktopView.H), hole);
        dim.getElements().setAll(((Path) cut).getElements());

        // линия от края подписи к краю рамки и наконечник стрелки
        double[] from = edgePoint(bx, by, bw, bh, fx + fw / 2, fy + fh / 2);
        double[] to = edgePoint(fx, fy, fw, fh, bx + bw / 2, by + bh / 2);
        link.setStartX(from[0]);
        link.setStartY(from[1]);
        link.setEndX(to[0]);
        link.setEndY(to[1]);
        double angle = Math.toDegrees(Math.atan2(to[1] - from[1], to[0] - from[0]));
        head.setLayoutX(to[0]);
        head.setLayoutY(to[1]);
        head.setRotate(angle);
    }

    /** Точка пересечения луча из центра прямоугольника к (tx, ty) с его границей. */
    private static double[] edgePoint(double x, double y, double w, double h, double tx, double ty) {
        double cx = x + w / 2;
        double cy = y + h / 2;
        double dx = tx - cx;
        double dy = ty - cy;
        if (dx == 0 && dy == 0) return new double[]{cx, cy};
        double sx = dx == 0 ? Double.MAX_VALUE : (w / 2) / Math.abs(dx);
        double sy = dy == 0 ? Double.MAX_VALUE : (h / 2) / Math.abs(dy);
        double k = Math.min(sx, sy);
        return new double[]{cx + dx * k, cy + dy * k};
    }
}
