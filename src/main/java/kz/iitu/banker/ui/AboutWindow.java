package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;
import kz.iitu.banker.logic.GameConfig;

/**
 * «О игре»: одно окно с одной областью прокрутки (она появляется, только если текста больше, чем помещается).
 * Никаких вложенных панелей и вторых полос прокрутки.
 */
public final class AboutWindow extends PixelWindow {
    public AboutWindow() {
        super("О игре", 640, 520);

        int minutes = GameConfig.DAY_SECONDS / 60;
        VBox content = new VBox(8);
        content.getStyleClass().add("about-content");
        content.setPadding(new Insets(22, 28, 24, 28));

        Label title = new Label("A receipt, please");
        title.getStyleClass().add("h1");
        Label sub = new Label("Рабочая версия в разработке. Вдохновлена игрой Papers, Please.");
        sub.getStyleClass().addAll("body-text", "muted");
        sub.setWrapText(true);
        content.getChildren().addAll(title, sub);

        section(content, "Кто ты в игре",
                "Ты сотрудник кредитного отдела «Алтын Банка». За 30 рабочих дней нужно разбирать заявки на кредиты "
                        + "и рассрочки: изучать данные клиента, открывать документы и сверять их с приказами руководства.");
        section(content, "Как принимать решения",
                "У тебя всегда одна заявка. Изучи данные клиента, открой документы и реши: одобрить или отказать. "
                        + "Следующий клиент приходит сразу после решения, никакой очереди нет, а торопиться не нужно: "
                        + "важно правильное решение, а не количество. Выписка, справка о доходе и удостоверение "
                        + "открываются кнопками в окне «Заявки» по мере того, как в банке появляются новые документы и приказы.");
        section(content, "Репутация и деньги",
                "Кредит возвращается не сразу: через несколько игровых часов появится уведомление, вернул клиент "
                        + "деньги или нет. От результата зависит репутация, а от репутации - тон разговора в мессенджере. "
                        + "Ноль в конце смены означает увольнение. Капитал банка меняется только из-за VIP-клиентов, их легко узнать по золотой короне.");
        section(content, "Время и пауза",
                "Один рабочий день длится " + minutes + " минут реального времени (с 9:00 до 19:00). Кнопка с двумя "
                        + "вертикальными полосками на панели задач ставит игру на паузу, а треугольник возобновляет её. "
                        + "Во время паузы время стоит, а доступны только меню «Пуск», настройки и с третьего дня лупа.");
        section(content, "Управление",
                "Горячие клавиши можно посмотреть и изменить в окне «Управление» на рабочем столе. "
                        + "Тему оформления и анимации окон меняют в настройках (меню «Пуск»).");

        Label credits = new Label("Шрифт игры Press Start 2P, лицензия SIL Open Font License 1.1.");
        credits.getStyleClass().addAll("body-text", "muted");
        credits.setWrapText(true);
        VBox.setMargin(credits, new Insets(10, 0, 0, 0));
        content.getChildren().add(credits);

        ScrollPane scroll = new ScrollPane(content);
        scroll.getStyleClass().add("about-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        setCenter(scroll);
    }

    private static void section(VBox parent, String heading, String text) {
        Label h = new Label(heading);
        h.getStyleClass().add("about-heading");
        VBox.setMargin(h, new Insets(10, 0, 0, 0));
        Label body = new Label(text);
        body.getStyleClass().add("body-text");
        body.setWrapText(true);
        body.setMaxWidth(Double.MAX_VALUE);
        parent.getChildren().addAll(h, body);
    }
}
