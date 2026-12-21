package kz.iitu.banker;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import kz.iitu.banker.db.Database;
import kz.iitu.banker.db.SettingsDao;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.KeyBindings;
import kz.iitu.banker.ui.DesktopView;
import kz.iitu.banker.ui.Fonts;
import javafx.scene.image.Image;

/** Точка входа: открывает базу SQLite, создаёт движок и «монитор» с рабочим столом. */
public class Main extends Application {
    private Database db;
    private GameEngine engine;

    @Override
    public void start(Stage stage) {
        Fonts.load();
        try {
            db = new Database("banker.db");
        } catch (RuntimeException e) {
            // понятное сообщение вместо падения: например, база создана более новой версией игры
            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR,
                    e.getMessage(), javafx.scene.control.ButtonType.CLOSE);
            alert.setTitle("A receipt, please");
            alert.setHeaderText("Не удалось открыть базу данных");
            alert.showAndWait();
            Platform.exit();
            return;
        }
        SettingsDao settings = new SettingsDao(db);
        KeyBindings keys = new KeyBindings(settings);
        engine = new GameEngine(db);
        DesktopView desktop = new DesktopView(engine, settings, keys);

        StackPane root = new StackPane(new Group(desktop));
        root.setStyle("-fx-background-color: #05050e;");
        DoubleBinding scale = Bindings.createDoubleBinding(
                () -> Math.min(root.getWidth() / DesktopView.W, root.getHeight() / DesktopView.H),
                root.widthProperty(), root.heightProperty());
        desktop.scaleXProperty().bind(scale);
        desktop.scaleYProperty().bind(scale);

        Scene scene = new Scene(root, DesktopView.W, DesktopView.H);
        scene.getStylesheets().add(getClass().getResource("/css/style.css").toExternalForm());
        Image icon = new Image(getClass().getResourceAsStream("/images/icon.png"));
        stage.getIcons().add(icon);
        desktop.attach(scene);

        stage.setTitle("A receipt, please");
        javafx.scene.image.Image appIcon = kz.iitu.banker.ui.Assets.image("app_icon");
        if (appIcon != null) stage.getIcons().add(appIcon);
        stage.setMinWidth(960);
        stage.setMinHeight(540);
        stage.setScene(scene);
        stage.show();
        desktop.showIntro();
    }

    @Override
    public void stop() {
        if (engine != null) engine.shutdown(); // дождаться записи архива заявок
        if (db != null) db.close();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
