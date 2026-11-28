package org.zeronura.nulzs.animation;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.zeronura.nulzs.asset.Model;
import org.zeronura.nulzs.asset.SkeletonNode;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.graphics3d.Model3D;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RigAnimationTest {
    private static final RigAnimation.Channel SHOULDER = RigAnimation.Channel.fk("Shoulder");
    private static final RigAnimation.Channel ARM = new RigAnimation.Channel("Hand", "Elbow", "Shoulder");

    private Model arm() {
        var root = new SkeletonNode("Shoulder", new Matrix4f(), null);
        var mid = new SkeletonNode("Elbow", new Matrix4f().translation(1, 0, 0), root);
        var end = new SkeletonNode("Hand", new Matrix4f().translation(1, 0, 0), mid);
        root.children.add(mid);
        mid.children.add(end);
        end.boneIndex = 0;
        return new Model(List.of(), List.of(), root, Map.of("Hand", 0), List.of(new Matrix4f().translation(-2, 0, 0)),
                new Matrix4f(), List.of(), new Vector3f(), new Vector3f(), 0);
    }

    private void at(Animator animator, String name, float x, float y, float z) {
        assertEquals(0f, animator.nodePosition(name, new Vector3f()).distance(new Vector3f(x, y, z)), 1e-4f);
    }

    @Test void fkInterpolatesLocallyCarriesChildrenAndLoopsWithoutAnImportedClip() {
        var animation = new RigAnimation();
        animation.key(SHOULDER, 0, new Vector3f(), new Vector3f());
        animation.key(SHOULDER, 30, new Vector3f(0, 0, 90), new Vector3f());
        Animator animator = new Animator(arm());
        animator.setRigAnimation(animation);
        animator.update(0.5);
        float diagonal = (float) Math.sqrt(2);
        at(animator, "Hand", diagonal, diagonal, 0);
        animator.previewFrame(90);
        at(animator, "Hand", 0, 2, 0);
        animator.previewFrame(30);
        animator.update(1.0 / 30);
        at(animator, "Hand", 2, 0, 0);
        animator.update(-1.0 / 30);
        at(animator, "Hand", 0, 2, 0);
        animation.remove(SHOULDER, 30);
        animation.remove(SHOULDER, 0);
        animator.update(0);
        at(animator, "Hand", 2, 0, 0);
    }

    @Test void ikTracksBlendTargetsAfterFkAndSurviveModelDataRoundTrip() {
        Model3D author = new Model3D();
        author.setPartMaterial("Cloth", "cloth.nodes.json");
        var animation = author.rigAnimation();
        animation.key(SHOULDER, 0, new Vector3f(0, 0, 25), new Vector3f());
        animation.key(ARM, 0, new Vector3f(1, 0, 0), new Vector3f(0, 0, 1));
        animation.key(ARM, 30, new Vector3f(1, 1, 0), new Vector3f(0, 0, 1));
        Model3D reopened = new Model3D();
        reopened.loadData(Json.parseObject(Json.compact(author.saveData())));
        assertEquals("cloth.nodes.json", reopened.partMaterial("Cloth"));
        assertEquals(List.of(0, 30), reopened.rigAnimation().frames(ARM));
        Animator animator = new Animator(arm());
        animator.setRigAnimation(reopened.rigAnimation());
        animator.previewFrame(15);
        at(animator, "Hand", 1, 0.5f, 0);
        var elbow = animator.nodePosition("Elbow", new Vector3f());
        assertTrue(elbow.z > 0.1f);
        assertEquals(1f, elbow.length(), 1e-4f);
        assertEquals(1f, elbow.distance(new Vector3f(1, 0.5f, 0)), 1e-4f);
        reopened.loadData(Map.of("shader", Map.of()));
        assertTrue(reopened.rigAnimation().isEmpty());
    }

    @Test void reassigningAnEffectorPreservesItsKeysAndReplacesThePreviousChain() {
        var animation = new RigAnimation();
        animation.key(ARM, 3, new Vector3f(1, 1, 0), new Vector3f(0, 0, 1));
        var replacement = new RigAnimation.Channel("Hand", "Elbow", "Spine");
        assertTrue(animation.rebindIk(replacement));
        assertEquals(replacement, animation.ikFor("Hand"));
        assertTrue(animation.frames(ARM).isEmpty());
        assertEquals(List.of(3), animation.frames(replacement));
    }

    @Test void missingJointsAndAnInvalidChainLeaveTheRestPoseIntact() {
        var animation = new RigAnimation();
        animation.key(RigAnimation.Channel.fk("Missing"), 0, new Vector3f(45), new Vector3f());
        animation.key(new RigAnimation.Channel("Elbow", "Hand", "Shoulder"), 0, new Vector3f(), new Vector3f());
        var animator = new Animator(arm());
        animator.setRigAnimation(animation);
        at(animator, "Hand", 2, 0, 0);
    }
}
