package org.ryu3d.samples.skyglass.scripts;

import org.zeronura.nulzs.scene.Entity;

/** Walk between the actual editable assets to reveal their Studio exercises. */
public final class GardenTour extends FieldLesson {
    public Entity pilot, windTree, spindle, marshal;
    private Entity[] benches;
    private final boolean[] visited = new boolean[3];
    private int count;
    private float dwell;
    private static final String[] LESSONS = {
        "Terrain & splines  /  Sculpt the Terrace, move a Survey trail point, then change Wind tree's seed.",
        "Node graphs  /  Change the spindle's Height input. Recolor its plinth in the Verdigris shader.",
        "FK & IK  /  Scrub Signal marshal to frame 30. Move the hand target or rotate the Helmet joint."
    };

    @Override protected void start() {
        super.start();
        benches = new Entity[] {windTree, spindle, marshal};
        scene().world3D().camera().setOrientation((float) -Math.PI / 2, -.34f);
        scene().gameCanvas().setValue("visits", 0);
    }

    @Override protected void update(float dt) {
        for (int i = 0; i < benches.length; i++) {
            if (pilot.transform().position.distance(benches[i].transform().position) > 3.3f) continue;
            caption("practice", LESSONS[i]);
            caption("notes", LESSONS[i]);
            if (!visited[i]) {
                visited[i] = true;
                scene().gameCanvas().setValue("visits", ++count / 3f);
            }
        }
        if (count == 3) {
            caption("order", "All workbenches visited. Your field report is ready.");
            dwell += dt;
            if (dwell > 5) finish("Walk, rig, route, mix and transmit   /   Your workshop copy is ready to edit.");
        }
    }
}
