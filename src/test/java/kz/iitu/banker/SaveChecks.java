package kz.iitu.banker;

import javafx.application.Platform;
import kz.iitu.banker.db.Database;
import kz.iitu.banker.db.Portfolio;
import kz.iitu.banker.db.SettingsDao;
import kz.iitu.banker.logic.GameEngine;
import kz.iitu.banker.logic.GameState.TutorialProgress;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.Sender;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Проверки на отдельном файле SQLite с перезапуском движка и повторным открытием соединения. */
public final class SaveChecks {
    private static <T> T fx(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        Platform.runLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        System.out.println("PASS " + message);
    }

    public static void main(String[] args) throws Exception {
        Path path = Files.createTempFile(Path.of("target"), "save-check-", ".db");
        Platform.startup(() -> {});
        try {
            run(path);
        } finally {
            Platform.exit();
            Files.deleteIfExists(path);
        }
    }

    private static void run(Path path) throws Exception {
        var tutorial = new TutorialProgress(4, 1, "Верно!", "");
        long first, second;
        Client original;
        int minute;
        try (Database db = new Database(path.toString())) {
            GameEngine game = fx(() -> new GameEngine(db));
            try {
                fx(() -> { game.newGame(); game.holdClock(true); return null; });
                game.flush();
                original = fx(() -> {
                    game.setPaused(true);
                    return game.activeProperty().get();
                });
                first = fx(() -> game.saveGame("Начало", null)).get(5, TimeUnit.SECONDS);
                second = fx(() -> {
                    game.markRead(Sender.NEWS);
                    game.setPaused(false);
                    game.decide(true);
                    game.setPaused(true);
                    return game.saveGame("После решения", tutorial);
                }).get(5, TimeUnit.SECONDS);
                minute = fx(() -> game.minuteProperty().get());
                check(game.saves().size() == 2 && game.saves().get(0).id() == second, "two independent saves, newest first");
                new SettingsDao(db).put("dark", "true");
                fx(() -> { game.newGame(); return null; });
                game.flush();
                check(Portfolio.read(db, 1, false).total() == 0 && game.saves().size() == 2, "new game keeps saves");
            } finally {
                fx(() -> { game.shutdown(); return null; });
            }
        }

        try (Database db = new Database(path.toString())) {
            GameEngine game = fx(() -> new GameEngine(db));
            try {
                var restored = fx(() -> game.loadGame(second)).get(5, TimeUnit.SECONDS);
                check(tutorial.equals(restored), "tutorial progress after restart");
                check(fx(() -> {
                    game.setPaused(false);
                    game.setPaused(true);
                    return game.activeProperty().get() != null && game.applicationNumberProperty().get() == 2
                            && game.minuteProperty().get() == minute && game.unreadProperty(Sender.NEWS).get() == 0;
                }), "saved during generation, next application shown once");
                check(Portfolio.read(db, 1, false).total() == 1, "decision archive restored");
                var tick = GameEngine.class.getDeclaredMethod("tick");
                tick.setAccessible(true);
                fx(() -> {
                    game.setPaused(false);
                    for (int i = 0; i < 330; i++) tick.invoke(game);
                    game.setPaused(true);
                    return null;
                });
                game.flush();
                try (var st = db.connection().createStatement();
                     var rows = st.executeQuery("SELECT outcome FROM application")) {
                    check(rows.next() && !"PENDING".equals(rows.getString(1)), "saved loan resolves");
                }
                fx(() -> game.loadGame(first)).get(5, TimeUnit.SECONDS);
                Client client = fx(() -> game.activeProperty().get());
                check(client.getId() == original.getId() && client.getTruth().equals(original.getTruth())
                        && client.getStatement().equals(original.getStatement())
                        && client.getIdExpiry().equals(original.getIdExpiry()), "original client, statement and documents");
                check(Portfolio.read(db, 1, false).total() == 0 && new SettingsDao(db).getBool("dark", false),
                        "earlier save restores archive independently of settings");
                fx(() -> {
                    game.setPaused(false);
                    game.decide(false);
                    game.setPaused(true);
                    return null;
                });
                game.flush();
                check(Portfolio.read(db, 1, false).total() == 1, "restored application can be decided");
                try (var st = db.connection().createStatement()) {
                    st.executeUpdate("DELETE FROM saved_client WHERE save_id = " + second);
                }
                try {
                    fx(() -> game.loadGame(second)).get(5, TimeUnit.SECONDS);
                    throw new AssertionError("corrupt save accepted");
                } catch (java.util.concurrent.ExecutionException expected) {
                    check(Portfolio.read(db, 1, false).total() == 1 && fx(() -> game.reputationProperty().get()) == 48,
                            "failed restore keeps current game");
                }
                game.deleteSave(second).get(5, TimeUnit.SECONDS);
                check(game.saves().size() == 1 && game.saves().get(0).id() == first, "delete only selected save");
            } finally {
                fx(() -> { game.shutdown(); return null; });
            }
        }
    }
}
