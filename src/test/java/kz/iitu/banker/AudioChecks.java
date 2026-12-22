package kz.iitu.banker;

import javafx.application.Platform;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import java.nio.file.*;
import java.util.concurrent.*;

/** Декодирование в беззвучном режиме, без вмешательства в рабочую базу. */
public final class AudioChecks {
    public static void main(String[] args) throws Exception {
        Platform.startup(() -> {});
        try (var files = Files.list(Path.of("music pack"))) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                var result = new CompletableFuture<String>();
                var init = new FutureTask<MediaPlayer>(() -> {
                    Media media = new Media(path.toUri().toASCIIString());
                    MediaPlayer player = new MediaPlayer(media);
                    player.setMute(true);
                    media.setOnError(() -> result.complete(media.getError().toString()));
                    player.setOnError(() -> result.complete(player.getError().toString()));
                    player.currentTimeProperty().addListener((o,a,b) -> {
                        if (b.toMillis() > 100) result.complete("PASS " + media.getDuration());
                    });
                    player.play();
                    return player;
                });
                Platform.runLater(init);
                try {
                    var player = init.get(10,TimeUnit.SECONDS);
                    try { System.out.println(path + " " + result.get(8, TimeUnit.SECONDS)); }
                    finally { Platform.runLater(player::dispose); }
                } catch (Exception e) { System.out.println("FAIL " + path + " " + e); }
            }
        } finally { Platform.exit(); }
    }
}
