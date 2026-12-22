package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.scene.canvas.Canvas;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import kz.iitu.banker.logic.*;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.Inspection.Field;

final class StatementTools {
    private StatementTools() {}

    static Button lensButton(Runnable action) {
        Canvas icon = new Canvas(22,22);
        var g = icon.getGraphicsContext2D();
        g.setFill(Color.web("#10245a"));
        g.fillRect(3,0,10,16);
        g.fillRect(0,3,16,10);
        for (int i = 12; i < 19; i+=2) g.fillRect(i,i,4,4);
        g.setFill(Color.web("#7cdbff"));
        g.fillRect(3,3,10,10);
        g.setFill(Color.WHITE);
        g.fillRect(5,5,5,2);
        g.fillRect(5,7,2,2);
        Button b = new Button("Лупа", icon);
        b.getStyleClass().add("pixel-button");
        b.setOnAction(e -> action.run());
        return b;
    }

    static PixelWindow lens(Client c, int day) {
        PixelWindow w = new PixelWindow("Лупа  /  сверка с реестром", 640, 420);
        var fields = new StatementFields(c, day);
        VBox body = new VBox(14, new Label("Выберите область выписки для увеличения"));
        body.setPadding(new Insets(16));
        TilePane grid = new TilePane(8,8);
        grid.setPrefColumns(3);
        VBox zoom = new VBox(14);
        zoom.getStyleClass().add("panel");
        zoom.setMinHeight(157);
        Label progress = new Label();
        Runnable refresh = () -> progress.setText("Проверено " +
                java.util.Arrays.stream(Field.values()).filter(c.inspection()::checked).count() + " / 6"
                + (c.inspection().detected() ? "   •   Обнаружено расхождение" : ""));
        refresh.run();
        for (Field f : Field.values()) {
            Button b = new Button(f.label);
            b.getStyleClass().add("pixel-button");
            b.setPrefSize(192, 38);
            if (c.inspection().checked(f)) b.setText("* " + f.label);
            b.setOnAction(e -> {
                c.inspection().inspect(f);
                grid.getChildren().forEach(n -> n.getStyleClass().remove("active"));
                b.getStyleClass().add("active");
                b.setText("* " + f.label);
                boolean match = fields.printed(f).equals(fields.registry(f));
                Label a = new Label(fields.printed(f)), ref = new Label(fields.registry(f));
                a.setStyle("-fx-font-size: 15px;");
                ref.setStyle("-fx-font-size: 15px;");
                Label result = new Label(match ? "Совпадает" : "Расхождение • " + f.label);
                result.getStyleClass().add(match ? "good-text" : "bad-text");
                zoom.getChildren().setAll(new Label("ВЫПИСКА   ×2"), a, new Label("РЕЕСТР БАНКА"), ref, result);
                refresh.run();
            });
            grid.getChildren().add(b);
        }
        body.getChildren().addAll(grid, zoom, progress);
        w.setCenter(body);
        return w;
    }

    static PixelWindow analysis(Client c) {
        PixelWindow w = new PixelWindow("Анализ  /  " + c.getFullName(), 710, 520);
        var a = StatementReport.of(c);
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        y.setLabel("тыс. ₸");
        var chart = new LineChart<String,Number>(x,y);
        chart.setAnimated(false);
        chart.setPrefHeight(245);
        chart.setMinHeight(220);
        String[] names = {"Приход", "Расход", "Остаток"};
        for (int i = 0; i < 3; i++) {
            var series = new XYChart.Series<String,Number>();
            series.setName(names[i]);
            for (var m : a.months()) {
                long amount = i == 0 ? m.in() : i == 1 ? m.out() : m.balance();
                series.getData().add(new XYChart.Data<>(String.format("%02d", m.number()), amount/1000.0));
            }
            chart.getData().add(series);
        }
        Label score = new Label("Возврат  " + (a.average() == 0 ? "нет дохода" : a.chance()+"%") + "   /   игровая оценка");
        score.getStyleClass().add("h2");
        String pti = a.average() == 0 ? "—" : String.format("%.1f%%", a.pti()*100);
        VBox data = new VBox(12, chart, score,
                new Label("За полгода  " + Fmt.money(a.totalIncome()) + "   •   В среднем  " + Fmt.money(a.average())),
                new Label("Доход " + (a.regular() ? "стабильный" : "нестабильный") + "   •   Штрафов  " + c.penaltyCount()),
                new Label("Расходы в месяц  " + Fmt.money(a.expenses()) + "   •   Обязательные  " + Fmt.money(a.fixed())),
                new Label("Старый платёж  " + Fmt.money(a.debt()) + "   •   Новый  " + Fmt.money(c.monthlyPayment())),
                new Label("Нагрузка с заявкой (PTI)  " + pti + "   •   Останется  " + Fmt.money(a.free())),
                new Label("Штрафы, нестабильность, высокая нагрузка и дефицит снижают оценку."));
        data.setPadding(new Insets(12));
        w.setCenter(data);
        return w;
    }
}
