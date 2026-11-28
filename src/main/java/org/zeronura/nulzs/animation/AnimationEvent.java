package org.zeronura.nulzs.animation;

import org.zeronura.nulzs.asset.AnimationClip;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.Signal;
import org.zeronura.nulzs.scene.Tooltip;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** One scene-authored marker on the owning Model 3D's playback clock. */
public final class AnimationEvent extends Component {
    @Tooltip("Index of the imported animation, or -1 for standalone FK/IK playback")
    public int clip;
    @Tooltip("Frame at 30 fps, counting from the start of each loop")
    public int frame;
    public final Signal triggered = new Signal();

    public static double cycleSeconds(AnimationClip imported, RigAnimation rig) {
        if (imported != null) return imported.ticksPerSecond > 0 ? imported.cycleTicks() / imported.ticksPerSecond : 0;
        return rig.isEmpty() ? 0 : (rig.lastFrame() + 1.0) / RigAnimation.FPS;
    }

    private record Hit(double time, AnimationEvent marker) {}

    public static void dispatch(Entity owner, int clip, double period, double from, double to, boolean entered) {
        if (!(period > 0) || !Double.isFinite(period) || !Double.isFinite(from) || !Double.isFinite(to) || from == to) return;
        boolean forward = to > from;
        List<Hit> hits = null;
        // Avoid replaying an unbounded backlog if a script sets an extreme playback speed.
        double start = forward ? Math.max(from, to - 64 * period) : Math.min(from, to + 64 * period);
        for (Component component : owner.components()) {
            if (!(component instanceof AnimationEvent marker) || !marker.isEnabled() || marker.clip != clip) continue;
            double offset = marker.frame / (double) RigAnimation.FPS;
            if (offset < 0 || offset >= period) continue;
            double phase = (start - offset) / period;
            double cycle = forward ? Math.floor(phase) : Math.ceil(phase);
            for (int i = 0; i <= 65; i++) {
                double time = offset + (cycle + (forward ? i : -i)) * period;
                if (forward ? time > to : time < to) break;
                if ((forward ? time <= start : time >= start) && !(entered && start == 0 && time == 0)) continue;
                if (hits == null) hits = new ArrayList<>();
                hits.add(new Hit(time, marker));
            }
        }
        if (hits == null) return;
        var order = Comparator.comparingDouble(Hit::time);
        hits.sort(forward ? order : order.reversed());
        for (Hit hit : hits) {
            if (!owner.isDestroyed() && owner.isActive() && hit.marker.entity() == owner && hit.marker.isEnabled()) {
                hit.marker.triggered.emit();
            }
        }
    }
}
