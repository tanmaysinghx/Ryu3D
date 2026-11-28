package org.zeronura.nulzs.audio;

import org.zeronura.nulzs.scene.SceneFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** The project's authored bus gains, applied in addition to the player's volume settings. */
public record AudioMixer(float music, float sfx, float ui) {
    public enum Group { MUSIC, SFX, UI }
    public static final String FILE = "settings/audio-mixer.json";
    public static final AudioMixer UNITY = new AudioMixer(1, 1, 1);

    public AudioMixer {
        music = unit(music);
        sfx = unit(sfx);
        ui = unit(ui);
    }

    private static float unit(float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Mixer volume must be finite");
        return Math.clamp(value, 0f, 1f);
    }

    public static AudioMixer read(Path file) throws IOException {
        if (Files.notExists(file)) return UNITY;
        Map<String, Object> json = SceneFile.read(file);
        return new AudioMixer(gain(json, "music"), gain(json, "sfx"), gain(json, "ui"));
    }

    private static float gain(Map<String, Object> json, String key) {
        if (!json.containsKey(key)) return 1;
        if (json.get(key) instanceof Number n) return n.floatValue();
        throw new IllegalArgumentException("Invalid mixer volume for " + key);
    }

    public void write(Path file) throws IOException {
        SceneFile.write(file, Map.of("music", music, "sfx", sfx, "ui", ui));
    }

    public float gain(Group group) {
        return switch (group) { case MUSIC -> music; case SFX -> sfx; case UI -> ui; };
    }

    public AudioMixer with(Group group, float value) {
        return switch (group) {
            case MUSIC -> new AudioMixer(value, sfx, ui);
            case SFX -> new AudioMixer(music, value, ui);
            case UI -> new AudioMixer(music, sfx, value);
        };
    }
}
