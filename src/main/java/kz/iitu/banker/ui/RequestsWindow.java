package kz.iitu.banker.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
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
import javafx.util.Duration;
import kz.iitu.banker.logic.DecisionEvent;
import kz.iitu.banker.logic.Difficulty;
import kz.iitu.banker.logic.Fmt;
import kz.iitu.banker.logic.GameConfig;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.KeyAction;
import kz.iitu.banker.logic.KeyBindings;
import kz.iitu.banker.logic.Rule;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.DocumentKind;

import java.util.EnumMap;
import java.util.Map;

/** Главное окно геймплея: одна активная заявка, кнопки документов, приказы и решение. Очереди нет. */
public final class RequestsWindow extends PixelWindow {
    private final GameEngine engine;
    private final DocHost host;
    private final KeyBindings keys;

    private final StackPane detailHolder = new StackPane();
    private final VBox ordersPanel = new VBox(8);
    private final Label emptyLabel = new Label();
    /** Штамп «ОДОБРЕНО/ОТКАЗАНО» поверх карточки на время короткой анимации между заявками. */
    private final Label stamp = new Label();
    private Timeline stampAnim;
    private Timeline cardAnim;
    private final Map<DocumentKind, Button> docButtons = new EnumMap<>(DocumentKind.class);
    /** Обучение временно запрещает решения, пока игрок читает подсказки. */
    private final BooleanProperty decisionLocked = new SimpleBooleanProperty(false);
    // элементы текущей карточки (нужны обучению, чтобы подсветить их); пересоздаются вместе с карточкой
    private Node cardNode;
    private Node productNode;
    private Node decisionNode;
    private Node lockedDocNode;
    private Node ordersNode;

    public RequestsWindow(GameEngine engine, DocHost host, KeyBindings keys) {
        super("Заявки клиентов", 650, 505);
        this.engine = engine;
        this.host = host;
        this.keys = keys;

        // данные клиента
        emptyLabel.setWrapText(true);
        stamp.getStyleClass().add("decision-stamp");
        stamp.setMouseTransparent(true);
        stamp.setVisible(false);
        stamp.setRotate(-10);
        StackPane.setAlignment(stamp, Pos.CENTER);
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
        ordersNode = ordersPanel;
        ordersPanel.setMinWidth(0);
        ordersPanel.setPrefWidth(192);
        ordersPanel.getStyleClass().add("panel");
        HBox.setHgrow(ordersPanel, Priority.ALWAYS);

        HBox middle = new HBox(8, detailPanel, ordersPanel);
        VBox.setVgrow(middle, Priority.ALWAYS);
        VBox root = new VBox(8, middle);
        root.setPadding(new Insets(8));
        setCenter(root);

        engine.activeProperty().addListener((o, a, b) -> onActiveChanged(b));
        engine.lastDecisionProperty().addListener((o, a, e) -> showStamp(e));
        engine.runningProperty().addListener((o, a, b) -> {
            if (!b) showClient(null);
        });
        engine.dayProperty().addListener((o, a, b) -> rebuildOrders());
        engine.stopList().addListener((ListChangeListener<String>) c -> rebuildOrders());
        host.openDocuments().addListener((SetChangeListener<DocumentKind>) c -> refreshDocButtons());

        showClient(null);
        rebuildOrders();
    }

    // ------------------------------------------------------------------ действия

    public void approve() {
        if (!decisionLocked.get()) engine.decide(true);
    }

    public void deny() {
        if (!decisionLocked.get()) engine.decide(false);
    }

    /** Закрывает/открывает кнопки решения (используется обучением). */
    public void setDecisionLocked(boolean locked) {
        decisionLocked.set(locked);
    }

    public boolean isDecisionLocked() { return decisionLocked.get(); }

    // якоря для подсветки в обучении (null, если соответствующего элемента сейчас нет)
    public Node cardAnchor() { return cardNode; }
    public Node productAnchor() { return productNode; }
    public Node decisionAnchor() { return decisionNode; }
    public Node lockedDocAnchor() { return lockedDocNode; }
    public Node ordersAnchor() { return ordersNode; }

    public Node docAnchor(DocumentKind kind) {
        Button b = docButtons.get(kind);
        return b != null ? b : this;
    }

