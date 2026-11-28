package org.zeronura.nulzs.studio;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.zeronura.nulzs.studio.EditorCamera3D.AxisView;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorCamera3DTest {
    @Test
    void eachCompassSideLooksAtThePivotFromTheExpectedWorldAxis() {
        EditorCamera3D camera = new EditorCamera3D();
        assertNull(camera.alignedView());
        Vector3f pivot = new Vector3f(6f, 2f, -3f);
        camera.pivot.set(pivot);
        camera.distance = 20f;

        for (AxisView side : AxisView.values()) {
            camera.view(side);
            Vector3f offset = camera.position(new Vector3f()).sub(pivot);
            assertTrue(offset.get(side.component) * side.sign > 19.99f, side.label);
            assertEquals(side, camera.alignedView());
            assertEquals(side.sign, -side.opposite().sign);
            assertEquals(pivot, camera.pivot);
            assertEquals(20f, camera.distance);
        }
    }
}
