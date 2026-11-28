package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.gui.Gui;
import org.zeronura.nulzs.ui.Rect;

/** Editor glyphs on a 24-unit grid. Filled shapes are reserved for transport controls and small marks. */
enum Icon {
    PLAY("", "M 7 4 L 20 12 L 7 20 Z"),
    PAUSE("", "R 6 5 4 14 0.8 R 14 5 4 14 0.8"),
    STOP("", "R 6 6 12 12 1"),
    STEP("", "M 5 5 L 16 12 L 5 19 Z R 17 5 2 14 0.6"),
    HAND("M 8 14 L 8 6 Q 8 4 10 4 Q 12 4 12 6 L 12 11 L 17 11 Q 20 11 20 14 L 20 16 Q 20 21 15 21 L 12 21 Q 9 21 7 18 L 4 14 Q 3 12 5 12 Z"),
    MOVE("M 12 3 L 12 21 M 3 12 L 21 12 M 9 6 L 12 3 L 15 6 M 9 18 L 12 21 L 15 18 M 6 9 L 3 12 L 6 15 M 18 9 L 21 12 L 18 15"),
    ROTATE("M 20 10 C 19 5 14 2 9 4 C 4 6 2 12 5 17 C 8 22 15 22 19 17 M 20 5 L 20 10 L 15 10"),
    SCALE("R 4 11 9 9 0.6 M 11 13 L 20 4 M 15 4 L 20 4 L 20 9"),
    GLOBAL("O 12 12 8.5 8.5 O 12 12 3.8 8.5 M 4 12 L 20 12"),
    LOCAL("R 5 5 14 14 1 M 9 15 L 9 9 L 15 9"),
    SNAP("M 5 4 L 8 4 L 8 13 Q 8 17 12 17 Q 16 17 16 13 L 16 4 L 19 4 L 19 13 Q 19 20 12 20 Q 5 20 5 13 Z M 5 8 L 8 8 M 16 8 L 19 8"),
    GRID("R 4 4 16 16 1 M 12 4 L 12 20 M 4 12 L 20 12"),
    FOLDER("M 3.5 7 Q 3.5 5 5.5 5 L 10 5 L 12 7 L 19 7 Q 20.5 7 20.5 9 L 20.5 17 Q 20.5 19 18.5 19 L 5.5 19 Q 3.5 19 3.5 17 Z"),
    FOLDER_OPEN("M 3.5 18 L 3.5 7 Q 3.5 5 5.5 5 L 10 5 L 12 7 L 19 7 L 19 10 M 3.5 18 L 6.5 10 L 21 10 L 18.5 18 Q 18 19 17 19 L 4.5 19 Z"),
    FILE("M 6 3.5 L 14 3.5 L 18 7.5 L 18 20.5 L 6 20.5 Z M 14 3.5 L 14 8 L 18 8 M 9 12 L 15 12 M 9 16 L 15 16"),
    IMAGE("R 3.5 5 17 14 1.5 O 15.8 9.2 1.3 1.3 M 4 16 L 9 11 L 14 16 L 17 13 L 20 16"),
    MODEL("M 12 3 L 20 7.5 L 20 16.5 L 12 21 L 4 16.5 L 4 7.5 Z M 4 7.5 L 12 12 L 20 7.5 M 12 12 L 12 21"),
    SCRIPT("M 8 6 L 3 12 L 8 18 M 16 6 L 21 12 L 16 18 M 14 4 L 10 20"),
    SCENE("R 3.5 5 17 14 1.2 M 4 10 L 20 10 M 7 5 L 5 10 M 13 5 L 10 10 M 19 5 L 16 10"),
    AUDIO("M 9.5 17 L 9.5 6 L 19 4 L 19 15 M 9.5 9 L 19 7 O 6.5 17 3 2.3 O 16 15 3 2.3"),
    FONT("M 5 19 L 12 5 L 19 19 M 8 13 L 16 13"),
    TEXT("M 5 5 L 19 5 M 12 5 L 12 19 M 8 19 L 16 19 M 5 5 L 5 8 M 19 5 L 19 8"),
    ENTITY("M 12 3.5 L 20.5 8 L 20.5 16 L 12 20.5 L 3.5 16 L 3.5 8 Z", "O 12 12 1.8 1.8"),
    CAMERA("R 3.5 6 11 12 1.5 M 14.5 10 L 20.5 7 L 20.5 17 L 14.5 14", "O 7.5 10 1.1 1.1"),
    LIGHT("O 12 12 4 4 M 12 3 L 12 5 M 12 19 L 12 21 M 3 12 L 5 12 M 19 12 L 21 12 M 6 6 L 7.5 7.5 M 16.5 16.5 L 18 18 M 18 6 L 16.5 7.5 M 7.5 16.5 L 6 18"),
    SPRITE("R 5 4 14 16 2 M 9 15 Q 12 17 15 15", "O 9 10 1.25 1.25 O 15 10 1.25 1.25"),
    SHAPE("M 12 3 L 20.5 7.5 L 20.5 16.5 L 12 21 L 3.5 16.5 L 3.5 7.5 Z M 3.5 7.5 L 12 12 L 20.5 7.5 M 12 12 L 12 21", "M 12 3 L 20.5 7.5 L 12 12 L 3.5 7.5 Z"),
    CHEVRON_RIGHT("M 9 6 L 15 12 L 9 18"),
    CHEVRON_DOWN("M 6 9 L 12 15 L 18 9"),
    PLUS("M 5 12 L 19 12 M 12 5 L 12 19"),
    CLOSE("M 6 6 L 18 18 M 18 6 L 6 18"),
    SEARCH("O 10.5 10.5 5.5 5.5 M 14.5 14.5 L 20 20"),
    GEAR("M 9 6 L 10 3.5 L 14 3.5 L 15 6 L 17 7 L 19.5 6.8 L 21 9.5 L 19 11 L 19 13 L 21 14.5 L 19.5 17.2 L 17 17 L 15 18 L 14 20.5 L 10 20.5 L 9 18 L 7 17 L 4.5 17.2 L 3 14.5 L 5 13 L 5 11 L 3 9.5 L 4.5 6.8 L 7 7 Z O 12 12 3 3"),
    EYE("M 3 12 Q 12 2 21 12 Q 12 22 3 12 Z O 12 12 2.8 2.8"),
    EYE_OFF("M 3 12 Q 6 8 9 7 M 13 6.5 Q 17 6.5 21 12 Q 19 15 16 16 M 13 17 Q 7 18 3 12 M 4 4 L 20 20"),
    LINK("M 10 7 L 13 4 Q 16 2 19 5 Q 22 8 19 11 L 16 14 M 14 17 L 11 20 Q 8 22 5 19 Q 2 16 5 13 L 8 10 M 9 15 L 15 9"),
    HAMMER("M 7 20 L 5 18 L 13 10 L 15 12 Z M 9 6 L 13 3 L 20 10 L 17 13 Z"),
    RUN("R 3.5 4.5 17 15 1.3 M 3.5 8.5 L 20.5 8.5", "M 10 11 L 16 14 L 10 17 Z"),
    WARNING("M 12 3.5 L 21 20 L 3 20 Z M 12 9 L 12 14", "O 12 17 1 1"),
    ERROR("O 12 12 8 8 M 9 9 L 15 15 M 15 9 L 9 15"),
    BOOK("M 12 6 Q 8 3 3 5 L 3 18 Q 8 16 12 19 Q 16 16 21 18 L 21 5 Q 16 3 12 6 Z M 12 6 L 12 19"),
    INFO("O 12 12 8 8 M 12 11 L 12 16", "O 12 8 1.1 1.1"),
    CHECK("M 5 12 L 10 17 L 19 7"),
    DOTS("", "O 12 5 1.6 1.6 O 12 12 1.6 1.6 O 12 19 1.6 1.6"),
    UP("M 12 19 L 12 5 M 6 11 L 12 5 L 18 11"),
    REFRESH("M 20 10 C 19 5 14 2 9 4 Q 5 5 4 9 M 20 5 L 20 10 L 15 10 M 4 14 C 5 19 10 22 15 20 Q 19 19 20 15 M 4 19 L 4 14 L 9 14"),
    GRAPH("M 6 7 L 12 17 L 18 7", "O 5.5 6 2.5 2.5 O 18.5 6 2.5 2.5 O 12 18.5 2.5 2.5"),
    CONSOLE("R 3.5 5 17 14 1.3 M 7 9 L 10 12 L 7 15 M 13 15 L 17 15"),
    LIST("M 8.5 6 L 20 6 M 8.5 12 L 20 12 M 8.5 18 L 20 18", "O 4.5 6 1 1 O 4.5 12 1 1 O 4.5 18 1 1"),
    TILES("R 4 4 6 6 0.7 R 14 4 6 6 0.7 R 4 14 6 6 0.7 R 14 14 6 6 0.7"),
    SIGNAL("M 3 13 L 7 13 L 10 6 L 14 18 L 17 11 L 21 11"),
    SAVE("M 4.5 4 L 16 4 L 19.5 7.5 L 19.5 20 L 4.5 20 Z M 8 4 L 8 9 L 15 9 L 15 4 M 8 20 L 8 13 L 16 13 L 16 20"),
    CIRCLE("", "O 12 12 4.5 4.5"),
    PATH("M 5 17 C 11 17 9 7 18 7", "R 3 15 4 4 0.5 R 16 5 4 4 0.5"),
    TREE("M 4.5 16 L 9 10.5 L 7.5 10.5 L 12 4 L 16.5 10.5 L 15 10.5 L 19.5 16 Z M 12 16 L 12 21"),
    SHADER("O 12 12 8.5 8.5 M 5 16 C 10 18 17 13 19 7", "M 11 19 Q 17.5 19 19 13 Q 16 17 11 19 Z O 8.3 8.8 1.4 1.4"),
    TOOLS("M 13 9 L 17 10 L 21 6 Q 22 12 18 14 L 14 14 L 7 21 L 3 17 L 10 10 Q 9 4 16 3 L 13 6 Z"),
    TERRAIN("M 3 18 L 9 7 L 14 15 L 17 11 L 21 18 Z M 7 11 L 9 12.5 L 11 11"),
    TILEMAP("R 4 4 16 16 1 M 4 9.5 L 20 9.5 M 4 15 L 20 15 M 10 4 L 10 9.5 M 14 9.5 L 14 15 M 10 15 L 10 20"),
    PENCIL("M 4 20 L 5 14 L 16 3 L 21 8 L 10 19 Z M 13 6 L 18 11 M 5 14 L 10 19"),
    GEOMETRY("M 12 4 L 20 8 L 20 16 L 12 20 L 4 16 L 4 8 Z M 4 8 L 12 12 L 20 8 M 12 12 L 12 20",
            "O 12 4 1.8 1.8 O 20 16 1.8 1.8 O 4 16 1.8 1.8"),
    UNDO("M 8 4 L 3.5 8.5 L 8 13 M 4 8.5 L 14 8.5 C 18 8.5 20.5 11 20.5 14.5 Q 20.5 19.5 15 19.5 L 12 19.5"),
    REDO("M 16 4 L 20.5 8.5 L 16 13 M 20 8.5 L 10 8.5 C 6 8.5 3.5 11 3.5 14.5 Q 3.5 19.5 9 19.5 L 12 19.5"),
    CUT("O 6 17.5 2.8 2.8 O 18 17.5 2.8 2.8 M 8 15.5 L 19 4 M 16 15.5 L 5 4"),
    COPY("R 8 8 12 12 1.4 M 4 16 L 4 5 Q 4 4 5 4 L 16 4"),
    PASTE("M 8 6 L 5 6 L 5 20 L 19 20 L 19 6 L 16 6 R 8 4 8 4 1 M 8 12 L 16 12 M 8 16 L 14 16"),
    TRASH("M 4 7 L 20 7 M 8 7 L 9 4 L 15 4 L 16 7 M 6 7 L 7 20 L 17 20 L 18 7 M 10 10 L 10.5 16 M 14 10 L 13.5 16"),
    SELECT("M 5 3.5 L 19.5 13 L 13.3 13.8 L 16.6 20 L 13.5 21.5 L 10.2 15.1 L 6 19 Z"),
    PERFORMANCE("M 3 4 L 3 20 L 21 20 M 6 15 L 10 10 L 13 13 L 20 6"),
    TRAY_DOWN("R 3.5 4 17 16 1.5 M 3.5 15 L 20.5 15 M 9 8 L 12 11 L 15 8"),
    TRAY_UP("R 3.5 4 17 16 1.5 M 3.5 15 L 20.5 15 M 9 11 L 12 8 L 15 11"),
    RIG("M 5 17 L 10 11 M 13 10 L 18 6 M 13 12 L 18 17 O 4.5 18 2 2 O 11.5 10.5 2.5 2.5 O 19 5 2 2 O 19 18 2 2"),
    FRAME("M 4 9 L 4 4 L 9 4 M 15 4 L 20 4 L 20 9 M 20 15 L 20 20 L 15 20 M 9 20 L 4 20 L 4 15 O 12 12 2.4 2.4"),
    FULLSCREEN("M 4 9 L 4 4 L 9 4 M 15 4 L 20 4 L 20 9 M 20 15 L 20 20 L 15 20 M 9 20 L 4 20 L 4 15"),
    LOG_OUT("M 10 4 L 5 4 L 5 20 L 10 20 M 9 12 L 20 12 M 16 8 L 20 12 L 16 16"),
    PACKAGE("R 4 5 16 14 1 M 4 9 L 20 9 M 9 12 L 15 12"),
    DEBUG("R 7.5 6.5 9 13.5 4 M 9 4 L 10.5 6.5 M 15 4 L 13.5 6.5 M 12 11 L 12 20 M 4 9 L 7 11 M 20 9 L 17 11 M 4 14 L 7 14 M 20 14 L 17 14 M 5 19 L 8 17 M 19 19 L 16 17"),
    PANELS("R 3.5 4.5 17 15 1 M 9 4.5 L 9 19.5 M 9 14 L 20.5 14"),
    KEYBOARD("R 3 6 18 12 1.5 M 7 10 L 8 10 M 11.5 10 L 12.5 10 M 16 10 L 17 10 M 7 14 L 17 14"),
    MONITOR("R 3.5 4.5 17 12 1.3 M 12 16.5 L 12 20 M 8 20 L 16 20"),
    WINDOWS("M 4 5.5 L 20 3.5 L 20 20.5 L 4 18.5 Z M 11 4.7 L 11 19.3 M 4 12 L 20 12"),
    PHONE("R 7 3.5 10 17 1.4 M 10.5 17.5 L 13.5 17.5"),
    UNLINK("M 12 6 L 14 4 Q 17 2 20 5 Q 22 8 19 11 L 17 13 M 12 18 L 10 20 Q 7 22 4 19 Q 2 16 5 13 L 7 11 M 8 6 L 17 17"),
    CYLINDER("O 12 6 6 2.6 M 6 6 L 6 17 Q 6 20 12 20 Q 18 20 18 17 L 18 6"),
    CAPSULE("R 7.5 3.5 9 17 4.5"),
    CONE("M 6 17 L 12 4 L 18 17 O 12 17 6 2.6"),
    PLANE("M 7 7 L 21 7 L 17 17 L 3 17 Z"),
    SPHERE("O 12 12 8.5 8.5 M 4 12 Q 12 17 20 12 M 12 4 Q 18 12 12 20"),
    HIERARCHY("R 3.5 3.5 6 5 0.7 R 14.5 10 6 4.5 0.7 R 14.5 17 6 4.5 0.7 M 6.5 8.5 L 6.5 19.25 L 14.5 19.25 M 6.5 12.25 L 14.5 12.25"),
    PAN("M 8 13 L 8 6 Q 8 3 10.7 4 L 11.4 5 L 11.4 10.5 M 11.4 6 L 11.4 4 Q 12 1.5 14 3 L 14.7 4 L 14.7 10.5 M 14.7 6 Q 16 3.6 17.8 5.5 L 18 7 L 18 11 M 18 8.5 Q 20.5 6.5 21 9 L 21 14 Q 21 21 15.5 21 L 13 21 Q 10 21 8.3 19 L 3.2 13.5 Q 2.2 11.5 4 11 Q 5 10.8 6 12 L 8 14");

