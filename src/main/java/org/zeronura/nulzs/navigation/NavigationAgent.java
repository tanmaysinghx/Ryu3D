package org.zeronura.nulzs.navigation;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.Range;
import org.zeronura.nulzs.scene.Tooltip;

import java.util.List;

/** Moves the entity's feet along the baked surface, visiting the route's direct children in hierarchy order. */
public final class NavigationAgent extends Component {
    public NavigationSurface surface;
    @Tooltip("The direct children of this entity are the patrol points, in hierarchy order")
    public Entity patrolRoute;
    @Range(min = 0, max = 25) public float speed = 2;
    @Range(min = 0, max = 30) public float waitSeconds = .5f;
    public boolean loop = true;

    private int waypoint, nextCorner;
    private boolean finished;
    private float wait;
    private final Vector3f destination = new Vector3f(), plannedGoal = new Vector3f(Float.NaN);
    private final Vector3f position = new Vector3f();
    private final Matrix4f parentInverse = new Matrix4f();
    private Vector3f scriptGoal;
    private BakedNavMesh plannedMesh;
    private List<Vector3f> path = List.of();
    private String status = "Ready";
    private int failedStart = -1;

    public String status() { return status; }
    public List<Vector3f> remainingPath() { return path.subList(nextCorner, path.size()); }

    /** Travel to a world-space destination instead of following the patrol. Height comes from the mesh. */
    public void moveTo(Vector3f target) {
        if (scriptGoal == null || scriptGoal.x != target.x || scriptGoal.z != target.z) {
            scriptGoal = new Vector3f(target);
            reset();
        }
    }

    public void resumePatrol() {
        scriptGoal = null;
        waypoint = 0;
        reset();
    }

    private void reset() {
        plannedMesh = null;
        path = List.of();
        nextCorner = 0;
        finished = false;
        wait = 0;
    }

    @Override protected void fixedUpdate(float dt) {
        BakedNavMesh mesh = surface != null && surface.scene() == scene() && surface.isEnabled()
                && surface.entity().isActive() ? surface.mesh() : null;
        if (mesh == null) {
            reset();
            status = "Assign and bake a navigation surface";
            return;
        }
        if (finished) return;
        if (wait > 0) {
            wait -= dt;
            return;
        }
        if (scriptGoal != null) {
            destination.set(scriptGoal);
        } else {
            if (patrolRoute == null || patrolRoute.scene() != scene() || patrolRoute.children().isEmpty()) {
                reset();
                status = "Assign a route with patrol points";
                return;
            }
            var points = patrolRoute.children();
            waypoint = Math.min(waypoint, points.size() - 1);
            points.get(waypoint).transform().worldPosition(destination);
        }
        transform().worldPosition(position);
        if (plannedMesh != mesh || destination.x != plannedGoal.x || destination.z != plannedGoal.z
                || (path.isEmpty() && failedStart != mesh.cellAt(position.x, position.z))) {
            var plan = mesh.path(position, destination);
            plannedMesh = mesh;
            plannedGoal.set(destination);
            path = plan.points();
            nextCorner = 0;
            failedStart = mesh.cellAt(position.x, position.z);
            status = plan.reachable() ? (scriptGoal == null ? "Patrol point " + (waypoint + 1) : "Moving") : plan.problem();
        }
        if (path.isEmpty()) return;
        float budget = Math.max(0, speed) * dt;
        while (nextCorner < path.size()) {
            Vector3f corner = path.get(nextCorner);
            float distance = position.distance(corner);
            if (distance > budget) {
                position.lerp(corner, budget / distance);
                break;
            }
            position.set(corner);
            budget -= distance;
            nextCorner++;
        }
        if (transform().parent() != null) {
            transform().parent().worldMatrix(parentInverse).invert().transformPosition(position);
        }
        transform().position.set(position);
        if (nextCorner == path.size()) {
            if (scriptGoal != null || (!loop && waypoint + 1 >= patrolRoute.children().size())) {
                finished = true;
                status = "Arrived";
            } else {
                waypoint = (waypoint + 1) % patrolRoute.children().size();
                wait = Math.max(0, waitSeconds);
                plannedMesh = null;
                status = "At patrol point";
            }
        }
    }
}
