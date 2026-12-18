package kz.iitu.banker.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.shape.Polygon;

/** Значки Pause (две вертикальные полосы) и Play (треугольник) без текста; цвет задаётся в CSS. */
public final class ControlIcons {
    private ControlIcons() {}

    public static Node pause() {
        Region a = bar();
        Region b = bar();
        HBox box = new HBox(4, a, b);
        box.setAlignment(Pos.CENTER); // иначе при растягивании кнопкой полосы прижимаются к левому верхнему углу
        box.setMaxSize(HBox.USE_PREF_SIZE, HBox.USE_PREF_SIZE);
        box.setMouseTransparent(true);
        return box;
    }

    private static Region bar() {
        Region r = new Region();
        r.getStyleClass().add("glyph");
        r.setMinSize(5, 14);
        r.setPrefSize(5, 14);
        r.setMaxSize(5, 14);
        return r;
    }

    public static Node play() {
        Polygon p = new Polygon(0, 0, 0, 15, 13, 7.5);
        p.getStyleClass().add("glyph-play");
        p.setMouseTransparent(true);
        return p;
    }
}
