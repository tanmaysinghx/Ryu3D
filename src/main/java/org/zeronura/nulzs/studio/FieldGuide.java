package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.scene.GameCanvas;
import org.zeronura.nulzs.scene.SceneFile;
import org.zeronura.nulzs.ui.Rect;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** A project-owned series of exercises with links to the actual objects in its scenes. */
final class FieldGuide {
    record Lesson(String title, String scene, String entity, String action, String check) {}
    private final List<Lesson> lessons;
    private final StudioPrefs prefs;
    private final Path project;
    private final List<String> titles;
    private final Set<String> completed = new HashSet<>();
    private boolean revealSelection = true;
    private int selected;

    private FieldGuide(List<Lesson> lessons, Path project, StudioPrefs prefs) {
        this.lessons = lessons;
        this.project = project;
        this.prefs = prefs;
        titles = lessons.stream().map(Lesson::title).toList();
        for (String title : titles) {
            if (prefs.lessonComplete(project, title)) completed.add(title);
        }
        String last = prefs.guideSelection(project);
        selected = last == null ? 0 : Math.max(0, titles.indexOf(last));
    }

    static FieldGuide load(Path assets, StudioPrefs prefs) throws IOException {
        Path file = assets.resolve("tutorial/field-guide.json");
        if (!Files.isRegularFile(file)) return null;
        var lessons = Json.objects(SceneFile.read(file), "lessons").stream().map(row -> new Lesson(
                Json.string(row, "title"), GameCanvas.scenePath(Json.string(row, "scene")),
                Json.string(row, "entity"), Json.string(row, "action"), Json.string(row, "check"))).toList();
        return lessons.isEmpty() ? null : new FieldGuide(lessons, assets.toAbsolutePath().getParent(), prefs);
    }

    private void select(Ui ui, int index) {
        if (index == selected) return;
        selected = index;
        revealSelection = true;
        prefs.selectLesson(project, titles.get(index));
        ui.setScroll("guide-notes", 0);
    }

    void draw(Ui ui, Rect body, boolean playing, Consumer<Lesson> inspect) {
        boolean indexVisible = body.width() >= 730f && body.height() >= 132f;
        float rail = indexVisible ? Math.min(340f, body.width() * 0.34f) : 0;
        if (indexVisible) {
            drawIndex(ui, new Rect(body.x(), body.y(), rail, body.height()));
            ui.vline(body.x() + rail, body.y(), body.height(), Theme.BORDER);
        }
        Rect detail = new Rect(body.x() + rail, body.y(), body.width() - rail, body.height());
        Lesson lesson = lessons.get(selected);
        float pad = 12f;
        float width = detail.width() - 2 * pad;
        float buttonWidth = Math.min(ui.width("Show in Studio") + 40f, (width - 8f) * 0.5f);
        float checkWidth = Math.min(ui.width("Mark complete") + 24f, buttonWidth);
        float actionsWidth = buttonWidth + checkWidth + 8f;
        boolean stack = width - actionsWidth < 170f;
        Rect header = new Rect(detail.x(), detail.y(), detail.width(), stack ? 72f : 40f);
        ui.fill(header, Theme.PANEL_ALT);
        ui.hline(header.x(), header.y() + header.height() - 1, header.width(), Theme.DIVIDER);
        float x = detail.x() + pad;
        float titleWidth = stack ? width : width - actionsWidth - pad;
        Rect title = new Rect(x, header.y() + 7f, titleWidth, 26f);
        if (indexVisible) {
            ui.textIn(ui.fit(lesson.title(), titleWidth), title, x, Theme.TEXT_BRIGHT);
            ui.tooltip("guide-title", title, lesson.title());
        } else {
            ui.dropdown("guide-picker", title, lesson.title(), titles, i -> select(ui, i));
        }

        float buttonX = stack ? x : detail.x() + detail.width() - pad - actionsWidth;
        float buttonY = stack ? header.y() + 39f : title.y();
        Rect locate = new Rect(buttonX, buttonY, buttonWidth, 26f);
        if (playing) {
            ui.textCentered(ui.fit("Stop Play to locate", buttonWidth), locate, Theme.TEXT_DISABLED);
        } else if (ui.button("guide-locate", Icon.FRAME, "Show in Studio", locate, Theme.ACCENT)) {
            inspect.accept(lesson);
        }
        boolean complete = completed.contains(lesson.title());
        Rect mark = new Rect(buttonX + buttonWidth + 8f, buttonY, checkWidth, 26f);
        if (ui.button("guide-complete", complete ? Icon.CHECK : null, complete ? "Completed" : "Mark complete",
                mark, Theme.SUCCESS)) {
            if (complete) completed.remove(lesson.title());
            else completed.add(lesson.title());
            prefs.setLessonComplete(project, lesson.title(), !complete);
        }
        Rect reading = new Rect(detail.x(), header.y() + header.height(), detail.width(),
                Math.max(0f, detail.height() - header.height()));
        boolean columns = reading.width() >= 720f;
        float textWidth = columns ? Math.min(530f, (width - 32f) * 0.5f) : width - 10f;
        var instructions = ui.wrap(lesson.action(), textWidth, Theme.TEXT_SCALE);
        var checks = ui.wrap(lesson.check(), textWidth, Theme.TEXT_SCALE);
        float checkOffset = columns ? 0 : 32f + 19f * instructions.size();
        float contentHeight = 43f + Math.max(19f * instructions.size(), checkOffset + 19f * checks.size());
        float y = reading.y() + 12f - ui.beginScroll("guide-notes", reading, contentHeight);
        drawNotes(ui, "Try this", instructions, x, y);
        drawNotes(ui, "Check your change", checks, columns ? x + textWidth + 24f : x, y + checkOffset);
        ui.endScroll("guide-notes", reading, contentHeight);
    }

