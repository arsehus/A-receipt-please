package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import kz.iitu.banker.db.Portfolio;
import kz.iitu.banker.logic.GameEngine;

public final class StatsWindow extends PixelWindow {
    private final GameEngine engine;
    private final CategoryAxis days = new CategoryAxis();
    private final BarChart<String, Number> bars = new BarChart<>(days, new NumberAxis(0, 100, 25));
    private final PieChart pie = new PieChart();
    private final Label trend = new Label();
    private final Label empty = new Label("Пока нет данных");
    private final VBox legend = new VBox(12);
    private final Button day = button("День"), week = button("Неделя");
    private boolean weekly;
    private int revision;

    public StatsWindow(GameEngine engine) {
        super("Статистика", 900, 615);
        this.engine = engine;
        bars.setAnimated(false);
        bars.setLegendVisible(false);
        bars.setCategoryGap(6);
        bars.setPrefHeight(198);
        days.setAutoRanging(false);
        pie.setAnimated(false);
        pie.setLegendVisible(false);
        pie.setLabelsVisible(false);
        pie.setPrefSize(235, 215);
        pie.setMinSize(235, 215);
        pie.setMaxSize(235, 215);
        day.setOnAction(e -> select(false));
        week.setOnAction(e -> select(true));
        HBox period = new HBox(12, heading("Структура решений"), day, week);
        period.setAlignment(Pos.CENTER_LEFT);
        HBox detail = new HBox(20, new StackPane(pie, empty), legend);
        detail.setAlignment(Pos.CENTER_LEFT);
        VBox body = new VBox(9, heading("Рискованность портфеля  /  по дням"), bars, trend,
                new Label("0 — безопаснее, 100 — риск выше. Учитываются нагрузка, доход, штрафы и нарушения."),
                period, detail);
        body.setPadding(new Insets(14));
        setCenter(body);
        addOnShown(() -> select(weekly));
        engine.activeProperty().addListener((o,a,b) -> { if (b == null) refresh(); });
        engine.dayProperty().addListener((o,a,b) -> refresh());
    }

    private static Label heading(String title) {
        Label label = new Label(title);
        label.getStyleClass().add("h2");
        return label;
    }

    private static Button button(String label) {
        Button b = new Button(label);
        b.getStyleClass().add("pixel-button");
        return b;
    }

    private void select(boolean weekSelected) {
        weekly = weekSelected;
        day.setDisable(!weekly);
        week.setDisable(weekly);
        refresh();
    }

    private void refresh() {
        if (!isShown()) return;
        int token = ++revision;
        engine.portfolio(weekly, result -> {
            if (token == revision && isShown()) display(result);
        });
    }

    private void display(Portfolio p) {
        int today = engine.dayProperty().get();
        bars.getData().clear();
        days.getCategories().clear();
        for (int d = 1; d <= today; d++) days.getCategories().add("" + d);
        var series = new XYChart.Series<String, Number>();
        Portfolio.Day last = null;
        trend.setText("День " + today + " • Нет одобренных заявок");
        for (var d : p.days()) {
            var point = new XYChart.Data<String, Number>("" + d.number(), d.risk());
            series.getData().add(point);
            String label = String.format("День %d • Одобрено %d • Риск %.1f", d.number(), d.approvals(), d.risk());
            point.nodeProperty().addListener((o,a,b) -> { if (b != null) Tooltip.install(b, new Tooltip(label)); });
            if (d.number() == today) {
                double diff = last == null ? 0 : d.risk() - last.risk();
                trend.setText(label + (last != null && last.number() == today - 1 ?
                    String.format("   %s %+.1f за день", diff > 0 ? "↑" : diff < 0 ? "↓" : "=", diff) : ""));
            }
            last = d;
        }
        bars.getData().add(series);
        String[] names = {"Одобрено верно", "Отклонено верно", "Одобрен опасный клиент", "Отказ надёжному клиенту"};
        String[] colors = {"#279855", "#3174d4", "#de493e", "#e9b124"};
        pie.getData().clear();
        empty.setVisible(p.total() == 0);
        legend.getChildren().setAll(heading("Всего решений  " + p.total()));
        for (int i = 0; i < 4; i++) {
            int n = p.counts().get(i);
            if (n > 0) {
                var slice = new PieChart.Data(names[i], n);
                pie.getData().add(slice);
                slice.getNode().setStyle("-fx-pie-color: " + colors[i]);
            }
            var square = new javafx.scene.shape.Rectangle(12, 12, javafx.scene.paint.Color.web(colors[i]));
            legend.getChildren().add(new HBox(8, square, new Label(names[i] + "   " + n
                    + (p.total() > 0 ? String.format("  %.1f%%", p.percent(i)) : ""))));
        }
    }
}