    final String strokes;
    final String fills;

    Icon(String strokes) {
        this(strokes, "");
    }

    Icon(String strokes, String fills) {
        this.strokes = strokes;
        this.fills = fills;
    }

    void draw(Ui ui, float x, float y, float size, Color tint) {
        ui.icons.draw(ui.gui, this, x, y, size, tint);
    }

    void drawInRow(Ui ui, float x, Rect row, Color tint) {
        drawInRow(ui, x, row, Theme.ICON_SIZE, tint);
    }

    void drawInRow(Ui ui, float x, Rect row, float size, Color tint) {
        draw(ui, x, row.centerY() - size * 0.5f, size, tint);
    }

    void drawCentered(Ui ui, Rect box, float size, Color tint) {
        drawInRow(ui, box.centerX() - size * 0.5f, box, size, tint);
    }

    /** Draws a ring in the viewport, such as a rotation handle or a tool point. */
    static void ring(Gui gui, float cx, float cy, float radius, float thickness, Color color) {
        int segments = 40;
        float px = cx + radius;
        float py = cy;
        for (int i = 1; i <= segments; i++) {
            double angle = i * (2 * Math.PI / segments);
            float x = cx + (float) Math.cos(angle) * radius;
            float y = cy + (float) Math.sin(angle) * radius;
            gui.line(px, py, x, y, thickness, color);
            px = x;
            py = y;
        }
    }
}
