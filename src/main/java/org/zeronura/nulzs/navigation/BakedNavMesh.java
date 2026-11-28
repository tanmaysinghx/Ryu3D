package org.zeronura.nulzs.navigation;

import org.joml.Vector3f;
import org.zeronura.nulzs.graphics3d.World3D;
import org.zeronura.nulzs.physics.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** A bounded, single-layer mesh of square ground cells with shared-edge connections. */
public final class BakedNavMesh {
    public static final int MAX_SIDE = 96;
    public enum Cell { WALKABLE, NO_GROUND, OBSTACLE, STEEP }
    public record Path(List<Vector3f> points, String problem) {
        public boolean reachable() { return problem.isEmpty(); }
    }

    public final int columns, rows;
    public final float cellSize, minX, minZ, maxStep;
    private final float[] heights;
    private final Cell[] cells;

    private BakedNavMesh(int columns, int rows, float size, float minX, float minZ, float maxStep) {
        if (columns < 1 || columns > MAX_SIDE || rows < 1 || rows > MAX_SIDE || !Float.isFinite(size)
                || size <= 0 || !Float.isFinite(minX) || !Float.isFinite(minZ) || !Float.isFinite(maxStep) || maxStep < 0) {
            throw new IllegalArgumentException("Invalid navigation surface dimensions");
        }
        this.columns = columns;
        this.rows = rows;
        this.cellSize = size;
        this.minX = minX;
        this.minZ = minZ;
        this.maxStep = maxStep;
        heights = new float[columns * rows];
        cells = new Cell[heights.length];
    }

    static BakedNavMesh bake(World3D world, Vector3f center, NavigationSurface surface) {
        BakedNavMesh mesh = new BakedNavMesh(surface.columns, surface.rows, surface.cellSize,
                center.x - surface.columns * surface.cellSize / 2, center.z - surface.rows * surface.cellSize / 2,
                surface.maxStep);
        if (!(surface.agentHeight > 0 && Float.isFinite(surface.agentHeight))
                || !(surface.agentRadius >= 0 && Float.isFinite(surface.agentRadius))) {
            throw new IllegalArgumentException("Agent height must be positive and radius must be non-negative");
        }
        world.beginFixedStep();
        float half = mesh.cellSize / 2;
        for (int i = 0; i < mesh.cells.length; i++) {
            float x = mesh.x(i), z = mesh.z(i), y = world.groundHeightAt(x, z);
            mesh.heights[i] = Float.isFinite(y) ? y : center.y;
            float low = y, high = y;
            for (int dx = -1; dx <= 1; dx += 2) {
                for (int dz = -1; dz <= 1; dz += 2) {
                    float corner = world.groundHeightAt(x + dx * half, z + dz * half);
                    low = Math.min(low, corner);
                    high = Math.max(high, corner);
                }
            }
            mesh.cells[i] = !Float.isFinite(low) ? Cell.NO_GROUND : high - low > mesh.maxStep ? Cell.STEEP : Cell.WALKABLE;
        }
        // Rasterize each collider into only the cells within its footprint, with clearance for the whole agent.
        for (AABB box : world.obstacles()) {
            float r = surface.agentRadius;
            int left = Math.max(0, mesh.column(box.minX() - r)), right = Math.min(mesh.columns - 1, mesh.column(box.maxX() + r));
            int top = Math.max(0, mesh.row(box.minZ() - r)), bottom = Math.min(mesh.rows - 1, mesh.row(box.maxZ() + r));
            for (int row = top; row <= bottom; row++) {
                for (int col = left; col <= right; col++) {
                    int i = row * mesh.columns + col;
                    if (mesh.cells[i] == Cell.WALKABLE && box.maxY() > mesh.heights[i] + .001f
                            && box.minY() < mesh.heights[i] + surface.agentHeight) mesh.cells[i] = Cell.OBSTACLE;
                }
            }
        }
        return mesh;
    }

    public int size() { return cells.length; }
    public Cell cell(int i) { return cells[i]; }
    public float x(int i) { return minX + (i % columns + .5f) * cellSize; }
    public float z(int i) { return minZ + (i / columns + .5f) * cellSize; }
    public float height(int i) { return heights[i]; }
    public Vector3f center(int i) { return new Vector3f(x(i), height(i), z(i)); }
    private int column(float x) { return (int) Math.floor((x - minX) / cellSize); }
    private int row(float z) { return (int) Math.floor((z - minZ) / cellSize); }

    public int cellAt(float x, float z) {
        int col = column(x), row = row(z);
        return !Float.isFinite(x) || !Float.isFinite(z) || col < 0 || col >= columns || row < 0 || row >= rows
                ? -1 : row * columns + col;
    }

