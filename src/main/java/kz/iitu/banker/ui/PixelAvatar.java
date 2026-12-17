package kz.iitu.banker.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

import java.util.Random;

/** 8-битный человечек 16x16. Внешность определяется seed, поэтому у каждого клиента своя. */
public class PixelAvatar extends Canvas {
    private static final Color[] SKIN = {Color.web("#f1c27d"), Color.web("#e0ac69"), Color.web("#c68642"),
            Color.web("#8d5524"), Color.web("#ffdbac")};
    private static final Color[] HAIR = {Color.web("#2b1b0e"), Color.web("#5a3825"), Color.web("#a0522d"),
            Color.web("#e0b84c"), Color.web("#1a1a1a"), Color.web("#8a8a8a")};
    private static final Color[] SHIRT = {Color.web("#3b6fd6"), Color.web("#2f9e44"), Color.web("#d6453d"),
            Color.web("#8e44ad"), Color.web("#e08e0b"), Color.web("#16a085"), Color.web("#34495e")};
    private static final Color[] TIE = {Color.web("#d6453d"), Color.web("#f0c419"), Color.web("#2c3e50"), Color.WHITE};
    private static final Color OUTLINE = Color.web("#141428");

    private final int s;

    public PixelAvatar(long seed, boolean female, boolean vip, int scale) {
        super(16 * scale, 16 * scale);
        this.s = scale;
        draw(new Random(seed), female, vip);
    }

    private void rect(GraphicsContext gc, int x, int y, int w, int h, Color c) {
        gc.setFill(c);
        gc.fillRect(x * s, y * s, w * s, h * s);
    }

    private void draw(Random r, boolean female, boolean vip) {
        GraphicsContext gc = getGraphicsContext2D();
        Color skin = SKIN[r.nextInt(SKIN.length)];
        Color hair = HAIR[r.nextInt(HAIR.length)];
        Color shirt = SHIRT[r.nextInt(SHIRT.length)];
        Color tie = TIE[r.nextInt(TIE.length)];
        int style = female ? (r.nextInt(5) < 4 ? 2 : 1) : new int[]{0, 0, 1, 3, 4}[r.nextInt(5)];
        boolean glasses = r.nextInt(4) == 0;

        // длинные волосы позади головы
        if (style == 2) rect(gc, 4, 2, 8, 8, hair);

        // контуры
        rect(gc, 4, 1, 8, 8, OUTLINE);
        rect(gc, 2, 8, 12, 6, OUTLINE);
        rect(gc, 4, 14, 3, 2, OUTLINE);
        rect(gc, 9, 14, 3, 2, OUTLINE);
        if (style == 2) rect(gc, 4, 2, 8, 8, OUTLINE);

        // ноги и ботинки
        rect(gc, 5, 14, 2, 1, Color.web("#2b2b45"));
        rect(gc, 9, 14, 2, 1, Color.web("#2b2b45"));
        rect(gc, 5, 15, 2, 1, Color.BLACK);
        rect(gc, 9, 15, 2, 1, Color.BLACK);

        // торс и руки
        rect(gc, 4, 9, 8, 5, shirt);
        rect(gc, 3, 9, 1, 4, shirt.darker());
        rect(gc, 12, 9, 1, 4, shirt.darker());
        rect(gc, 3, 13, 1, 1, skin);
        rect(gc, 12, 13, 1, 1, skin);
        rect(gc, 7, 9, 2, 5, tie);
        rect(gc, 6, 9, 1, 1, Color.WHITE);
        rect(gc, 9, 9, 1, 1, Color.WHITE);

        // голова
        if (style == 2) rect(gc, 4, 2, 8, 7, hair);
        rect(gc, 5, 2, 6, 6, skin);
        rect(gc, 7, 8, 2, 1, skin);

        // волосы
        switch (style) {
            case 0 -> { rect(gc, 5, 1, 6, 2, hair); rect(gc, 5, 3, 1, 1, hair); rect(gc, 10, 3, 1, 1, hair); }
            case 1 -> { rect(gc, 4, 1, 8, 2, hair); rect(gc, 4, 3, 8, 1, hair.darker()); }
            case 2 -> { rect(gc, 5, 1, 6, 2, hair); rect(gc, 5, 3, 2, 1, hair); }
            case 4 -> { rect(gc, 5, 1, 6, 1, hair); rect(gc, 5, 2, 6, 1, hair); rect(gc, 6, 0, 1, 1, hair);
                rect(gc, 8, 0, 1, 1, hair); rect(gc, 10, 0, 1, 1, hair); }
            default -> rect(gc, 6, 2, 3, 1, skin.brighter());
        }

        // лицо
        rect(gc, 6, 4, 1, 1, Color.BLACK);
        rect(gc, 9, 4, 1, 1, Color.BLACK);
        rect(gc, 7, 6, 2, 1, Color.web(female ? "#c0392b" : "#9b3b3b"));
        if (glasses) {
            rect(gc, 5, 4, 6, 1, Color.web("#222222"));
            rect(gc, 6, 4, 1, 1, Color.WHITE);
            rect(gc, 9, 4, 1, 1, Color.WHITE);
        }

        if (vip) {
            Color gold = Color.web("#f5c518");
            rect(gc, 5, 1, 6, 1, gold);
            rect(gc, 5, 0, 1, 1, gold);
            rect(gc, 7, 0, 2, 1, gold);
            rect(gc, 10, 0, 1, 1, gold);
        }
    }
}
