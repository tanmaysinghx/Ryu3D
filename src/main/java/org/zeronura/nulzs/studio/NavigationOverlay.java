package org.zeronura.nulzs.studio;

import org.joml.Vector3f;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.navigation.BakedNavMesh;
import org.zeronura.nulzs.navigation.NavigationAgent;
import org.zeronura.nulzs.navigation.NavigationSurface;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.ui.Rect;

import java.util.ArrayList;
import java.util.List;

/** Scene-only bake and route diagnostics for a selected surface, agent, or patrol point. */
final class NavigationOverlay {
    private static final Color WALK = Color.rgb(0x60B9AB).withAlpha(.46f);
    private static final Color BLOCK = Color.rgb(0xE57268);
    private static final Color ROUTE = Color.rgb(0x9AD8FF);
    boolean visible;
    private Entity lastSelection;
    private SceneDocument lastDoc;
    private int revision = -1;
    private boolean wasPlaying;
    private NavigationSurface surface;
    private NavigationAgent agent;
    private final List<List<Vector3f>> legs = new ArrayList<>();
    private String message = "";

    void lines(LineRenderer3D lines, SceneDocument doc, boolean playing) {
        if (doc != lastDoc || doc.primary() != lastSelection || doc.revision != revision || wasPlaying != playing) {
            refresh(doc, playing);
        }
        var mesh = surface == null ? null : surface.mesh();
        if (mesh == null) return;
        float half = mesh.cellSize / 2;
        for (int i = 0; i < mesh.size(); i++) {
            float x = mesh.x(i), z = mesh.z(i), y = mesh.height(i) + .045f;
            if (mesh.cell(i) == BakedNavMesh.Cell.WALKABLE) {
                lines.line(x - half, y, z - half, x + half, y, z - half, WALK);
                lines.line(x - half, y, z - half, x - half, y, z + half, WALK);
                if (i % mesh.columns == mesh.columns - 1)
                    lines.line(x + half, y, z - half, x + half, y, z + half, WALK);
                if (i / mesh.columns == mesh.rows - 1)
                    lines.line(x - half, y, z + half, x + half, y, z + half, WALK);
            } else {
                float arm = half * .55f;
                lines.line(x - arm, y, z - arm, x + arm, y, z + arm, BLOCK);
                lines.line(x - arm, y, z + arm, x + arm, y, z - arm, BLOCK);
            }
        }
        if (playing && agent != null) {
            polyline(lines, agent.transform().worldPosition(new Vector3f()), agent.remainingPath());
        } else {
            for (var leg : legs) polyline(lines, leg.getFirst(), leg);
        }
    }

    private static void polyline(LineRenderer3D lines, Vector3f previous, List<Vector3f> points) {
        for (Vector3f point : points) {
            lines.line(previous.x, previous.y + .12f, previous.z, point.x, point.y + .12f, point.z, ROUTE);
            previous = point;
        }
    }

    private void refresh(SceneDocument doc, boolean playing) {
        lastDoc = doc;
        revision = doc.revision;
        lastSelection = doc.primary();
        wasPlaying = playing;
        legs.clear();
        var agents = doc.scene.components(NavigationAgent.class);
        surface = lastSelection == null ? null : lastSelection.get(NavigationSurface.class);
        agent = lastSelection == null ? null : lastSelection.get(NavigationAgent.class);
        if (agent == null) {
            for (NavigationAgent candidate : agents) {
                if (surface != null && candidate.surface != surface) continue;
                if (agent == null) agent = candidate;
                if (lastSelection != null && candidate.patrolRoute != null &&
                        (candidate.patrolRoute == lastSelection || candidate.patrolRoute == lastSelection.parent())) {
                    agent = candidate;
                    break;
                }
            }
        }
        if (agent != null) surface = agent.surface;
        if (agent == null && surface == null) surface = doc.scene.components(NavigationSurface.class).stream().findFirst().orElse(null);
        if (surface == null || surface.mesh() == null) {
            message = "No baked surface. Use Tools > Bake Navigation.";
            return;
        }
        message = "Green grid: walkable    Red cross: excluded";
        if (agent == null || playing) return;
        if (agent.patrolRoute == null || agent.patrolRoute.children().isEmpty()) {
            message = "Assign a route with patrol points";
            return;
        }
        var points = new ArrayList<>(agent.patrolRoute.children());
        if (agent.loop) points.add(points.getFirst());
        Vector3f from = agent.transform().worldPosition(new Vector3f());
        for (Entity point : points) {
            Vector3f to = point.transform().worldPosition(new Vector3f());
            var path = surface.mesh().path(from, to);
            if (!path.reachable()) {
                message = point.name() + " - " + path.problem();
                return;
            }
            List<Vector3f> leg = new ArrayList<>();
            leg.add(from);
            leg.addAll(path.points());
            legs.add(leg);
            from = to;
        }
    }

    /** Numbered handles share their screen rectangles with picking, including the offset above the ground. */
    private record Handle(Entity point, Rect box) {}
    private final List<Handle> handles = new ArrayList<>();

    void drawPoints(Ui ui, ViewContext view) {
        handles.clear();
        if (agent == null || agent.patrolRoute == null || wasPlaying) return;
        Vector3f world = new Vector3f(), screen = new Vector3f();
        int number = 0;
        for (Entity point : agent.patrolRoute.children()) {
            number++;
            if (!view.project(point.transform().worldPosition(world), screen) || screen.z >= 1) continue;
            Rect tag = new Rect(screen.x - 10, screen.y - 25, 20, 18);
            handles.add(new Handle(point, tag));
            ui.gui.line(screen.x, screen.y - 7, screen.x, screen.y, 1, ROUTE);
            ui.gui.rounded(tag, 4, point == lastSelection ? Theme.ACCENT : Theme.FIELD);
            ui.gui.roundedOutline(tag, 4, 1, ROUTE);
            ui.textCentered(Integer.toString(number), tag, Theme.SMALL_SCALE, Theme.TEXT_BRIGHT);
        }
    }

    Entity pointAt(float x, float y) {
        for (Handle handle : handles.reversed()) {
            if (handle.box.contains(x, y)) return handle.point;
        }
        return null;
    }

    void caption(Ui ui, Rect content) {
        String text = wasPlaying && agent != null ? agent.status() : message;
        if (text.isEmpty()) return;
        float w = Math.min(content.width() - 16, ui.width(text, Theme.SMALL_SCALE) + 20);
        if (w <= 0) return;
        Rect box = new Rect(content.x() + 8, content.y() + content.height() - 33, w, 25);
        ui.gui.rounded(box, 3, Theme.FIELD.withAlpha(.94f));
        ui.textIn(ui.fit(text, w - 12, Theme.SMALL_SCALE), box, box.x() + 8, Theme.SMALL_SCALE, Theme.TEXT_BRIGHT);
    }
}
