package kz.iitu.banker.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

import java.util.Random;
import java.util.LinkedHashMap;
import javafx.scene.image.*;
import java.nio.file.Path;
import javafx.geometry.Rectangle2D;

/** Пиксельные обои: город днём или ночью (зависит от темы). */
public final class Wallpaper extends Canvas {
    private static final int PX = 8;

    final LinkedHashMap<String, Image> gallery = new LinkedHashMap<>();
    private String selected;

    public Wallpaper(double w, double h) {
        super(w, h);
        for (Path p : Assets.files("wallpaper", "jpg|png|jpeg|webp")) {
            try {
                Image i = read(p);
                if (i != null && !i.isError()) gallery.put(p.getFileName().toString(), i);
            } catch (Exception e) {
                System.err.println("Обои " + p + ": " + e.getMessage());
            }
        }
        draw(false);
    }

    private static Image read(Path p) throws java.io.IOException {
        if (!p.toString().toLowerCase().endsWith(".webp"))
            return new Image(p.toUri().toString(), 1920, 1920, true, false);
        var data = javax.imageio.ImageIO.read(p.toFile());
        if (data == null) return null;
        int w = data.getWidth(), h = data.getHeight();
        var image = new WritableImage(w, h);
        image.getPixelWriter().setPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(),
                data.getRGB(0, 0, w, h, null, 0, w), 0, w);
        return image;
    }

    static Rectangle2D crop(Image i) {
        double w = i.getWidth(), h = i.getHeight();
        double ratio = DesktopView.W / (DesktopView.H - DesktopView.TASK_H);
        double cw = Math.min(w, h * ratio), ch = Math.min(h, w / ratio);
        return new Rectangle2D((w-cw)/2, (h-ch)/2, cw, ch);
    }

    void choose(String name, boolean dark) {
        selected = name;
        draw(dark);
    }

    public void draw(boolean dark) {
        GraphicsContext gc = getGraphicsContext2D();
        double w = getWidth();
        double h = getHeight();

        Image image = gallery.get(selected);
        if (image != null) {
            var r = crop(image);
            gc.setImageSmoothing(false);
            gc.drawImage(image, r.getMinX(), r.getMinY(), r.getWidth(), r.getHeight(),
                    0, 0, w, h - DesktopView.TASK_H);
            return;
        }

        Color top = dark ? Color.web("#0a0e2a") : Color.web("#5fa8e0");
        Color bottom = dark ? Color.web("#2c2f6b") : Color.web("#d8f0fa");
        int bands = 14;
        double bandH = (h - 40) / bands;
        for (int i = 0; i < bands; i++) {
            gc.setFill(top.interpolate(bottom, i / (double) (bands - 1)));
            gc.fillRect(0, i * bandH, w, bandH + 1);
        }

        Random r = new Random(42);
        if (dark) {
            gc.setFill(Color.web("#e8e8ff"));
            for (int i = 0; i < 70; i++) gc.fillRect(r.nextInt((int) w / PX) * PX, r.nextInt(300 / PX) * PX, PX / 2.0, PX / 2.0);
            drawDisc(gc, 1060, 100, 5, Color.web("#f4f1c9"));
        } else {
            drawDisc(gc, 1060, 100, 5, Color.web("#ffe066"));
            gc.setFill(Color.web("#ffffff", 0.9));
            for (int i = 0; i < 5; i++) {
                int cx = r.nextInt(1100) + 60;
                int cy = 40 + r.nextInt(200);
                gc.fillRect(cx, cy, PX * 6, PX);
                gc.fillRect(cx + PX, cy - PX, PX * 3, PX);
                gc.fillRect(cx + PX * 2, cy + PX, PX * 3, PX / 2.0);
            }
        }

        // город
        Color wall = dark ? Color.web("#121634") : Color.web("#3b4a73");
        Color wallFront = dark ? Color.web("#0b0e24") : Color.web("#2c3860");
        Color window = dark ? Color.web("#ffd966") : Color.web("#9fb2dc");
        double ground = h - 40;
        drawCity(gc, r, 0, ground, w, 120, 260, wall, window, dark ? 0.35 : 0.5);
        drawCity(gc, r, 1, ground, w, 80, 170, wallFront, window, dark ? 0.55 : 0.45);

        gc.setFill(dark ? Color.web("#070914") : Color.web("#1f2847"));
        gc.fillRect(0, ground - PX, w, PX + 40);
    }

    private void drawDisc(GraphicsContext gc, int cx, int cy, int radius, Color c) {
        gc.setFill(c);
        for (int y = -radius; y <= radius; y++) {
            for (int x = -radius; x <= radius; x++) {
                if (x * x + y * y <= radius * radius + 1) gc.fillRect(cx + x * PX, cy + y * PX, PX, PX);
            }
        }
    }

    private void drawCity(GraphicsContext gc, Random r, int layer, double ground, double w,
                          int minH, int maxH, Color wall, Color window, double lit) {
        double x = layer == 0 ? -20 : 10;
        while (x < w) {
            int bw = (3 + r.nextInt(5)) * PX * 2;
            int bh = (minH + r.nextInt(maxH - minH)) / PX * PX;
            gc.setFill(wall);
            gc.fillRect(x, ground - bh, bw, bh);
            gc.setFill(window);
            for (double wy = ground - bh + PX * 2; wy < ground - PX * 2; wy += PX * 3) {
                for (double wx = x + PX; wx < x + bw - PX * 2; wx += PX * 2) {
                    if (r.nextDouble() < lit) gc.fillRect(wx, wy, PX, PX);
                }
            }
            x += bw + (r.nextInt(2)) * PX;
        }
    }
}
