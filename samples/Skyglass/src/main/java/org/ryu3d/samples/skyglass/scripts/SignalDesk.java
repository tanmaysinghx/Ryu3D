package org.ryu3d.samples.skyglass.scripts;

import org.zeronura.nulzs.audio.AudioSource;
import org.zeronura.nulzs.graphics2d.Sprite2D;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.physics2d.Body2D;
import org.zeronura.nulzs.physics2d.BodyType;
import org.zeronura.nulzs.scene.Range;

/** Time three transmissions. Move the receiver entities to change the puzzle without editing this script. */
public final class SignalDesk extends FieldLesson {
    public Entity needle, lowBand, midBand, highBand;
    @Range(min = 4, max = 48) public float tolerance = 23;
    @Range(min = .25, max = 3) public float sweepSpeed = .95f;
    private Entity[] receivers;
    private int locked, misses;
    private float phase, feedback;
    private static final Color LIVE = Color.rgb(0x73F4D2), WAITING = Color.rgb(0x445D73);

    @Override protected void start() {
        super.start();
        receivers = new Entity[] {lowBand, midBand, highBand};
        scene().camera2D().position.zero();
        scene().camera2D().setVisibleHeight(400);
        for (Entity receiver : receivers) {
            var sprite = receiver.require(Sprite2D.class);
            sprite.color = WAITING;
            sprite.width = 2 * tolerance;
            receiver.add(Body2D.box(BodyType.STATIC, sprite.width, sprite.height).asTrigger());
        }
        receivers[0].require(Sprite2D.class).color = LIVE;
        scene().gameCanvas().setValue("locks", 0);
    }

    @Override protected void update(float dt) {
        phase += dt * sweepSpeed * (1 + locked * .22f);
        float x = 188 * (float) Math.sin(phase);
        needle.transform().position.x = x;
        feedback -= dt;
        if (input().actions().isPressed("transmit")) {
            Entity target = receivers[locked];
            float y = needle.transform().position.y;
            if (scene().physics2D().overlapBox(x - .5f, y - 1, x + .5f, y + 1).contains(target.get(Body2D.class))) {
                entity().require(AudioSource.class).play();
                target.require(Sprite2D.class).color = Color.rgb(0xFFD48A);
                scene().gameCanvas().setValue("locks", ++locked / 3f);
                if (locked == receivers.length) {
                    finish(misses == 0 ? "Perfect transmission   /   All three bands locked on the first pass"
                            : "Transmission received   /   Three bands locked   /   Missed pulses  " + misses);
                    return;
                }
                receivers[locked].require(Sprite2D.class).color = LIVE;
                feedback = 0;
            } else {
                misses++;
                feedback = 1.0f;
            }
        }
        var map = input().actions();
        String key = input().usingGamepad()
                ? map.padBindingsOf("transmit").stream().findFirst().map(b -> b.label()).orElse("Transmit")
                : map.bindingsOf("transmit").stream().findFirst().map(b -> b.label()).orElse("Transmit");
        caption("desk", feedback > 0 ? "Signal missed. The needle will sweep back."
                : "Band " + (locked + 1) + "   /   Press " + key + " as the white needle crosses the mint receiver.");
    }
}
