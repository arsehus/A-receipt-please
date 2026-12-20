package kz.iitu.banker.ui;

import javafx.beans.property.SimpleStringProperty;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import kz.iitu.banker.db.SettingsDao;

import javax.sound.sampled.*;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Один плеер на рабочий стол. Тихие двухтоновые сигналы работают и без музыки. */
final class Sound {
    final List<Path> tracks = Assets.files("music pack", "mp3|m4a|wav|aif|aiff");
    final SimpleStringProperty status = new SimpleStringProperty("");
    private final ExecutorService signals = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "notification");
        thread.setDaemon(true);
        return thread;
    });
    private MediaPlayer player;
    private boolean started, enabled;
    private int track;
    private double volume;
    private volatile double effects;

    Sound(SettingsDao settings) {
        enabled = settings.getBool("music", true);
        String file = settings.get("track", "Takeshi Abo - LEASE.mp3");
        for (int i = 0; i < tracks.size(); i++)
            if (tracks.get(i).getFileName().toString().equals(file)) track = i;
        volume = level(settings, "volume", .20);
        effects = level(settings, "effects", .25);
        if (tracks.isEmpty()) status.set("Нет файлов в music pack");
    }

    private static double level(SettingsDao settings, String key, double fallback) {
        try {
            double v = Double.parseDouble(settings.get(key, ""));
            return v >= 0 && v <= 1 ? v : fallback;
        } catch (NumberFormatException ex) { return fallback; }
    }

    int index() { return track; }
    boolean enabled() { return enabled; }
    double volume() { return volume; }
    double effects() { return effects; }
    void effects(double v) { effects = v; }
    void volume(double v) {
        volume = v;
        if (player != null) player.setVolume(v);
    }

    void start() {
        if (started) return;
        started = true;
        enable(enabled);
    }

    void select(int index) {
        if (index == track || index < 0) return;
        dispose();
        track = index;
        status.set("");
        enable(enabled);
    }

    void enable(boolean value) {
        enabled = value;
        if (!started || tracks.isEmpty()) return;
        if (!enabled) {
            if (player != null) player.pause();
            return;
        }
        try {
            if (player == null) {
                Media media = new Media(tracks.get(track).toUri().toASCIIString());
                MediaPlayer next = new MediaPlayer(media);
                player = next;
                media.setOnError(() -> fail(next));
                next.setOnError(() -> fail(next));
                next.setVolume(volume);
                next.setCycleCount(MediaPlayer.INDEFINITE);
            }
            player.play();
        } catch (RuntimeException | LinkageError e) {
            fail(player);
        }
    }

    private void fail(MediaPlayer source) {
        if (source != player) return;
        dispose();
        status.set("Ошибка воспроизведения. Выберите другой трек или MP3.");
    }

    void notify(boolean message) {
        if (effects <= 0 || signals.isShutdown()) return;
        signals.execute(() -> {
            AudioFormat format = new AudioFormat(22050, 16, 1, true, false);
            try (SourceDataLine out = AudioSystem.getSourceDataLine(format)) {
                out.open(format);
                out.start();
                for (int hz : message ? new int[]{880, 1175} : new int[]{659, 494}) {
                    byte[] data = new byte[3968];
                    for (int i = 0; i < data.length / 2; i++) {
                        double amp = Math.sin(2 * Math.PI * i / data.length) * effects * 7000;
                        short wave = (short)(amp * Math.sin(2 * Math.PI * hz * i / 22050));
                        data[2*i] = (byte)wave;
                        data[2*i+1] = (byte)(wave >> 8);
                    }
                    out.write(data, 0, data.length);
                }
                out.drain();
            } catch (LineUnavailableException | IllegalArgumentException ignored) {
                // Игра доступна на ПК без аудиоустройства.
            }
        });
    }

    private void dispose() {
        MediaPlayer old = player;
        player = null;
        if (old != null) old.dispose();
    }

    void close() {
        signals.shutdownNow();
        dispose();
    }
}
