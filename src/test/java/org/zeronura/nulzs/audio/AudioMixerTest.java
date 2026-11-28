package org.zeronura.nulzs.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

class AudioMixerTest {
    @Test void projectLevelsAreIndependentAndSurviveSave(@TempDir Path dir) throws IOException {
        Path file = dir.resolve(AudioMixer.FILE);
        assertEquals(AudioMixer.UNITY, AudioMixer.read(file));
        var mix = AudioMixer.UNITY.with(AudioMixer.Group.UI, .15f).with(AudioMixer.Group.SFX, .8f);
        mix.write(file);
        assertEquals(mix, AudioMixer.read(file));
        Files.writeString(file, "{\"music\":0.4}");
        assertEquals(new AudioMixer(.4f, 1, 1), AudioMixer.read(file));
    }
}
