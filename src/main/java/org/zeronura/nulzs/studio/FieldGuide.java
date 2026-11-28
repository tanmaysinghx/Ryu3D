package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.scene.GameCanvas;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.ui.Rect;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** A project-owned series of exercises with links to the actual objects in its scenes. */
final class FieldGuide {
    record Lesson(String title, String scene, String entity, String action, String check) {}
    private final List<Lesson> lessons;
    private int selected;

    private FieldGuide(List<Lesson> lessons) { this.lessons = lessons; }

    static FieldGuide load(Path assets) throws IOException {
        Path file = assets.resolve("tutorial/field-guide.json");
        if (!Files.isRegularFile(file)) return null;
        var lessons = Json.objects(SceneFile.read(file), "lessons").stream().map(row -> new Lesson(
                Json.string(row, "title"), GameCanvas.scenePath(Json.string(row, "scene")),
                Json.string(row, "entity"), Json.string(row, "action"), Json.string(row, "check"))).toList();
        return lessons.isEmpty() ? null : new FieldGuide(lessons);
    }

    Dialog dialog(Consumer<Lesson> inspect) {
        return new Dialog("Field guide", 730, 320) {
            @Override void body(Ui ui, Rect content) {
                Lesson lesson = lessons.get(selected);
                float x = content.x(), y = content.y(), w = content.width();
                ui.text("Exercise " + (selected + 1) + " of " + lessons.size(), x, y, Theme.SMALL_SCALE, Theme.ACCENT);
                ui.dropdown("fieldLesson", new Rect(x, y + 20, w, 27), lesson.title(),
                        lessons.stream().map(Lesson::title).toList(), i -> selected = i);
                float lineY = y + 62;
                for (String line : ui.wrap(lesson.action(), w, Theme.TEXT_SCALE)) {
                    ui.text(line, x, lineY, Theme.TEXT_BRIGHT);
                    lineY += 20;
                }
                lineY += 12;
                ui.text("Check your change", x, lineY, Theme.SMALL_SCALE, Theme.ACCENT);
                for (String line : ui.wrap(lesson.check(), w, Theme.TEXT_SCALE)) {
                    lineY += 20;
                    ui.text(line, x, lineY, Theme.TEXT);
                }
                switch (buttons(ui, content, List.of("Previous", "Next", "Show in Studio"), 2)) {
                    case 0 -> selected = Math.max(0, selected - 1);
                    case 1 -> selected = Math.min(lessons.size() - 1, selected + 1);
                    case 2 -> { close(); inspect.accept(lesson); }
                }
            }
        };
    }
}
