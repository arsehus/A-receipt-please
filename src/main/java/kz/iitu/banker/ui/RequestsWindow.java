package kz.iitu.banker.ui;

import javafx.collections.ListChangeListener;
import javafx.collections.SetChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import kz.iitu.banker.logic.Fmt;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.KeyAction;
import kz.iitu.banker.logic.KeyBindings;
import kz.iitu.banker.logic.Rule;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.DocumentKind;

import java.util.EnumMap;
import java.util.Map;

/** Главное окно геймплея: очередь клиентов, данные заявки, кнопки документов и решение. */
public final class RequestsWindow extends PixelWindow {
    private final GameEngine engine;
    private final DocHost host;
    private final KeyBindings keys;

    private final HBox queueStrip = new HBox(6);
    private final StackPane detailHolder = new StackPane();
    private final VBox ordersBox = new VBox(6);
    private final Label emptyLabel = new Label("Заявок пока нет.\n\nОжидайте следующего клиента...");
    private final Map<DocumentKind, Button> docButtons = new EnumMap<>(DocumentKind.class);

    public RequestsWindow(GameEngine engine, DocHost host, KeyBindings keys) {
        super("Заявки клиентов", 660, 560);
        this.engine = engine;
        this.host = host;
        this.keys = keys;

        // очередь
        VBox queuePanel = new VBox(4);
        queuePanel.getStyleClass().add("panel");
        Label qTitle = new Label("ОЧЕРЕДЬ");
        qTitle.getStyleClass().addAll("tiny", "muted");
        queueStrip.setAlignment(Pos.CENTER_LEFT);
        queueStrip.setMinHeight(74);
        queuePanel.getChildren().addAll(qTitle, queueStrip);

        // данные клиента
        emptyLabel.setWrapText(true);
        emptyLabel.setAlignment(Pos.CENTER);
        emptyLabel.getStyleClass().add("muted");
        detailHolder.setPrefWidth(394);
        detailHolder.setMinWidth(394);
        detailHolder.setMaxWidth(394);
        detailHolder.setAlignment(Pos.TOP_LEFT);
        VBox detailPanel = new VBox(detailHolder);
        detailPanel.getStyleClass().add("panel");
        HBox.setHgrow(detailPanel, Priority.NEVER);

        // приказы
        ScrollPane ordersScroll = new ScrollPane(ordersBox);
        ordersScroll.setFitToWidth(true);
        ordersScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox ordersPanel = new VBox(4);
        ordersPanel.getStyleClass().add("panel");
        Label oTitle = new Label("ПРИКАЗЫ");
        oTitle.getStyleClass().addAll("tiny", "muted");
        VBox.setVgrow(ordersScroll, Priority.ALWAYS);
        ordersPanel.getChildren().addAll(oTitle, ordersScroll);
        HBox.setHgrow(ordersPanel, Priority.ALWAYS);

        HBox middle = new HBox(8, detailPanel, ordersPanel);
        VBox.setVgrow(middle, Priority.ALWAYS);
        VBox root = new VBox(8, queuePanel, middle);
        root.setPadding(new Insets(8));
        setCenter(root);

        engine.queue().addListener((ListChangeListener<Client>) c -> rebuildQueue());
        engine.selectedProperty().addListener((o, a, b) -> {
            rebuildQueue();
            showClient(b);
        });
        engine.dayProperty().addListener((o, a, b) -> {
            rebuildOrders();
            showClient(engine.selectedProperty().get());
        });
        engine.stopList().addListener((ListChangeListener<String>) c -> rebuildOrders());
        host.openDocuments().addListener((SetChangeListener<DocumentKind>) c -> refreshDocButtons());

        rebuildQueue();
        showClient(null);
        rebuildOrders();
    }

    // ------------------------------------------------------------------ действия

    public void approve() {
        engine.decide(engine.selectedProperty().get(), true);
    }

    public void deny() {
        engine.decide(engine.selectedProperty().get(), false);
    }

    public Node docAnchor(DocumentKind kind) {
        Button b = docButtons.get(kind);
        return b != null ? b : this;
    }

    /** Перерисовать карточку (после смены раскладки клавиш). */
    public void refresh() {
        showClient(engine.selectedProperty().get());
    }

    // ------------------------------------------------------------------ очередь

    private void rebuildQueue() {
        queueStrip.getChildren().clear();
        if (engine.queue().isEmpty()) {
            Label l = new Label("пусто");
            l.getStyleClass().addAll("tiny", "muted");
            queueStrip.getChildren().add(l);
            return;
        }
        for (Client c : engine.queue()) {
            VBox card = new VBox(3);
            card.getStyleClass().add("queue-card");
            if (c == engine.selectedProperty().get()) card.getStyleClass().add("selected");
            if (c.isVip()) card.getStyleClass().add("vip");
            String surname = c.getFullName().split(" ")[0];
            Label name = new Label(Fmt.shorten(surname, 9));
            name.getStyleClass().add("tiny");
            Label sum = new Label(Fmt.shortMoney(c.getAmount()));
            sum.getStyleClass().addAll("tiny", "muted");
            card.getChildren().addAll(new PixelAvatar(c.getAvatarSeed(), c.isFemale(), c.isVip(), 2), name, sum);
            card.setOnMouseClicked(e -> engine.select(c));
            queueStrip.getChildren().add(card);
        }
    }

