package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;

/** «О игре»: краткая инструкция и версия. */
public final class AboutWindow extends PixelWindow {
    public AboutWindow() {
        super("О игре", 500, 420);
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        Label title = new Label("БАНКИР  v0.1 (тест)");
        title.getStyleClass().add("h2");
        box.getChildren().add(title);
        String[] lines = {
                "Ты - сотрудник кредитного отдела «Алтын Банка». За 30 рабочих дней нужно разбирать заявки на кредиты и рассрочки.",
                "Сверяй выписку и документы клиента с приказами. Честных одобряй, остальным отказывай.",
                "Кредит возвращается не сразу: через несколько игровых часов шеф и коллеги сообщат, вернул клиент деньги или нет. От этого зависит репутация.",
                "Репутация определяет, как с тобой говорят в мессенджере: от уважения до насмешек.",
                "Каждые несколько дней приходят новые приказы и новые документы.",
                "VIP-клиенты (с золотой короной) - единственные, кто влияет на капитал банка.",
                "Один день = 10 минут реального времени (рабочий день 9:00-19:00).",
                "Шрифт Press Start 2P (лицензия SIL OFL). Горячие клавиши можно изменить в окне «Управление»."};
        for (String s : lines) {
            Label l = new Label(s);
            l.setWrapText(true);
            l.getStyleClass().add("tiny");
            l.setStyle("-fx-font-size: 9px;");
            box.getChildren().add(l);
        }
        ScrollPane sp = new ScrollPane(box);
        sp.setFitToWidth(true);
        VBox panel = new VBox(sp);
        panel.getStyleClass().add("panel");
        setCenter(panel);
    }
}
