package org.zeronura.nulzs.animation;

import org.junit.jupiter.api.Test;
import org.zeronura.nulzs.scene.Entity;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AnimationEventTest {
    private final Entity owner = new Entity("Model");
    private final List<Integer> calls = new ArrayList<>();

    private AnimationEvent add(int clip, int frame) {
        var marker = owner.add(new AnimationEvent());
        marker.clip = clip;
        marker.frame = frame;
        marker.triggered.connect(() -> calls.add(frame));
        return marker;
    }

    @Test void firesCrossedMarkersInPlaybackOrderIncludingEntryAndWrap() {
        add(0, 15);
        add(0, 0);
        add(0, 3);
        add(0, 30);
        add(1, 5);
        add(0, 2).setEnabled(false);
        AnimationEvent.dispatch(owner, 0, 1, 0, .5, true);
        AnimationEvent.dispatch(owner, 0, 1, .5, .5, false);
        AnimationEvent.dispatch(owner, 0, 1, .5, 1.1, false);
        assertEquals(List.of(0, 3, 15, 0, 3), calls);
    }

    @Test void supportsReverseAndMultipleLoopsAndSkipsZeroSpeed() {
        add(-1, 3);
        add(-1, 15);
        AnimationEvent.dispatch(owner, -1, 1, 1.9, -.01, false);
        assertEquals(List.of(15, 3, 15, 3), calls);
        calls.clear();
        AnimationEvent.dispatch(owner, -1, 1, 0, 0, true);
        assertTrue(calls.isEmpty());
    }
}
