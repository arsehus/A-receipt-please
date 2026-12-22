package kz.iitu.banker;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.scene.layout.Pane;
import kz.iitu.banker.ui.Splash;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import kz.iitu.banker.db.Database;
import kz.iitu.banker.db.SettingsDao;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.KeyBindings;
import kz.iitu.banker.ui.DesktopView;
import kz.iitu.banker.ui.Fonts;

/** Точка входа: открывает базу SQLite, создаёт движок и «монитор» с рабочим столом. */
public class Main extends Application {
    private Database db;
    private GameEngine engine;
    private DesktopView desktop;

    private String databasePath() throws java.io.IOException {
        String override = System.getProperty("receipt.db", System.getenv("RECEIPT_DB"));
        if (override != null && !override.isBlank()) return override;
        var folder = java.nio.file.Path.of(System.getProperty("user.home"), ".a-receipt-please");
        java.nio.file.Files.createDirectories(folder);
        return folder.resolve("banker.db").toString();
    }

    @Override
    public void start(Stage stage) {
        Fonts.load();
        try {
            db = new Database(databasePath());
        } catch (RuntimeException | java.io.IOException e) {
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
        desktop = new DesktopView(engine, settings, keys);

        StackPane monitor = new StackPane(desktop);
        monitor.setManaged(false);
        monitor.resize(DesktopView.W, DesktopView.H);
        Pane root = new Pane(monitor);
        monitor.layoutXProperty().bind(root.widthProperty().subtract(DesktopView.W).divide(2));
        monitor.layoutYProperty().bind(root.heightProperty().subtract(DesktopView.H).divide(2));
        root.setStyle("-fx-background-color: #05050e;");
        DoubleBinding scale = Bindings.createDoubleBinding(
                () -> Math.min(root.getWidth() / DesktopView.W, root.getHeight() / DesktopView.H),
                root.widthProperty(), root.heightProperty());
        monitor.scaleXProperty().bind(scale);
        monitor.scaleYProperty().bind(scale);

        Scene scene = new Scene(root, DesktopView.W, DesktopView.H);
        scene.getStylesheets().add(getClass().getResource("/css/style.css").toExternalForm());
        new Splash().play(monitor, scene, () -> {
            desktop.attach(scene);
            desktop.showIntro();
        });

        stage.setTitle("A receipt, please");
        javafx.scene.image.Image appIcon = kz.iitu.banker.ui.Assets.image("app_icon");
        if (appIcon != null) stage.getIcons().add(appIcon);
        stage.setMinWidth(960);
        stage.setMinHeight(540);
        stage.setScene(scene);
        stage.show();
    }

    @Override
    public void stop() {
        if (desktop != null) desktop.dispose();
        if (engine != null) engine.shutdown(); // дождаться записи архива заявок
        if (db != null) db.close();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
