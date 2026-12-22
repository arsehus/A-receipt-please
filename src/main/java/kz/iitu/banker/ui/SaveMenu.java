package kz.iitu.banker.ui;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import kz.iitu.banker.db.SaveDao.Entry;
import kz.iitu.banker.logic.Fmt;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.GameState.TutorialProgress;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Один список сохранений для запуска и настроек. Пока он открыт, смена стоит на паузе. */
final class SaveMenu extends StackPane {
    enum Mode { START, SAVE, LOAD }

    private final Pane layer;
    private final GameEngine engine;
    private final Tutorial tutorial;
    private final Mode mode;
    private final Runnable newGame;
    private final Consumer<TutorialProgress> loaded;
    private final Consumer<String> toast;
    private final boolean wasPaused;
    private final VBox body = new VBox(16);
    private final Label status = new Label();
    private final ListView<Entry> list = new ListView<>();
    private Runnable cancel;

    SaveMenu(Pane layer, GameEngine engine, Tutorial tutorial, Mode mode, Runnable newGame,
             Consumer<TutorialProgress> loaded, Consumer<String> toast) {
        this.layer = layer;
        this.engine = engine;
        this.tutorial = tutorial;
        this.mode = mode;
        this.newGame = newGame;
        this.loaded = loaded;
        this.toast = toast;
        wasPaused = engine.isPaused();
        setPrefSize(DesktopView.W, DesktopView.H);
        getStyleClass().add("dim");
        Label title = new Label(switch (mode) {
            case START -> "A RECEIPT, PLEASE";
            case SAVE -> "СОХРАНИТЬ ИГРУ";
            case LOAD -> "ЗАГРУЗИТЬ ИГРУ";
        });
        title.getStyleClass().add("title-text");
        HBox bar = new HBox(10, PixelArt.icon(PixelArt.LOGO, 2), title);
        bar.getStyleClass().add("title-bar");
        body.setPadding(new Insets(22));
        status.setWrapText(true);
        status.getStyleClass().add("bad-text");
        status.managedProperty().bind(status.textProperty().isNotEmpty());
        VBox box = new VBox(bar, body);
        box.getStyleClass().add("pixel-window");
        box.setMaxSize(620, USE_PREF_SIZE);
        getChildren().add(box);
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE && cancel != null && !body.isDisabled()) {
                e.consume();
                cancel.run();
            }
        });
    }

    void show() {
        engine.setPaused(true);
        layer.getChildren().add(this);
        if (mode == Mode.SAVE) showName();
        else showList();
    }

    private void close() {
        layer.getChildren().remove(this);
        engine.setPaused(wasPaused);
    }

    private void showName() {
        cancel = this::close;
        TextField name = new TextField("День " + engine.dayProperty().get() + " • " + Fmt.clock(engine.minuteProperty().get()));
        name.getStyleClass().add("save-name");
        name.setTextFormatter(new TextFormatter<>(change -> change.getControlNewText().length() <= 36 ? change : null));
        Button save = button("СОХРАНИТЬ", () -> run(engine.saveGame(name.getText(), tutorial.progress()), id -> {
            close();
            toast.accept("Игра сохранена");
        }));
        save.disableProperty().bind(name.textProperty().map(String::isBlank));
        name.setOnAction(e -> save.fire());
        body.getChildren().setAll(heading("Название сохранения"), name, new Label("Будет создано отдельное сохранение."),
                status, actions(save, button("ОТМЕНА", cancel)));
        name.requestFocus();
        name.selectAll();
    }

    private void showList() {
        boolean start = mode == Mode.START;
        cancel = start ? null : this::close;
        status.setText("");
        if (!list.getStyleClass().contains("save-list")) list.getStyleClass().add("save-list");
        list.setPlaceholder(new Label(start ? "Сохранений пока нет. Начните новую игру." : "Сохранений пока нет."));
        list.setFixedCellSize(60);
        list.setCellFactory(view -> new ListCell<>() {
            @Override protected void updateItem(Entry item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : String.format("%-38s%s%n%nДень %d   %s     Репутация %d / 100",
                        item.name(), item.date(), item.day(), Fmt.clock(item.minute()), item.reputation()));
            }
        });
        Entry previous = list.getSelectionModel().getSelectedItem();
        try {
            list.getItems().setAll(engine.saves());
        } catch (RuntimeException e) {
            status.setText("Не удалось прочитать список сохранений.");
        }
        list.setPrefHeight(list.getItems().isEmpty() ? 100 : Math.min(list.getItems().size(), 5) * 60 + 4);
        var selection = list.getSelectionModel();
        if (previous != null && list.getItems().contains(previous)) selection.select(previous);
        else selection.selectFirst();
        Button load = button("ЗАГРУЗИТЬ", () -> {
            Entry entry = selection.getSelectedItem();
            if (start) load(entry);
            else confirm(entry, false);
        });
        load.disableProperty().bind(selection.selectedItemProperty().isNull());
        Button remove = button("УДАЛИТЬ", () -> confirm(selection.getSelectedItem(), true));
        remove.disableProperty().bind(selection.selectedItemProperty().isNull());
        HBox buttons = start ? actions(button("НОВАЯ ИГРА", () -> {
            layer.getChildren().remove(this);
            newGame.run();
        }), load) : actions(load, remove, button("НАЗАД", cancel));
        body.getChildren().setAll(heading("Сохранения"), list, status, buttons);
        list.requestFocus();
    }

    private void confirm(Entry entry, boolean remove) {
        cancel = this::showList;
        status.setText("");
        Button yes = button(remove ? "УДАЛИТЬ" : "ЗАГРУЗИТЬ", () -> {
            if (remove) run(engine.deleteSave(entry.id()), unused -> showList());
            else load(entry);
        });
        body.getChildren().setAll(heading(remove ? "Удалить сохранение?" : "Загрузить сохранение?"),
                new Label("«" + entry.name() + "»"),
                new Label(remove ? "Восстановить его будет нельзя." : "Несохранённый прогресс будет потерян."),
                status, actions(yes, button("ОТМЕНА", cancel)));
        requestFocus();
    }

    private void load(Entry entry) {
        run(engine.loadGame(entry.id()), progress -> {
            layer.getChildren().remove(this);
            loaded.accept(progress);
        });
    }

    private <T> void run(CompletableFuture<T> task, Consumer<T> success) {
        body.setDisable(true);
        status.setText("");
        task.whenCompleteAsync((result, error) -> {
            body.setDisable(false);
            if (error == null) success.accept(result);
            else {
                error.printStackTrace();
                status.setText("Не удалось выполнить операцию. Проверьте файл базы данных.");
            }
        }, Platform::runLater);
    }

    private static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("h2");
        return label;
    }

    private static Button button(String text, Runnable action) {
        Button b = new Button(text);
        b.getStyleClass().add("pixel-button");
        b.setOnAction(e -> action.run());
        return b;
    }

    private static HBox actions(Button primary, Node... others) {
        primary.getStyleClass().add("btn-accent");
        HBox row = new HBox(12, primary);
        row.getChildren().addAll(others);
        row.setAlignment(Pos.CENTER_RIGHT);
        return row;
    }
}