    private String problem(int i, String what) {
        if (i < 0) return what + " is outside the baked area";
        return switch (cells[i]) {
            case NO_GROUND -> what + " has no ground";
            case OBSTACLE -> what + " is obstructed";
            case STEEP -> what + " exceeds the step limit";
            case WALKABLE -> "";
        };
    }

    /** Shortest shared-edge route. Include the starting centre so off-centre starts cannot cut corners. */
    public Path path(Vector3f from, Vector3f to) {
        int start = cellAt(from.x, from.z), goal = cellAt(to.x, to.z);
        String reason = problem(start, "Start");
        if (reason.isEmpty()) reason = problem(goal, "Destination");
        if (!reason.isEmpty()) return new Path(List.of(), reason);
        Vector3f end = new Vector3f(to.x, heights[goal], to.z);
        if (start == goal) return new Path(List.of(end), "");
        int[] parent = search(start, goal);
        if (parent[goal] < 0) return new Path(List.of(), "No connected walkable route");
        List<Vector3f> points = new ArrayList<>();
        points.add(end);
        for (int i = goal; i != start; i = parent[i]) points.add(center(i));
        points.add(center(start));
        Collections.reverse(points);
        return new Path(List.copyOf(points), "");
    }

    /** A second point for a newly created patrol, on the same connected region as its start. */
    public int nearestReachableNeighbor(int start, float targetX, float targetZ) {
        if (start < 0 || start >= size() || cells[start] != Cell.WALKABLE) return -1;
        int[] reachable = search(start, -1);
        int best = -1;
        float distance = Float.POSITIVE_INFINITY;
        for (int i = 0; i < size(); i++) {
            if (i == start || reachable[i] < 0) continue;
            float dx = x(i) - targetX, dz = z(i) - targetZ;
            float d = dx * dx + dz * dz;
            if (d < distance) {
                best = i;
                distance = d;
            }
        }
        return best;
    }

    private int[] search(int start, int goal) {
        int[] parent = new int[size()], queue = new int[size()];
        Arrays.fill(parent, -1);
        parent[start] = start;
        queue[0] = start;
        int tail = 1;
        for (int head = 0; head < tail && (goal < 0 || parent[goal] < 0); head++) {
            int i = queue[head];
            for (int direction = 0; direction < 4; direction++) {
                int next = switch (direction) {
                    case 0 -> i % columns == 0 ? -1 : i - 1;
                    case 1 -> i % columns == columns - 1 ? -1 : i + 1;
                    case 2 -> i - columns;
                    default -> i + columns;
                };
                if (next < 0 || next >= size() || parent[next] >= 0 || cells[next] != Cell.WALKABLE
                        || Math.abs(heights[next] - heights[i]) > maxStep) continue;
                parent[next] = i;
                queue[tail++] = next;
            }
        }
        return parent;
    }

    Map<String, Object> save() {
        StringBuilder flags = new StringBuilder(size());
        List<Float> levels = new ArrayList<>(size());
        for (int i = 0; i < size(); i++) {
            flags.append(switch (cells[i]) {
                case WALKABLE -> '.'; case OBSTACLE -> '#'; case NO_GROUND -> '-'; case STEEP -> '^';
            });
            levels.add(heights[i]);
        }
        return Map.of("columns", columns, "rows", rows, "size", cellSize, "x", minX, "z", minZ,
                "step", maxStep, "cells", flags.toString(), "heights", levels);
    }

    static BakedNavMesh load(Map<?, ?> data) {
        var mesh = new BakedNavMesh(((Number) data.get("columns")).intValue(), ((Number) data.get("rows")).intValue(),
                number(data, "size"), number(data, "x"), number(data, "z"), number(data, "step"));
        if (!(data.get("cells") instanceof String flags) || flags.length() != mesh.size()
                || !(data.get("heights") instanceof List<?> levels) || levels.size() != mesh.size()) {
            throw new IllegalArgumentException("Incomplete navigation bake");
        }
        for (int i = 0; i < mesh.size(); i++) {
            mesh.cells[i] = switch (flags.charAt(i)) {
                case '.' -> Cell.WALKABLE; case '#' -> Cell.OBSTACLE; case '-' -> Cell.NO_GROUND; case '^' -> Cell.STEEP;
                default -> throw new IllegalArgumentException("Unrecognized navigation cell");
            };
            mesh.heights[i] = ((Number) levels.get(i)).floatValue();
            if (!Float.isFinite(mesh.heights[i])) throw new IllegalArgumentException("Invalid baked ground height");
        }
        return mesh;
    }

    private static float number(Map<?, ?> map, String field) { return ((Number) map.get(field)).floatValue(); }
}
