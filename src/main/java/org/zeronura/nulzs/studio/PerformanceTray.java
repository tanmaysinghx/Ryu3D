package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.ui.Rect;

import java.util.Locale;

/** A bounded history of wall-clock frame intervals in the editor process. */
final class PerformanceTray {
    private final float[] frames = new float[120];
    private int next;
    private int count;
    private long previous;
    private double totalMs;

    void frame(long now) {
        if (previous != 0L && now > previous) {
            totalMs -= frames[next];
            frames[next] = (now - previous) / 1_000_000f;
            totalMs += frames[next];
            next = (next + 1) % frames.length;
            count = Math.min(count + 1, frames.length);
        }
        previous = now;
    }

    String rateLabel() {
        return count < 2 ? "— FPS" : Math.round(count * 1000.0 / totalMs) + " FPS";
    }

    void draw(Ui ui, Rect area) {
        ui.fill(area, Theme.PANEL);
        ui.gui.pushClip(area);
        try {
            float peak = 0f;
            for (int i = 0; i < count; i++) {
                peak = Math.max(peak, frames[i]);
            }
            float average = count == 0 ? 0f : (float) (totalMs / count);
            Rect header = new Rect(area.x() + 10f, area.y() + 2f, area.width() - 20f, 26f);
            ui.textIn("Editor frame time", header, header.x(), Theme.TEXT_BRIGHT);
            if (header.width() > 270f) {
                ui.textRight("Last " + count + " frames", header, header.x() + header.width(),
                        Theme.SMALL_SCALE, Theme.TEXT_MUTED);
            }
            Rect graph = new Rect(header.x(), header.y() + header.height(), header.width(), area.height() - 60f);
            if (graph.height() > 8f && graph.width() > 48f) drawGraph(ui, graph, peak);
            Runtime runtime = Runtime.getRuntime();
            long heapMiB = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
            Rect footer = new Rect(header.x(), area.y() + area.height() - 27f, header.width(), 25f);
            String summary = String.format(Locale.ROOT, "Mean %.1f ms     Peak %.1f ms", average, peak);
            if (footer.width() > 320f) {
                ui.textRight("JVM heap  " + heapMiB + " MiB", footer, footer.x() + footer.width(),
                        Theme.SMALL_SCALE, Theme.TEXT_MUTED);
            }
            ui.textIn(ui.fit(summary, footer.width(), Theme.SMALL_SCALE), footer, footer.x(), Theme.SMALL_SCALE, Theme.TEXT);
        } finally {
            ui.gui.popClip();
        }
    }

    private void drawGraph(Ui ui, Rect graph, float peak) {
        ui.fill(graph, Theme.FIELD);
        float topMs = Math.max(20f, (float) Math.ceil(peak / 10f) * 10f);
        float floor = graph.y() + graph.height() - 2f;
        float height = graph.height() - 4f;
        for (int i = 1; i < 4; i++) {
            ui.hline(graph.x(), floor - height * i / 4f, graph.width(), Theme.DIVIDER.withAlpha(0.6f));
        }
        float step = (graph.width() - 4f) / (frames.length - 1);
        float x = graph.x() + 2f + (frames.length - count) * step;
        int oldest = (next - count + frames.length) % frames.length;
        float lastY = floor;
        for (int i = 0; i < count; i++) {
            float y = floor - frames[(oldest + i) % frames.length] / topMs * height;
            if (i > 0) ui.gui.line(x - step, lastY, x, y, 1.5f, Theme.ACCENT);
            lastY = y;
            x += step;
        }
        ui.text(Math.round(topMs) + " ms", graph.x() + 4f, graph.y() + 3f, Theme.SMALL_SCALE, Theme.TEXT_MUTED);
    }
}