    private void drawNotes(Ui ui, String heading, List<String> lines, float x, float y) {
        ui.text(heading, x, y, Theme.SMALL_SCALE, Theme.ACCENT);
        for (String line : lines) {
            y += 19f;
            ui.text(line, x, y, Theme.TEXT);
        }
    }

    private void drawIndex(Ui ui, Rect rail) {
        ui.fill(rail, Theme.PANEL_HEADER);
        Rect header = new Rect(rail.x(), rail.y(), rail.width(), 30f);
        ui.textIn("Exercises", header, rail.x() + 10, Theme.TEXT_BRIGHT);
        ui.textRight(completed.size() + " / " + titles.size(), header, rail.x() + rail.width() - 12,
                Theme.SMALL_SCALE, Theme.TEXT_MUTED);
        Rect list = new Rect(rail.x(), rail.y() + 30, rail.width(), Math.max(0, rail.height() - 30));
        float content = titles.size() * Theme.ROW;
        if (revealSelection) {
            ui.scrollTo("guide-index", selected * Theme.ROW, (selected + 1) * Theme.ROW, list.height());
            revealSelection = false;
        }
        float top = list.y() - ui.beginScroll("guide-index", list, content);
        for (int i = 0; i < titles.size(); i++) {
            Rect row = new Rect(list.x() + 4, top + i * Theme.ROW, list.width() - 14, Theme.ROW);
            if (row.y() + row.height() <= list.y() || row.y() >= list.y() + list.height()) continue;
            if (i == selected || ui.hover(row)) ui.fill(row, i == selected ? Theme.SELECTION : Theme.HOVER);
            if (completed.contains(titles.get(i))) {
                Icon.CHECK.drawInRow(ui, row.x() + 5f, row, Theme.SUCCESS);
            } else {
                ui.textIn(String.valueOf(i + 1), row, row.x() + 7f, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
            }
            ui.textIn(ui.fit(titles.get(i), row.width() - 32f), row, row.x() + 27f, Theme.TEXT);
            if (ui.clicked("guide-row-" + i, row)) select(ui, i);
        }
        ui.endScroll("guide-index", list, content);
    }
}
