package org.zeronura.nulzs.animation;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.zeronura.nulzs.asset.*;
import org.zeronura.nulzs.data.Json;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AnimatorControllerTest {
    private static AnimationClip clip(String name, float x) {
        var channel = new NodeAnimChannel("Hip", List.of(new NodeAnimChannel.PositionKey(0, new Vector3f(x, 0, 0)),
                new NodeAnimChannel.PositionKey(1, new Vector3f(x + 1, 0, 0))), List.of(), List.of());
        return new AnimationClip(name, 2, 1, List.of(channel));
    }

    private static Animator animator(List<AnimationClip> clips) {
        var joint = new SkeletonNode("Hip", new Matrix4f(), null);
        joint.boneIndex = 0;
        return new Animator(new Model(List.of(), List.of(), joint, Map.of("Hip", 0), List.of(new Matrix4f()),
                new Matrix4f(), clips, new Vector3f(), new Vector3f(), 0));
    }

    @Test void crossfadeUsesBothClipClocksAndContinuesTheIncomingPose() {
        var clips = List.of(clip("Idle", 0), clip("Walk", 10));
        var graph = new AnimatorController(AnimatorController.locomotion(clips).states(), List.of(
                new AnimatorController.Transition(0, 1, AnimatorController.Condition.ABOVE, 1f, 0.5f)));
        var player = new AnimatorController.Player(graph, clips);
        var animator = animator(clips);
        player.advance(animator, 0.25f, 1, 1, true);
        assertEquals(0, player.activeState());
        player.advance(animator, 0.25f, 1, 2, true);
        assertEquals(0.5f, animator.getBlendWeight());
        assertEquals((0.5f + 10.25f) / 2, animator.nodePosition("Hip", new Vector3f()).x, 1e-5);
        player.advance(animator, 0.25f, 1, 2, true);
        assertSame(clips.get(1), animator.getClip());
        assertNull(animator.getBlendClip());
        assertEquals(10.5f, animator.nodePosition("Hip", new Vector3f()).x, 1e-5);
    }

    @Test void twoInstancesShareAnAssetButHaveIndependentLocomotion() {
        var clips = List.of(clip("Walk", 1), clip("Idle", 0), clip("Jump", 3), clip("Run", 2));
        var source = AnimatorController.locomotion(clips);
        var graph = AnimatorController.load(Json.parseObject(Json.pretty(source.save())));
        assertEquals(source, graph);
        var hero = new AnimatorController.Player(graph, clips);
        var npc = new AnimatorController.Player(graph, clips);
        var a = animator(clips);
        for (var sample : List.of(new float[]{1,1,1}, new float[]{6,1,2}, new float[]{6,0,3}, new float[]{0,1,0})) {
            hero.advance(a, 0.25f, 1, sample[0], sample[1] > 0);
            assertEquals((int)sample[2], hero.activeState());
        }
        assertEquals(0, npc.activeState());
    }

    @Test void clipReorderingBindsByNameAndBadAssetReferencesAreReported() {
        var idle = clip("Idle", 0);
        var walk = clip("Walk", 1);
        var graph = AnimatorController.locomotion(List.of(idle, walk));
        var reordered = List.of(walk, idle);
        var a = animator(reordered);
        new AnimatorController.Player(graph, reordered).advance(a, 0, 1, 0, true);
        assertSame(idle, a.getClip());
        assertThrows(IllegalArgumentException.class, () -> new AnimatorController.Player(graph, List.of(walk)));
        assertThrows(IllegalArgumentException.class, () -> new AnimatorController(graph.states(), List.of(
                new AnimatorController.Transition(1, 4, AnimatorController.Condition.GROUNDED, 0, 0))));
        assertEquals(1, AnimatorController.locomotion(List.of(idle)).states().size());
    }
}
