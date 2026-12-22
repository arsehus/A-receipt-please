package kz.iitu.banker.ui;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.model.ChatMessage;
import kz.iitu.banker.model.ReputationTier;
import kz.iitu.banker.model.Sender;

import java.util.EnumMap;
import java.util.Map;

/** Мессенджер: шеф, коллеги и новости. Вверху - репутация, которая задаёт тон всех разговоров. */
public final class MessengerWindow extends PixelWindow {
    private final GameEngine engine;
    private final VBox messagesBox = new VBox(10);
    private final ScrollPane scroll = new ScrollPane(messagesBox);
    private final Map<Sender, HBox> contacts = new EnumMap<>(Sender.class);
    private Sender current = Sender.NEWS;
    private final Region repFill = new Region();
    private final Label repText = new Label();
    private final Label repTitle = new Label();

    public MessengerWindow(GameEngine engine) {
        super("Мессенджер", 780, 520);
        this.engine = engine;

        // список контактов
        VBox contactList = new VBox(2);
        contactList.getStyleClass().add("panel");
        contactList.setPrefWidth(274);
        contactList.setMinWidth(274);
        for (Sender s : Sender.values()) {
            HBox row = contactRow(s);
            contacts.put(s, row);
            contactList.getChildren().add(row);
        }

        // репутация
        Label repLabel = new Label("РЕПУТАЦИЯ");
        repLabel.getStyleClass().addAll("tiny", "muted");
        StackPane track = new StackPane(repFill);
        track.getStyleClass().add("rep-track");
        track.setAlignment(Pos.CENTER_LEFT);
        track.setPrefSize(204, 18);
        track.setMaxSize(204, 18);
        repFill.setMaxHeight(14);
        repFill.setMinHeight(14);
        repText.getStyleClass().add("tiny");
        repTitle.getStyleClass().add("tiny");
        VBox repBox = new VBox(4, repLabel, new HBox(10, track, repText), repTitle);
        repBox.getStyleClass().add("panel");

        messagesBox.setPadding(new Insets(6));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox chatPanel = new VBox(scroll);
        chatPanel.getStyleClass().add("panel");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox.setVgrow(chatPanel, Priority.ALWAYS);

        VBox right = new VBox(8, repBox, chatPanel);
        HBox.setHgrow(right, Priority.ALWAYS);
        HBox root = new HBox(8, contactList, right);
        root.setPadding(new Insets(8));
        setCenter(root);

        engine.reputationProperty().addListener((o, a, b) -> updateReputation());
        engine.messages().addListener((ListChangeListener<ChatMessage>) ch -> {
            while (ch.next()) {
                if (ch.wasAdded()) {
                    for (ChatMessage m : ch.getAddedSubList()) onMessage(m);
                } else if (ch.wasRemoved()) {
                    showSender(current);
                }
            }
        });
        addOnShown(() -> {
            showSender(engine.unreadProperty(Sender.NEWS).get() > 0 ? Sender.NEWS : current);
            updateReputation();
        });
        updateReputation();
        showSender(current);
    }

    private HBox contactRow(Sender s) {
        Node avatar = s == Sender.NEWS ? PixelArt.icon(PixelArt.INFO, 3)
                : new PixelAvatar(s);
        Label name = new Label(s.displayName());
        name.getStyleClass().add("tiny");
        Label role = new Label(s.role());
        role.getStyleClass().addAll("tiny", "muted");
        Label badge = new Label();
        badge.getStyleClass().add("badge");
        badge.visibleProperty().bind(engine.unreadProperty(s).greaterThan(0));
        badge.managedProperty().bind(badge.visibleProperty());
        badge.textProperty().bind(javafx.beans.binding.Bindings.createStringBinding(
                () -> engine.unreadProperty(s).get() > 99 ? "99+" : String.valueOf(engine.unreadProperty(s).get()),
                engine.unreadProperty(s)));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(8, avatar, new VBox(3, name, role), spacer, badge);
        row.getStyleClass().add("contact");
        row.setOnMouseClicked(e -> showSender(s));
        return row;
    }

    private void onMessage(ChatMessage m) {
        if (!engine.isRunning()) return; // восстановление истории при загрузке
        if (isShown() && m.sender() == current) {
            if (messagesBox.getChildren().get(0) instanceof Label) messagesBox.getChildren().clear();
            messagesBox.getChildren().add(bubble(m));
            engine.markRead(current);
            scrollDown();
        }
    }

    private void showSender(Sender s) {
        current = s;
        for (Map.Entry<Sender, HBox> e : contacts.entrySet()) {
            e.getValue().getStyleClass().remove("selected");
            if (e.getKey() == s) e.getValue().getStyleClass().add("selected");
        }
        messagesBox.getChildren().clear();
        for (ChatMessage m : engine.messages()) {
            if (m.sender() == s) messagesBox.getChildren().add(bubble(m));
        }
        if (messagesBox.getChildren().isEmpty()) {
            Label l = new Label("Сообщений пока нет.");
            l.getStyleClass().addAll("tiny", "muted");
            messagesBox.getChildren().add(l);
        }
        if (isShown() || !engine.isRunning()) engine.markRead(s);
        scrollDown();
    }

    private VBox bubble(ChatMessage m) {
        Label head = new Label(m.sender().displayName() + "  |  день " + m.day() + ", " + m.time());
        head.getStyleClass().add("tiny");
        head.setStyle("-fx-text-fill: " + m.sender().color() + ";");
        Label text = new Label(m.text());
        text.setWrapText(true);
        text.setMaxWidth(340);
        text.getStyleClass().add("tiny");
        text.setStyle("-fx-font-size: 9px; -fx-line-spacing: 4px;");
        VBox b = new VBox(8, head, text, new Label("Репутация " + String.format("%+d", m.delta())));
        b.getStyleClass().add("bubble");
        b.setMaxWidth(370);
        VBox wrap = new VBox(b);
        wrap.setAlignment(Pos.CENTER_LEFT);
        return wrap;
    }

    private void scrollDown() {
        Platform.runLater(() -> scroll.setVvalue(1.0));
    }

    private void updateReputation() {
        int rep = engine.reputationProperty().get();
        ReputationTier tier = ReputationTier.of(rep);
        repFill.setPrefWidth(Math.max(2, rep * 2.0));
        repFill.setMinWidth(Math.max(2, rep * 2.0));
        repFill.setMaxWidth(Math.max(2, rep * 2.0));
        repFill.getStyleClass().removeAll("rep-fill-high", "rep-fill-mid", "rep-fill-low");
        repFill.getStyleClass().add(switch (tier) {
            case HIGH -> "rep-fill-high";
            case MID -> "rep-fill-mid";
            case LOW -> "rep-fill-low";
        });
        repText.setText(rep + "/100");
        repTitle.setText("Статус: " + tier.title());
    }
}
