package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/** Статистика: пока только заготовка окна; диаграммы появятся на отдельном этапе. */
public final class StatsWindow extends PixelWindow {
    public StatsWindow() {
        super("Статистика", 520, 260);
        Label head = new Label("Аналитика банка");
        head.getStyleClass().add("h2");
        Label text = new Label("Первый рабочий день завершён, раздел открыт. Диаграммы рискованности портфеля и "
                + "структуры решений будут добавлены в одном из следующих обновлений. Решения игрока уже "
                + "сохраняются в базе данных, поэтому история не потеряется.");
        text.setWrapText(true);
        text.getStyleClass().add("body-text");
        VBox box = new VBox(12, head, text);
        box.setPadding(new Insets(16));
        box.getStyleClass().add("panel");
        setCenter(box);
    }
}