    // ------------------------------------------------------------------ карточка клиента

    private void showClient(Client c) {
        detailHolder.getChildren().clear();
        docButtons.clear();
        if (c == null) {
            detailHolder.getChildren().add(emptyLabel);
            return;
        }
        VBox box = new VBox(8);

        Label name = new Label(c.getFullName());
        name.getStyleClass().add("h2");
        name.setWrapText(true);
        Label ageLine = new Label("Родился: " + c.getBirthDate() + " (" + c.getAge() + ")");
        ageLine.getStyleClass().addAll("tiny", "muted");
        VBox who = new VBox(6, name, ageLine);
        if (c.isVip()) {
            Label vip = new Label("VIP-КЛИЕНТ");
            vip.getStyleClass().add("vip-badge");
            who.getChildren().add(vip);
        }
        HBox header = new HBox(12, new PixelAvatar(c.getAvatarSeed(), c.isFemale(), c.isVip(), 6), who);
        header.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(who, Priority.ALWAYS);

        VBox info = new VBox(5,
                field("РАБОТА", c.getProfession() + ", " + c.getEmployer()),
                field("СОСТОЯНИЕ", c.getFinancialState()),
                field("ЦЕЛЬ", c.getReason()),
                field("СИТУАЦИЯ", c.getLifeSituation()));

        Label prod = new Label(c.getProduct().label().toUpperCase() + "  " + Fmt.money(c.getAmount()));
        prod.getStyleClass().add("h2");
        Label terms = new Label("Срок: " + c.getTermMonths() + " мес.   Платёж: " + Fmt.money(c.monthlyPayment()) + "/мес.");
        terms.getStyleClass().add("tiny");
        terms.setWrapText(true);
        VBox product = new VBox(5, prod, terms);
        product.getStyleClass().add("panel-flat");

        HBox docs = new HBox(6);
        for (DocumentKind kind : DocumentKind.values()) {
            if (!engine.isUnlocked(kind)) continue;
            Button b = new Button(kind.shortLabel() + hint(kindAction(kind)));
            b.getStyleClass().add("pixel-button");
            b.setStyle("-fx-font-size: 11px; -fx-padding: 6 8;");
            b.setFocusTraversable(false);
            b.setOnAction(e -> host.toggleDocument(kind, b));
            docButtons.put(kind, b);
            docs.getChildren().add(b);
        }
        refreshDocButtons();

        Button approve = new Button("ОДОБРИТЬ" + hint(KeyAction.APPROVE));
        approve.getStyleClass().addAll("pixel-button", "btn-good");
        approve.setFocusTraversable(false);
        approve.setPrefWidth(185);
        approve.setOnAction(e -> approve());
        Button deny = new Button("ОТКАЗАТЬ" + hint(KeyAction.DENY));
        deny.getStyleClass().addAll("pixel-button", "btn-bad");
        deny.setFocusTraversable(false);
        deny.setPrefWidth(185);
        deny.setOnAction(e -> deny());
        HBox decision = new HBox(10, approve, deny);

        box.getChildren().addAll(header, info, product, docs, decision);
        detailHolder.getChildren().add(box);
    }

    private KeyAction kindAction(DocumentKind kind) {
        return switch (kind) {
            case STATEMENT -> KeyAction.STATEMENT;
            case CERTIFICATE -> KeyAction.CERTIFICATE;
            case ID_CARD -> KeyAction.ID_CARD;
        };
    }

    private String hint(KeyAction a) {
        String k = keys.get(a).getName();
        return " [" + (k.length() > 5 ? k.substring(0, 5) : k) + "]";
    }

    private VBox field(String key, String value) {
        Label k = new Label(key);
        k.getStyleClass().addAll("tiny", "muted");
        Label v = new Label(value);
        v.setWrapText(true);
        v.setMaxWidth(370);
        return new VBox(1, k, v);
    }

    private void refreshDocButtons() {
        for (Map.Entry<DocumentKind, Button> e : docButtons.entrySet()) {
            boolean open = host.openDocuments().contains(e.getKey());
            e.getValue().getStyleClass().remove("active");
            if (open) e.getValue().getStyleClass().add("active");
        }
    }

    // ------------------------------------------------------------------ приказы

    private void rebuildOrders() {
        ordersBox.getChildren().clear();
        for (Rule r : engine.activeRules()) {
            Label t = new Label("№" + r.id() + " " + r.title());
            t.getStyleClass().addAll("tiny", "accent-text");
            Label d = new Label(r.description());
            d.getStyleClass().add("tiny");
            d.setWrapText(true);
            ordersBox.getChildren().add(new VBox(2, t, d));
        }
        if (!engine.stopList().isEmpty()) {
            Label t = new Label("СТОП-ЛИСТ СЕГОДНЯ");
            t.getStyleClass().addAll("tiny", "bad-text");
            VBox list = new VBox(2, t);
            for (String n : engine.stopList()) {
                Label l = new Label(n);
                l.getStyleClass().add("tiny");
                l.setWrapText(true);
                list.getChildren().add(l);
            }
            ordersBox.getChildren().add(list);
        }
    }
}
