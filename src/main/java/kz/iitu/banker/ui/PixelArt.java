package kz.iitu.banker.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

import java.util.Map;

/** Маленькие 8-битные иконки, нарисованные из текстовых матриц. */
public final class PixelArt {
    private PixelArt() {}

    private static final Map<Character, Color> PALETTE = Map.ofEntries(
            Map.entry('k', Color.web("#141428")),
            Map.entry('Y', Color.web("#f2b84b")),
            Map.entry('y', Color.web("#ffe08a")),
            Map.entry('W', Color.web("#ffffff")),
            Map.entry('G', Color.web("#9a9aa8")),
            Map.entry('D', Color.web("#6a6a80")),
            Map.entry('B', Color.web("#3b6fd6")),
            Map.entry('b', Color.web("#9bc1ff")),
            Map.entry('R', Color.web("#d6453d")),
            Map.entry('g', Color.web("#2f9e44")));

    public static final String[] REQUESTS = {
            "....kkkk....",
            "...kDDDDk...",
            ".kkkDDDDkkk.",
            ".kWWWWWWWWk.",
            ".kWGGGGGGWk.",
            ".kWWWWWWWWk.",
            ".kWGGGGGGWk.",
            ".kWWWWWWWWk.",
            ".kWGGGGWWWk.",
            ".kWWWWWWWWk.",
            ".kkkkkkkkkk.",
            "............"};

    public static final String[] CHAT = {
            "............",
            ".kkkkkkkkkk.",
            ".kBBBBBBBBk.",
            ".kBWWWWWWBk.",
            ".kBBBBBBBBk.",
            ".kBWWWWBBBk.",
            ".kBBBBBBBBk.",
            ".kkkkBkkkkk.",
            "....kBk.....",
            ".....k......",
            "............",
            "............"};

    public static final String[] KEYBOARD = {
            "............",
            "............",
            "............",
            "kkkkkkkkkkkk",
            "kGWGWGWGWGGk",
            "kGGGGGGGGGGk",
            "kGWGWGWGWGGk",
            "kGGGGGGGGGGk",
            "kGWWWWWWWWGk",
            "kkkkkkkkkkkk",
            "............",
            "............"};

    public static final String[] GEAR = {
            "....kkkk....",
            "..k.kDDk.k..",
            ".kDkkDDkkDk.",
            "..kDDDDDDk..",
            "kkDDkkkkDDkk",
            "kDDDk..kDDDk",
            "kDDDk..kDDDk",
            "kkDDkkkkDDkk",
            "..kDDDDDDk..",
            ".kDkkDDkkDk.",
            "..k.kDDk.k..",
            "....kkkk...."};

    public static final String[] INFO = {
            "....kkkk....",
            "..kkBBBBkk..",
            ".kBBBWWBBBk.",
            ".kBBBWWBBBk.",
            "kBBBBBBBBBBk",
            "kBBBBWWBBBBk",
            "kBBBBWWBBBBk",
            "kBBBBWWBBBBk",
            ".kBBBWWBBBk.",
            ".kBBBWWBBBk.",
            "..kkBBBBkk..",
            "....kkkk...."};

    public static final String[] STATS = {
            "............",
            "............",
            ".kkkkkkkkkk.",
            ".kWWWWWWWWk.",
            ".kWWWWWRWWk.",
            ".kWWBWWRWWk.",
            ".kWWBWgRWWk.",
            ".kWBBWgRWWk.",
            ".kWBBWgRWWk.",
            ".kkkkkkkkkk.",
            "...kDDDDk...",
            "............"};

    public static final String[] LOCK = {
            "..kkkk..",
            ".kDDDDk.",
            ".kD..Dk.",
            "kkkkkkkk",
            "kYYYYYYk",
            "kYYkkYYk",
            "kYYkkYYk",
            "kkkkkkkk"};

    public static final String[] LOGO = {
            "RRR.ggg",
            "RRR.ggg",
            "RRR.ggg",
            ".......",
            "BBB.YYY",
            "BBB.YYY",
            "BBB.YYY"};

    public static Canvas icon(String[] rows, int scale) {
        int h = rows.length;
        int w = rows[0].length();
        Canvas canvas = new Canvas(w * scale, h * scale);
        GraphicsContext gc = canvas.getGraphicsContext2D();
        for (int y = 0; y < h; y++) {
            if (rows[y].length() != w) throw new IllegalStateException("Строка иконки неверной длины: " + y);
            for (int x = 0; x < w; x++) {
                Color c = PALETTE.get(rows[y].charAt(x));
                if (c == null) continue;
                gc.setFill(c);
                gc.fillRect(x * scale, y * scale, scale, scale);
            }
        }
        return canvas;
    }
}
