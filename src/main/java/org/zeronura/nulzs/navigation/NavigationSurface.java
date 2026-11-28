package org.zeronura.nulzs.navigation;

import org.joml.Vector3f;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.Range;
import org.zeronura.nulzs.scene.StoresData;
import org.zeronura.nulzs.scene.Tooltip;
import java.util.Map;

/** A static world-space navigation bake centered on this entity's X/Z position. */
public final class NavigationSurface extends Component implements StoresData {
    @Range(min = 1, max = BakedNavMesh.MAX_SIDE) public int columns = 24;
    @Range(min = 1, max = BakedNavMesh.MAX_SIDE) public int rows = 24;
    @Range(min = .125, max = 8) public float cellSize = 1;
    @Tooltip("Maximum ground height change within a cell or across a shared edge, in metres")
    @Range(min = 0, max = 4) public float maxStep = .5f;
    @Range(min = 0, max = 3) public float agentRadius = .3f;
    @Range(min = .1, max = 6) public float agentHeight = 1.8f;
    private BakedNavMesh mesh;

    public BakedNavMesh mesh() { return mesh; }

    public void bake() {
        mesh = BakedNavMesh.bake(scene().world3D(), transform().worldPosition(new Vector3f()), this);
    }

    @Override public Object saveData() { return mesh == null ? Map.of() : mesh.save(); }

    @Override public void loadData(Object data) {
        mesh = data instanceof Map<?, ?> map && !map.isEmpty() ? BakedNavMesh.load(map) : null;
    }
}
