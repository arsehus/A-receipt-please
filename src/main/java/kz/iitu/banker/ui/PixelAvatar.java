package kz.iitu.banker.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.paint.Color;
import kz.iitu.banker.model.Sender;
import java.util.Random;

/** Портрет 24 × 24. Одна и та же внешность в анкете и удостоверении. */
public final class PixelAvatar extends Canvas {
    private static final Color INK = Color.web("#18203d");
    private static final Color GOLD = Color.web("#ffcf39");

    public PixelAvatar(Sender sender) {
        this(sender.avatarSeed(), sender.female(), false, 48, sender);
    }

    public PixelAvatar(long seed, boolean female, boolean vip, int scale) {
        this(seed, female, vip, 16 * scale, null);
    }

    private PixelAvatar(long seed, boolean female, boolean vip, int size, Sender person) {
        super(size, size);
        var r = new Random(seed);
        boolean boss = person == Sender.BOSS, joker = person == Sender.VADIM;
        Color face = pick(r, "#efac78", "#ffce9f", "#c78156", "#f8bd85", "#a36147");
        Color shadow = face.deriveColor(350, 1.2, .78, 1);
        Color hair = boss ? INK : joker ? Color.web("#a55128") : pick(r, "#562d3b","#d88842","#372537","#633c2f","#536181","#242038");
        Color shirt = vip || boss ? INK : pick(r, "#3052aa","#228e85","#d24b56","#9254ba","#327fc2");
        Color sky = pick(r, "#80dfd4","#9acaee","#ffbb89","#c3b1fa","#f8da79");
        boolean glasses = boss || (person == null && r.nextInt(4) == 0);
        int style = r.nextInt(4);
        rect(0,0,24,24,INK);
        rect(1,1,22,22,sky);
        for (int y = 3; y < 23; y += 4) rect(1,y,22,1,sky.brighter());
        if (female) {
            rect(3,7,18,14,INK);
            rect(4,8,16,12,hair);
            if (style == 1) rect(16,2,5,5,hair);
        }
        rect(5,5,14,11,INK);
        rect(7,15,10,3,INK);
        rect(4,11,16,3,shadow);
        rect(6,7,12,8,shadow);
        rect(8,14,8,3,shadow);
        rect(7,7,10,8,face);
        rect(8,14,7,2,face);
        rect(5,5,14,3,hair);
        rect(6,4,12,2,INK);
        rect(8,3,8,1,INK);
        rect(7,5,10,3,hair);
        rect(8,4,8,1,hair);
        rect(5,7,2,4,hair);
        rect(17,7,2,4,hair);
        if (!boss) {
            rect(6,7,style+3,2,hair);
            rect(7,5,5,1,hair.brighter());
            if (style == 2 || joker) rect(12,2,3,3,hair);
            if (style == 3) rect(13,7,5,2,hair);
        }
        for (int x : new int[]{8,14}) {
            rect(x,9,3,1,hair);
            rect(x+1,11,1,2,INK);
            if (glasses) {
                rect(x-1,10,5,3,INK);
                rect(x,11,1,1,Color.LIGHTBLUE);
            } else rect(x,13,2,1,shadow);
        }
        if (glasses) rect(11,11,3,1,INK);
        if (boss) rect(9,14,6,1,hair);
        else if (joker || r.nextBoolean()) {
            rect(10,15,4,1,INK);
            rect(10,14,4,1,Color.WHITE);
        } else rect(11,14,3,1,INK);
        if (female) {
            rect(5,14,1,2,GOLD);
            rect(18,14,1,2,GOLD);
        }
        rect(9,17,6,3,shadow);
        rect(6,18,12,5,INK);
        rect(3,20,18,3,INK);
        rect(4,21,16,2,shirt);
        rect(7,19,10,4,shirt);
        rect(9,19,6,2,Color.WHITE);
        rect(10,21,4,1,Color.WHITE);
        rect(11,20,2,3,vip ? GOLD : Color.web("#ec4650"));
        if (vip) {
            rect(7,4,10,2,GOLD);
            for (int x : new int[]{7,11,15}) rect(x,2,2,3,GOLD);
        }
    }

    private Color pick(Random r, String... colors) { return Color.web(colors[r.nextInt(colors.length)]); }
    private void rect(int x, int y, int w, int h, Color color) {
        double s = getWidth()/24;
        var g = getGraphicsContext2D();
        g.setFill(color);
        g.fillRect(Math.round(x*s), Math.round(y*s), Math.round((x+w)*s)-Math.round(x*s),
                Math.round((y+h)*s)-Math.round(y*s));
    }
}
