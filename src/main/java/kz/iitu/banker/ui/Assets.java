package kz.iitu.banker.ui;

import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Необязательные пользовательские картинки (иконки рабочего стола, заставка).
 * <p>
 * Папка {@code assets/} ищется рядом с игрой (текущая папка, либо папка рядом с JAR, либо путь из
 * {@code -Dreceipt.assets=...}). Соответствие «логическое имя → файл» задаётся в
 * {@code assets/assets.properties}, например {@code icon.requests = мой_файл.png}. Имена файлов игра не
 * придумывает: что не указано или не найдено, рисуется встроенной пиксельной иконкой, игра при этом запускается.
 * <p>
 * Ключи: icon.requests, icon.messenger, icon.stats, icon.controls, icon.start, splash, app_icon.
 */
public final class Assets {
    private Assets() {}

    private static final Map<String, Image> CACHE = new HashMap<>();
    private static final Properties MAPPING = new Properties();
    private static Path dir;
    private static boolean loaded;

    private static synchronized void init() {
        if (loaded) return;
        loaded = true;
        dir = findDir();
        if (dir == null) return;
        Path cfg = dir.resolve("assets.properties");
        if (!Files.isRegularFile(cfg)) return;
        try (Reader in = new InputStreamReader(Files.newInputStream(cfg), StandardCharsets.UTF_8)) {
            MAPPING.load(in);
        } catch (IOException e) {
            System.err.println("assets.properties не прочитан: " + e.getMessage());
        }
    }

    private static Path findDir() {
        String custom = System.getProperty("receipt.assets");
        if (custom != null && Files.isDirectory(Paths.get(custom))) return Paths.get(custom);
        Path local = Paths.get("assets");
        if (Files.isDirectory(local)) return local;
        try {
            var src = Assets.class.getProtectionDomain().getCodeSource();
            if (src != null) {
                Path code = Paths.get(src.getLocation().toURI());
                Path base = Files.isRegularFile(code) ? code.getParent() : code;
                if (base != null && Files.isDirectory(base.resolve("assets"))) return base.resolve("assets");
            }
        } catch (URISyntaxException | RuntimeException ignored) {
            // нет доступа к расположению JAR — используем встроенные иконки
        }
        return null;
    }

    /** Картинка по логическому ключу или null, если файл не назначен или не читается. */
    public static synchronized Image image(String key) {
        init();
        if (CACHE.containsKey(key)) return CACHE.get(key);
        Image img = null;
        String file = MAPPING.getProperty(key);
        if (dir != null && file != null && !file.isBlank()) {
            Path p = dir.resolve(file.trim()).normalize();
            if (Files.isRegularFile(p) && p.startsWith(dir.normalize())) {
                Image candidate = new Image(p.toUri().toString(), false);
                if (!candidate.isError()) img = candidate;
                else System.err.println("Не удалось прочитать картинку " + p);
            } else {
                System.err.println("Файл из assets.properties не найден: " + file + " (ключ " + key + ")");
            }
        }
        CACHE.put(key, img);
        return img;
    }

    /** Иконка приложения: пользовательский PNG (с сохранением пропорций) или пиксельная запасная. */
    public static Node icon(String key, String[] fallback, int pixelScale, double box) {
        Image img = image(key);
        if (img == null) return PixelArt.icon(fallback, pixelScale);
        ImageView v = new ImageView(img);
        v.setPreserveRatio(true);
        v.setSmooth(true);
        v.setFitWidth(box);
        v.setFitHeight(box);
        return v;
    }
}
