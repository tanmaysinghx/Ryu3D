package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.audio.AudioMixer;
import org.zeronura.nulzs.ui.Rect;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

final class AudioMixerDialog extends Dialog {
    private final StudioScene studio;
    private final AudioMixer original;
    private AudioMixer mix;
    private final List<String> clips;
    private String clip;

    AudioMixerDialog(StudioScene studio) throws IOException {
        super("Project Audio Mixer", 550, 340);
        this.studio = studio;
        original = studio.engine().audio().projectMix();
        mix = original;
        try (var files = Files.walk(studio.assetsRoot())) {
            clips = files.filter(Files::isRegularFile).filter(f -> f.toString().toLowerCase(Locale.ROOT).endsWith(".ogg"))
                    .map(studio::assetPath).sorted().toList();
        }
        clip = clips.isEmpty() ? "" : clips.getFirst();
    }

    @Override void body(Ui ui, Rect area) {
        float x = area.x(), y = area.y(), w = area.width();
        ui.text("Clip", x, y + 4, Theme.TEXT_MUTED);
        ui.dropdown("mixClip", new Rect(x + 70, y, w - 70, 26), clip.isEmpty() ? "No Ogg clips in project" : clip,
                clips, i -> clip = clips.get(i));
        y += 46;
        for (var group : AudioMixer.Group.values()) {
            String name = group == AudioMixer.Group.MUSIC ? "Music" : group.name();
            ui.text(name, x, y + 5, Theme.TEXT);
            ui.slider("gain" + group, new Rect(x + 70, y, w - 165, 26), Math.round(mix.gain(group) * 100),
                    0, 100, true, v -> {
                        mix = mix.with(group, (float) v / 100);
                        studio.engine().audio().setProjectMix(mix);
                    });
            if (!clip.isEmpty() && ui.button("listen" + group, "Audition", new Rect(x + w - 86, y, 86, 26))) {
                studio.previewSound(clip, 1, group);
            }
            y += 42;
        }
        int pressed = buttons(ui, area, List.of("Cancel", "Save Mix"), 1);
        if (pressed == 0) cancel();
        if (pressed == 1) {
            try {
                mix.write(studio.assetsRoot().resolve(AudioMixer.FILE));
                studio.status("Saved project audio mixer", false);
                close();
            } catch (IOException e) {
                studio.status("Could not save mixer: " + e.getMessage(), true);
            }
        }
    }

    @Override void cancel() {
        studio.engine().audio().setProjectMix(original);
        close();
    }
}
