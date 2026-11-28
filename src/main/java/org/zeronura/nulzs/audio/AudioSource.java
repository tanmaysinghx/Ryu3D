package org.zeronura.nulzs.audio;

import org.joml.Vector3f;
import org.zeronura.nulzs.scene.Asset;
import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.Range;

import java.io.UncheckedIOException;

/** Plays an Ogg one-shot through the selected mixer group. 3D SFX are positioned at the entity. */
public class AudioSource extends Component {
    @Asset({"ogg"})
    public String clip = "";
    @Range(min = 0, max = 1)
    public float volume = 1f;
    public AudioMixer.Group group = AudioMixer.Group.SFX;
    public boolean playOnStart = true;

    @Override
    protected void start() {
        if (playOnStart) play();
    }

    public void play() {
        if (engine() == null || clip == null || clip.isBlank()) return;
        try {
            AudioClip sound = engine().assets().sound(clip.trim(), group != AudioMixer.Group.SFX);
            float gain = Math.clamp(volume, 0f, 1f);
            if (group == AudioMixer.Group.SFX && scene().has3D()) {
                engine().audio().playAt(sound, transform().worldPosition(new Vector3f()), gain, 1f, 1f, 100f);
            } else {
                engine().audio().playRelative(sound, gain, 1f, group);
            }
        } catch (UncheckedIOException | IllegalArgumentException e) {
            System.err.println("[AudioSource] " + entity().name() + ": " + e.getMessage());
        }
    }
}
