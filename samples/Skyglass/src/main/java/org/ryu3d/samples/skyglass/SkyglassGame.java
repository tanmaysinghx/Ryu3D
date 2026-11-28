package org.ryu3d.samples.skyglass;

import org.zeronura.nulzs.core.Engine;
import org.zeronura.nulzs.core.Game;
import org.zeronura.nulzs.scene.FileScene;

public final class SkyglassGame implements Game {
    @Override public void start(Engine engine) {
        engine.scenes().set(new FileScene("scenes/Main.scene"));
    }
}
