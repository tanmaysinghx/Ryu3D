package org.ryu3d.samples.skyglass.scripts;

import org.joml.Vector3f;
import org.zeronura.nulzs.audio.AudioSource;
import org.zeronura.nulzs.graphics3d.CharacterController3D;
import org.zeronura.nulzs.graphics3d.ThirdPersonController;
import org.zeronura.nulzs.graphics3d.ParticleEmitter3D;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.Range;

/** Ordered relay checkpoints. All references can be rewired in Studio's Connections view. */
public final class RelayMission extends FieldLesson {
    public Entity pilot, westRelay, eastRelay, dishRelay, sentinel, arcStrip, locator;
    @Range(min = .2, max = 5) public float chargeSeconds = 1.2f;
    @Range(min = .3, max = 4) public float scanRadius = 1.65f;

    private Entity[] route;
    private final Vector3f checkpoint = new Vector3f();
    private int online, recoveries, samples;
    private java.util.List<Entity> capsules;
    private final Vector3f forward = new Vector3f();
    private float charge, elapsed, warning, hudClock;
    private String warningText;
    private static final String[] ORDERS = {
            "Cross to the west tower. Stand inside the pulsing ring to charge it.",
            "Jump the copper arc. Cross the drone's patrol to the east tower.",
            "Reach the dish at the north end. Hold its ring to open the uplink."
    };
    private static final String[] PRACTICE = {
            "Player prefab  /  In Studio, change Pilot > Move Speed and run this leg again.",
            "Navigation  /  Move a Patrol Route point, bake navigation and watch the drone.",
            "Sound & particles  /  Preview the relay burst, then audition its chime in Audio Mixer."
    };

    @Override protected void start() {
        super.start();
        route = new Entity[] {westRelay, eastRelay, dishRelay};
        checkpoint.set(pilot.transform().position);
        capsules = scene().findWithTag("weather-sample");
        pilot.require(ThirdPersonController.class).setFacing((float) Math.PI);
        scene().world3D().camera().setOrientation((float) -Math.PI / 2, -.17f);
        showLeg();
    }

    private void showLeg() {
        caption("order", ORDERS[online]);
        caption("practice", PRACTICE[online]);
        caption("notes", PRACTICE[online]);
        locator.transform().position.set(route[online].transform().position);
    }

    @Override protected void update(float dt) {
        elapsed += dt;
        warning -= dt;
        var feet = pilot.transform().position;
        var target = route[online].transform().position;
        float wave = (float) Math.sin(elapsed * 3);
        locator.transform().setScale(1 + wave * .08f);
        locator.transform().setYaw(elapsed * .75f);

        if (engine().audio().isAvailable()) {
            var camera = scene().world3D().camera();
            engine().audio().setListener(feet, camera.getForward(forward), camera.getUp());
        }
        for (Entity capsule : capsules) {
            if (!capsule.isActive()) continue;
            capsule.transform().setYaw(elapsed * 2);
            if (feet.distance(capsule.transform().position) < 1.5f) {
                capsule.require(AudioSource.class).play();
                capsule.require(ParticleEmitter3D.class).emit();
                capsule.setActive(false);
                samples++;
            }
        }

        boolean onArc = Math.abs(feet.z - arcStrip.transform().position.z) < .52f
                && Math.abs(feet.x - arcStrip.transform().position.x) < 9f && feet.y < .36f;
        if (Math.abs(feet.x) > 9 || feet.z < -23 || feet.z > 17 || onArc
                || feet.distance(sentinel.transform().position) < scanRadius) {
            pilot.require(CharacterController3D.class).teleport(checkpoint.x, checkpoint.y, checkpoint.z);
            charge = 0;
            recoveries++;
            warning = 2.0f;
            warningText = onArc ? "Arc contact. Jump before the copper strip." : "Safety recall. Back at your last relay.";
            hudClock = 0;
        }

        float distance = feet.distance(target);
        charge = distance < 1.85f ? charge + dt : 0;
        if (charge >= Math.max(.2f, chargeSeconds)) {
            Entity relay = route[online++];
            relay.require(AudioSource.class).play();
            relay.require(ParticleEmitter3D.class).emit();
            checkpoint.set(target);
            charge = 0;
            if (online == route.length) {
                String rank = samples == capsules.size() && recoveries == 0 ? "Master courier" : "Deck secured";
                finish(rank + "   /   " + (int) elapsed + "s   /   Samples " + samples + "/" + capsules.size()
                        + "   /   Recalls " + recoveries);
                return;
            }
            showLeg();
            hudClock = 0;
        }
        scene().gameCanvas().setValue("network", (online + Math.min(1, charge / Math.max(.2f, chargeSeconds))) / route.length);
        hudClock -= dt;
        if (hudClock <= 0) {
            hudClock = .12f;
            caption("network", "Relays  " + online + "/3     /     Samples  " + samples + "/" + capsules.size());
            caption("order", warning > 0 ? warningText : charge > 0 ? "Hold position. Synchronizing relay..."
                    : route[online].name() + "   /   " + Math.round(feet.distance(route[online].transform().position)) + " m     " + ORDERS[online]);
        }
    }
}
