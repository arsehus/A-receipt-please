package kz.iitu.banker.ui;

import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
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

    static java.util.List<Path> files(String folder, String extensions) {
        init();
        Path path = dir == null ? Path.of(folder) : dir.resolveSibling(folder);
        if (!Files.isDirectory(path)) return java.util.List.of();
        try (var stream = Files.list(path)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().matches("(?i).+\\.(" + extensions + ")"))
                    .sorted().toList();
        } catch (IOException e) {
            System.err.println(e.getMessage());
            return java.util.List.of();
        }
    }

    /** Картинка по логическому ключу или null, если файл не назначен или не читается. */
    public static synchronized Image image(String key) {
        init();
        if (CACHE.containsKey(key)) return CACHE.get(key);
        Image img = null;
        String file = MAPPING.getProperty(key);
        if (dir != null && file != null && !file.isBlank()) {
            try {
                Path p = dir.resolve(file.trim()).normalize();
                if (Files.isRegularFile(p) && p.startsWith(dir.normalize())) {
                    Image candidate = new Image(p.toUri().toString(), false);
                    if (!candidate.isError()) img = candidate;
                    else System.err.println("Не удалось прочитать картинку " + p);
                } else {
                    System.err.println("Файл из assets.properties не найден: " + file + " (ключ " + key + ")");
                }
            } catch (InvalidPathException e) {
                // например, кириллическое имя файла в системе с не-UTF-8 локалью (Linux с LANG=C)
                System.err.println("Имя файла не поддерживается этой системой: " + file + " (ключ " + key + ")");
            }
        }
        CACHE.put(key, img);
        return img;
    }

    /**
     * Иконка приложения: пользовательский PNG или пиксельная запасная.
     * Сам файл не меняется. При показе: (1) если у картинки нет прозрачности, светлый фон, связанный с краями,
     * делается прозрачным; (2) пустые поля обрезаются, чтобы иконка не казалась мелкой; (3) пропорции сохраняются.
     */
    public static Node icon(String key, String[] fallback, int pixelScale, double box) {
        Image img = image(key);
        if (img == null) return PixelArt.icon(fallback, pixelScale);
        Image prepared = PREPARED.computeIfAbsent(key, k -> keyOutBorderBackground(img));
        ImageView v = new ImageView(prepared);
        Rectangle2D bounds = opaqueBounds(prepared);
        if (bounds != null) v.setViewport(bounds);
        v.setPreserveRatio(true);
        v.setSmooth(false);
        v.setFitWidth(box);
        v.setFitHeight(box);
        return v;
    }

    private static final Map<String, Image> PREPARED = new HashMap<>();

    /**
     * Рамка непрозрачных пикселей (альфа > 4 %) или null, если картинка пустая. Строки и столбцы, где меньше
     * трёх таких пикселей, считаются случайным «мусором» (одиночная точка у края) и рамку не раздувают.
     */
    static Rectangle2D opaqueBounds(Image img) {
        PixelReader r = img.getPixelReader();
        if (r == null) return null;
        int w = (int) img.getWidth(), h = (int) img.getHeight();
        int[] rows = new int[h];
        int[] cols = new int[w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((r.getArgb(x, y) >>> 24) > 10) {
                    rows[y]++;
                    cols[x]++;
                }
            }
        }
        int minY = firstAtLeast(rows, 3, false), maxY = firstAtLeast(rows, 3, true);
        int minX = firstAtLeast(cols, 3, false), maxX = firstAtLeast(cols, 3, true);
        if (minY < 0 || minX < 0) { // совсем мелкая картинка: берём любые непрозрачные пиксели
            minY = firstAtLeast(rows, 1, false);
            maxY = firstAtLeast(rows, 1, true);
            minX = firstAtLeast(cols, 1, false);
            maxX = firstAtLeast(cols, 1, true);
            if (minY < 0 || minX < 0) return null;
        }
        return new Rectangle2D(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    private static int firstAtLeast(int[] counts, int min, boolean fromEnd) {
        if (fromEnd) {
            for (int i = counts.length - 1; i >= 0; i--) if (counts[i] >= min) return i;
        } else {
            for (int i = 0; i < counts.length; i++) if (counts[i] >= min) return i;
        }
        return -1;
    }

    /**
     * Для полностью непрозрачных картинок (нет ни одного прозрачного пикселя): светлые пиксели, достижимые от краёв
     * кадра, становятся прозрачными. Внутренние светлые области, закрытые тёмным контуром, не затрагиваются.
     */
    static Image keyOutBorderBackground(Image img) {
        PixelReader r = img.getPixelReader();
        if (r == null) return img;
        int w = (int) img.getWidth(), h = (int) img.getHeight();
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = r.getArgb(x, y);
                if ((argb >>> 24) < 250) return img; // у картинки уже есть прозрачность
                px[y * w + x] = argb;
            }
        }
        boolean[] seen = new boolean[w * h];
        int[] stack = new int[w * h];
        int sp = 0;
        for (int x = 0; x < w; x++) {
            sp = push(px, seen, stack, sp, x, 0, w, h);
            sp = push(px, seen, stack, sp, x, h - 1, w, h);
        }
        for (int y = 0; y < h; y++) {
            sp = push(px, seen, stack, sp, 0, y, w, h);
            sp = push(px, seen, stack, sp, w - 1, y, w, h);
        }
        int removed = 0;
        while (sp > 0) {
            int i = stack[--sp];
            int x = i % w, y = i / w;
            px[i] = 0;
            removed++;
            if (x > 0) sp = push(px, seen, stack, sp, x - 1, y, w, h);
            if (x < w - 1) sp = push(px, seen, stack, sp, x + 1, y, w, h);
            if (y > 0) sp = push(px, seen, stack, sp, x, y - 1, w, h);
            if (y < h - 1) sp = push(px, seen, stack, sp, x, y + 1, w, h);
        }
        if (removed == 0) return img;
        WritableImage out = new WritableImage(w, h);
        PixelWriter pw = out.getPixelWriter();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) pw.setArgb(x, y, px[y * w + x]);
        }
        return out;
    }

    private static int push(int[] px, boolean[] seen, int[] stack, int sp, int x, int y, int w, int h) {
        int i = y * w + x;
        if (seen[i]) return sp;
        int argb = px[i];
        int rr = (argb >> 16) & 0xFF, gg = (argb >> 8) & 0xFF, bb = argb & 0xFF;
        boolean light = (rr + gg + bb) / 3 >= 232 && Math.max(rr, Math.max(gg, bb)) - Math.min(rr, Math.min(gg, bb)) < 24;
        if (!light) return sp;
        seen[i] = true;
        stack[sp] = i;
        return sp + 1;
    }
}
