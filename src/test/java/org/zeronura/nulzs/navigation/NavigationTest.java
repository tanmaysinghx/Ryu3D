package org.zeronura.nulzs.navigation;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.graphics3d.BoxCollider3D;
import org.zeronura.nulzs.graphics3d.Ground3D;
import org.zeronura.nulzs.scene.*;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class NavigationTest {
    private final Scene scene = new Scene();
    private final NavigationSurface area = scene.createEntity("Surface").add(new NavigationSurface());

    private void bake() {
        scene.world3D().setGroundPlane(0);
        area.columns = 12;
        area.rows = 8;
        area.bake();
    }

    private BoxCollider3D wall(float depth) {
        Entity wall = scene.createEntity("Wall");
        wall.transform().position.set(0, 1, 0);
        return wall.add(new BoxCollider3D(.1f, 2, depth));
    }

    @Test void pathsRespectClearanceDisconnectedAreasAndFiniteBounds() {
        var wall = wall(2);
        bake();
        var mesh = area.mesh();
        var start = new Vector3f(-4.5f, 0, .5f);
        var end = new Vector3f(3.6f, 8, .3f);
        var path = mesh.path(start, end);
        assertTrue(path.reachable());
        assertEquals(new Vector3f(end.x, 0, end.z), path.points().getLast());
        assertTrue(path.points().stream().anyMatch(p -> Math.abs(p.z) >= 2));
        assertFalse(mesh.path(start, new Vector3f(.2f, 0, 0)).reachable());
        assertTrue(mesh.path(start, new Vector3f(6, 0, 0)).problem().contains("outside"));
        wall.halfExtents.z = 20;
        area.bake();
        assertTrue(area.mesh().path(start, end).problem().contains("connected"));
        int neighbor = area.mesh().nearestReachableNeighbor(area.mesh().cellAt(start.x, start.z), end.x, end.z);
        assertTrue(area.mesh().x(neighbor) < 0);
        wall.setEnabled(false);
        area.bake();
        assertTrue(area.mesh().path(start, end).reachable());
    }

    private static class Ledge extends Component implements Ground3D {
        @Override public float groundHeight(float x, float z) {
            return x < -2 ? Float.NEGATIVE_INFINITY : x < .3f ? 1 : 4;
        }
    }

    @Test void bakeDistinguishesMissingGroundSteepCellsAndOverheadClearance() {
        scene.createEntity("Terrain").add(new Ledge());
        var overhead = wall(3);
        overhead.entity().transform().position.set(3, 8, 0);
        area.bake();
        var mesh = area.mesh();
        assertEquals(BakedNavMesh.Cell.NO_GROUND, mesh.cell(mesh.cellAt(-4, 0)));
        assertEquals(BakedNavMesh.Cell.STEEP, mesh.cell(mesh.cellAt(.2f, 0)));
        assertEquals(BakedNavMesh.Cell.WALKABLE, mesh.cell(mesh.cellAt(3, 0)));
        assertEquals(4, mesh.height(mesh.cellAt(3, 0)));
    }

    @Test void bakedPatrolRoundTripsAndMovesAParentedAgentAroundTheObstacle() {
        wall(2);
        bake();
        var route = scene.createEntity("Route");
        route.addChild(new Entity("West")).transform().position.set(-4.5f, 0, .5f);
        route.addChild(new Entity("East")).transform().position.set(4.5f, 0, .5f);
        var group = scene.createEntity("Group");
        group.transform().position.set(-2, 0, 0);
        var npc = group.addChild(new Entity("Guard"));
        npc.transform().position.set(-2.5f, 0, .5f);
        var agent = npc.add(new NavigationAgent());
        agent.surface = area;
        agent.patrolRoute = route;
        agent.loop = false;
        agent.speed = 4;
        var json = SceneFile.serialize(scene, new HashMap<>(), new SceneSettings(), Map.of());
        var game = new Scene();
        var loaded = SceneFile.instantiate(Json.parseObject(Json.compact(json)), game, getClass().getClassLoader());
        assertTrue(loaded.problems().isEmpty(), loaded.problems().toString());
        var guard = game.find("Guard").get(NavigationAgent.class);
        assertSame(game.find("Surface").get(NavigationSurface.class), guard.surface);
        assertSame(game.find("Route"), guard.patrolRoute);
        float detour = 0;
        for (int step = 0; step < 400; step++) {
            SceneHost.fixedUpdate(game, 1f / 60);
            var at = guard.transform().worldPosition(new Vector3f());
            assertEquals(BakedNavMesh.Cell.WALKABLE, guard.surface.mesh().cell(guard.surface.mesh().cellAt(at.x, at.z)));
            detour = Math.max(detour, Math.abs(at.z));
        }
        assertTrue(detour > 2);
        assertEquals("Arrived", guard.status());
        assertEquals(new Vector3f(4.5f, 0, .5f), guard.transform().worldPosition(new Vector3f()));
        guard.moveTo(new Vector3f(0, 0, 0));
        SceneHost.fixedUpdate(game, .1f);
        assertTrue(guard.status().contains("obstructed"));
    }
}
