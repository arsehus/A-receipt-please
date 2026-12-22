package kz.iitu.banker.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import kz.iitu.banker.logic.Difficulty;
import kz.iitu.banker.logic.Fmt;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.DocumentKind;
import kz.iitu.banker.model.Transaction;
import kz.iitu.banker.model.TxKind;

/** Окна документов клиента: выписка, справка о доходе, удостоверение личности. */
public final class DocumentWindows {
    private DocumentWindows() {}

    public static PixelWindow create(DocumentKind kind, Client c, int day, Runnable analyze, Runnable inspect) {
        return switch (kind) {
            case STATEMENT -> statement(c, day, analyze, inspect);
            case CERTIFICATE -> certificate(c);
            case ID_CARD -> idCard(c);
        };
    }

    private static Label label(String text, String... styles) {
        Label l = new Label(text);
        l.getStyleClass().addAll(styles);
        l.setWrapText(true);
        return l;
    }

    // ------------------------------------------------------------------ выписка

    private static PixelWindow statement(Client c, int day, Runnable analyze, Runnable inspect) {
        PixelWindow w = new PixelWindow("Выписка по счёту", 516, 508);
        VBox paper = new VBox(6);
        paper.getStyleClass().add("paper");

        HBox head = new HBox(label("АЛТЫН БАНК  |  ВЫПИСКА", "tiny"));
        head.getStyleClass().add("paper-head");
        var fields = new kz.iitu.banker.logic.StatementFields(c, day);
        paper.getChildren().add(head);
        for (var field : kz.iitu.banker.model.Inspection.Field.values())
            paper.getChildren().add(label(field.label + "   " + fields.printed(field), "tiny"));

        HBox cols = row("Дата", "Операция", "Сумма", "Остаток", "tiny", "muted");
        paper.getChildren().add(cols);

        VBox rows = new VBox(0);
        int i = 0;
        for (Transaction t : c.getStatement()) {
            HBox r = row(t.date(), Fmt.shorten(t.description(), 21), (t.amount() > 0 ? "+" : "") + Fmt.group(t.amount()),
                    Fmt.group(t.balanceAfter()), "tiny", colorOf(t.kind()));
            if (i++ % 2 == 1) r.getStyleClass().add("row-odd");
            rows.getChildren().add(r);
        }
        ScrollPane sp = new ScrollPane(rows);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(sp, Priority.ALWAYS);
        paper.getChildren().add(sp);

        if (Difficulty.statementSummary(day)) {
            paper.getChildren().add(label("Средний приход: " + Fmt.money(c.avgMonthlyIncome()) + " в мес.   Штрафов: "
                    + c.penaltyCount(), "tiny", "accent-text"));
        }
        if (day == 2) paper.getChildren().add(label("Сравните старый и новый платежи с доходом. Проверьте штрафы.", "tiny"));
        var analysis = new javafx.scene.control.Button("Анализ выписки");
        analysis.getStyleClass().add("pixel-button");
        analysis.setOnAction(e -> analyze.run());
        HBox tools = new HBox(10, analysis);
        if (day >= 3) tools.getChildren().add(StatementTools.lensButton(inspect));
        paper.getChildren().add(tools);
        w.setCenter(paper);
        return w;
    }

    private static String colorOf(TxKind k) {
        return switch (k) {
            case SALARY -> "good-text";
            case PENALTY -> "bad-text";
            case SUSPICIOUS -> "warn-text";
            case EXPENSE -> "plain";
        };
    }

    private static HBox row(String date, String desc, String amount, String balance, String size, String color) {
        HBox r = new HBox(6);
        r.setPadding(new Insets(2, 2, 2, 2));
        Label a = fixed(date, 44, size, color);
        Label b = fixed(desc, 172, size, color);
        Label c = fixed(amount, 99, size, color);
        Label d = fixed(balance, 99, size, color);
        c.setAlignment(Pos.CENTER_RIGHT);
        d.setAlignment(Pos.CENTER_RIGHT);
        r.getChildren().addAll(a, b, c, d);
        return r;
    }

    private static Label fixed(String text, double width, String size, String color) {
        Label l = new Label(text);
        l.getStyleClass().addAll(size, color);
        l.setMinWidth(width);
        l.setPrefWidth(width);
        l.setMaxWidth(width);
        return l;
    }

    // ------------------------------------------------------------------ справка о доходе

    private static PixelWindow certificate(Client c) {
        PixelWindow w = new PixelWindow("Справка о доходе", 270, 315);
        VBox paper = new VBox(7);
        paper.getStyleClass().add("paper");
        HBox head = new HBox(label("СПРАВКА О ДОХОДАХ", "tiny"));
        head.getStyleClass().add("paper-head");
        paper.getChildren().addAll(head,
                label("Выдана:", "tiny", "muted"), label(c.getFullName(), "tiny"),
                label("Место работы:", "tiny", "muted"), label(c.getCertEmployer(), "tiny"),
                label("Должность:", "tiny", "muted"), label(c.getProfession(), "tiny"),
                label("Среднемесячный доход:", "tiny", "muted"), label(Fmt.money(c.getCertIncome()), "h2"));

        Label stamp = label("ПЕЧАТЬ\nОТДЕЛ КАДРОВ", "tiny");
        stamp.setAlignment(Pos.CENTER);
        stamp.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        VBox stampBox = new VBox(stamp);
        stampBox.getStyleClass().add("stamp");
        stampBox.setMaxWidth(Region.USE_PREF_SIZE);
        stampBox.setRotate(-10);
        StackPane bottom = new StackPane(stampBox);
        bottom.setAlignment(Pos.CENTER_RIGHT);
        bottom.setPadding(new Insets(6, 4, 0, 0));
        paper.getChildren().add(bottom);
        w.setCenter(paper);
        return w;
    }

    // ------------------------------------------------------------------ удостоверение

    private static PixelWindow idCard(Client c) {
        PixelWindow w = new PixelWindow("Удостоверение", 250, 270);
        VBox paper = new VBox(8);
        paper.getStyleClass().add("paper");
        HBox head = new HBox(label("УДОСТОВЕРЕНИЕ ЛИЧНОСТИ", "tiny"));
        head.getStyleClass().add("paper-head");

        VBox photo = new VBox(new PixelAvatar(c.getAvatarSeed(), c.isFemale(), c.isVip(), 4));
        photo.setStyle("-fx-border-color: #141428; -fx-border-width: 2; -fx-background-color: #cfe3f5;");
        photo.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);

        VBox fields = new VBox(5,
                label("ФИО", "tiny", "muted"), label(c.getIdName(), "tiny"),
                label("Дата рождения", "tiny", "muted"), label(c.getIdBirthDate(), "tiny"),
                label("Номер", "tiny", "muted"), label(c.getIdNumber(), "tiny"),
                label("Действителен до", "tiny", "muted"), label(Fmt.ddmmyyyy(c.getIdExpiry()), "tiny"));
        HBox.setHgrow(fields, Priority.ALWAYS);
        fields.setMaxWidth(150);
        paper.getChildren().addAll(head, new HBox(10, photo, fields));
        w.setCenter(paper);
        return w;
    }
}
