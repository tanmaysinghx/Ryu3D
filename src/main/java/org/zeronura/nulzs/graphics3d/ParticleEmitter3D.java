package org.zeronura.nulzs.graphics3d;

import org.joml.Vector3f;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.render.*;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.Range;

/** A configurable burst at the entity's world position. emit() can be wired to any scene signal. */
public final class ParticleEmitter3D extends Component {
    public ParticleShape shape = ParticleShape.PUFF;
    public BlendMode blend = BlendMode.ALPHA;
    public Color tint = Color.rgb(0xC9BDA8);
    @Range(min = 1, max = 256) public int count = 20;
    @Range(min = .05, max = 5) public float lifetime = .65f;
    @Range(min = 0, max = 12) public float speed = 1.6f;
    @Range(min = .01, max = 2) public float size = .14f;
    @Range(min = -18, max = 10) public float gravity = -1.2f;
    public boolean emitOnStart;

    public ParticleEffect effect() {
        float life = Math.clamp(lifetime, .05f, 5f);
        float radius = Math.clamp(size, .01f, 2f);
        float velocity = Math.clamp(speed, 0f, 12f);
        return new ParticleEffect(Math.clamp(count, 1, 256), new Vector3f(0, 1, 0), 1.1f,
                velocity * .4f, velocity, gravity, .4f, life * .65f, life, radius, radius * 1.6f,
                tint.toVector4f(), tint.withAlpha(0).toVector4f(), blend, radius * .5f,
                ParticleLook.of(shape).spin(.7f).sizeVariety(.25f));
    }

    public void emit() {
        if (engine() == null || !isEnabled() || !entity().isActive() || !scene().has3D()) return;
        scene().world3D().emitParticles(effect(), transform().worldPosition(new Vector3f()));
    }

    @Override protected void start() { if (emitOnStart) emit(); }
}
