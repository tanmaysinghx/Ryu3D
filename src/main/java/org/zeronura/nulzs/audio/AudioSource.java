package org.zeronura.nulzs.audio;

import org.joml.Vector3f;
import org.zeronura.nulzs.scene.Asset;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.Range;

import java.io.UncheckedIOException;

/** Plays a one-shot Ogg Vorbis clip at the entity's world position in 3D, or at the listener in 2D. */
public class AudioSource extends Component {
    @Asset({"ogg"})
    public String clip = "";
    @Range(min = 0, max = 1)
    public float volume = 1f;
    public boolean playOnStart = true;

    @Override
    protected void start() {
        if (playOnStart) play();
    }

    public void play() {
        if (engine() == null || clip == null || clip.isBlank()) return;
        try {
            AudioClip sound = engine().assets().sound(clip.trim());
            float gain = Math.clamp(volume, 0f, 1f);
            if (scene().has3D()) {
                engine().audio().playAt(sound, transform().worldPosition(new Vector3f()), gain, 1f, 1f, 100f);
            } else {
                engine().audio().playUi(sound, gain, 1f);
            }
        } catch (UncheckedIOException | IllegalArgumentException e) {
            System.err.println("[AudioSource] " + entity().name() + ": " + e.getMessage());
        }
    }
}