    /** Перерисовать карточку (после смены раскладки клавиш). */
    public void refresh() {
        showClient(engine.activeProperty().get());
    }

    // ------------------------------------------------------------------ смена заявки

    private void onActiveChanged(Client next) {
        if (next != null) {
            showClient(next);
            if (PixelWindow.animations && !detailHolder.getChildren().isEmpty()) {
                Node card = detailHolder.getChildren().get(0);
                if (cardAnim != null) cardAnim.stop();
                card.setOpacity(0);
                cardAnim = new Timeline(new KeyFrame(Duration.millis(160), new KeyValue(card.opacityProperty(), 1, Interpolator.EASE_OUT)));
                cardAnim.play();
            }
        } else if (engine.isRunning()) {
            // решение принято: прежняя карточка остаётся под штампом, пока готовится следующая заявка
            for (Node n : detailHolder.getChildren()) if (n != stamp) n.setDisable(true);
        } else {
            showClient(null);
        }
    }

    private void showStamp(DecisionEvent e) {
        if (stampAnim != null) stampAnim.stop();
        if (e == null || !PixelWindow.animations) {
            stamp.setVisible(false);
            return;
        }
        stamp.setText(e.approved() ? "ОДОБРЕНО" : "ОТКАЗАНО");
        stamp.getStyleClass().removeAll("stamp-approve", "stamp-deny");
        stamp.getStyleClass().add(e.approved() ? "stamp-approve" : "stamp-deny");
        stamp.setVisible(true);
        stamp.setOpacity(0);
        stamp.setScaleX(1.5);
        stamp.setScaleY(1.5);
        int total = GameConfig.DECISION_PAUSE_MS;
        stampAnim = new Timeline(
                new KeyFrame(Duration.millis(110),
                        new KeyValue(stamp.opacityProperty(), 1, Interpolator.EASE_OUT),
                        new KeyValue(stamp.scaleXProperty(), 1, Interpolator.EASE_OUT),
                        new KeyValue(stamp.scaleYProperty(), 1, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(total - 120), new KeyValue(stamp.opacityProperty(), 1)),
                new KeyFrame(Duration.millis(total), new KeyValue(stamp.opacityProperty(), 0)));
        stampAnim.setOnFinished(ev -> stamp.setVisible(false));
        stampAnim.play();
    }

    // ------------------------------------------------------------------ карточка клиента

    private void showClient(Client c) {
        docButtons.clear();
        cardNode = productNode = decisionNode = lockedDocNode = null;
        if (c == null) {
            emptyLabel.setText(engine.isRunning()
                    ? "Подготовка следующей заявки..."
                    : "Заявок нет.\n\nСмена не идёт.");
            detailHolder.getChildren().setAll(emptyLabel, stamp);
            return;
        }
        VBox box = new VBox(12);

        Label name = new Label(c.getFullName());
        name.getStyleClass().add("h2");
        name.setWrapText(true);
        Label number = new Label("ЗАЯВКА № " + engine.applicationNumberProperty().get());
        number.getStyleClass().addAll("tiny", "accent-text");
        Label ageLine = new Label("Рождение  " + c.getBirthDate() + " (" + c.getAge() + ")");
        ageLine.getStyleClass().addAll("tiny", "muted");
        VBox who = new VBox(6, number, name, ageLine);
        if (c.isVip()) {
            Label vip = new Label("VIP-КЛИЕНТ");
            vip.getStyleClass().add("vip-badge");
            who.getChildren().add(vip);
        }
        HBox header = new HBox(12, new PixelAvatar(c.getAvatarSeed(), c.isFemale(), c.isVip(), 6), who);
        header.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(who, Priority.ALWAYS);

        VBox info = new VBox(10,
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
        if (Difficulty.declaredIncomeShown(engine.dayProperty().get())) {
            // пока выписки нет, доход указан в анкете со слов клиента; нагрузка показана как базовое понятие
            long income = Math.max(1, c.getMonthlyIncome());
            Label incomeLine = new Label("Доход (со слов клиента): " + Fmt.money(c.getMonthlyIncome()) + "/мес.");
            incomeLine.getStyleClass().add("tiny");
            incomeLine.setWrapText(true);
            long share = Math.round(c.monthlyPayment() * 100.0 / income);
            Label load = new Label("Платёж = " + share + "% дохода (лимит приказа №1 - 40%)");
            load.getStyleClass().addAll("tiny", "accent-text");
            load.setWrapText(true);
            product.getChildren().addAll(incomeLine, load);
        }

        if (engine.dayProperty().get() >= 2) {
            Label declared = new Label("Заявлено  " + Fmt.money(c.getMonthlyIncome()) + " / мес.");
            declared.getStyleClass().add("tiny");
            product.getChildren().add(declared);
        }

        HBox docs = new HBox(6);
        for (DocumentKind kind : DocumentKind.values()) {
            if (!engine.isUnlocked(kind)) continue;
            Button b = new Button(kind.shortLabel() + hint(kindAction(kind)));
            b.getStyleClass().add("pixel-button");
            b.setStyle("-fx-font-size: 8px; -fx-padding: 8 5;");
            b.setFocusTraversable(false);
            b.setOnAction(e -> host.toggleDocument(kind, b));
            docButtons.put(kind, b);
            docs.getChildren().add(b);
        }
        // выписка открывается позже: показываем её закрытой, а не активной
        for (DocumentKind kind : DocumentKind.values()) {
            if (kind == DocumentKind.STATEMENT && !engine.isUnlocked(kind)) {
                Button locked = new Button(kind.shortLabel() + " (со " + kind.unlockDay() + "-го дня)");
                locked.getStyleClass().add("pixel-button");
                locked.setStyle("-fx-font-size: 8px; -fx-padding: 8 5;");
                locked.setFocusTraversable(false);
                locked.setDisable(true);
                lockedDocNode = locked;
                docs.getChildren().add(locked);
            }
        }
        refreshDocButtons();

        Button approve = new Button("ОДОБРИТЬ" + hint(KeyAction.APPROVE));
        approve.getStyleClass().addAll("pixel-button", "btn-good");
        approve.setFocusTraversable(false);
        approve.setPrefWidth(185);
        approve.setOnAction(e -> approve());
        approve.disableProperty().bind(decisionLocked);
        Button deny = new Button("ОТКАЗАТЬ" + hint(KeyAction.DENY));
        deny.getStyleClass().addAll("pixel-button", "btn-bad");
        deny.setFocusTraversable(false);
        deny.setPrefWidth(185);
        deny.setOnAction(e -> deny());
        deny.disableProperty().bind(decisionLocked);
        HBox decision = new HBox(10, approve, deny);

        box.getChildren().addAll(header, info, product, docs, decision);
        cardNode = box;
        productNode = product;
        decisionNode = decision;
        detailHolder.getChildren().setAll(box, stamp);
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
        return new VBox(4, k, v);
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
        VBox ordersBox = new VBox(12);
        ordersBox.setFillWidth(true);
        ScrollPane ordersScroll = new ScrollPane(ordersBox);
        ordersScroll.setFitToWidth(true);
        ordersScroll.setMinWidth(0);
        ordersScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(ordersScroll, Priority.ALWAYS);
        Label oTitle = new Label("ПРИКАЗЫ  /  ДЕНЬ " + engine.dayProperty().get());
        oTitle.getStyleClass().addAll("tiny", "muted");
        ordersPanel.getChildren().setAll(oTitle);
        for (Rule r : engine.activeRules()) {
            Label t = new Label("№" + r.unlockDay() + " " + r.title());
            t.getStyleClass().addAll("tiny", "accent-text");
            t.setWrapText(true);
            Label d = new Label(r.description());
            d.getStyleClass().add("tiny");
            d.setWrapText(true);
            VBox entry = new VBox(6, t, d);
            if (r.unlockDay() == engine.dayProperty().get()) {
                entry.getStyleClass().add("panel-flat");
                entry.setMinHeight(VBox.USE_PREF_SIZE);
                ordersPanel.getChildren().add(entry);
            } else ordersBox.getChildren().add(0, entry);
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
            ordersBox.getChildren().add(0, list);
        }
        ordersPanel.getChildren().add(ordersScroll);
    }
}
