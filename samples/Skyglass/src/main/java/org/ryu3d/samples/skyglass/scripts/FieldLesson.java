package org.ryu3d.samples.skyglass.scripts;

import org.zeronura.nulzs.scene.Component;
import org.zeronura.nulzs.scene.GameCanvas;
import org.zeronura.nulzs.scene.Scene;

import java.util.HashMap;
import java.util.Map;

/** Widgets stay editable in the Canvas designer. Bindings let the mission update their copy during play. */
public abstract class FieldLesson extends Component {
    private final Map<String, GameCanvas.Widget> readouts = new HashMap<>();
    private boolean playingScore;

    @Override protected void start() {
        for (var widget : scene().gameCanvas().widgets) readouts.put(widget.binding, widget);
        if (engine().audio().isAvailable()) {
            engine().audio().music().play(scene().assets().resolve("audio/AboveTheClouds.ogg"), true, .6f, .65f);
            playingScore = true;
        }
    }

    protected final void caption(String binding, String text) {
        var widget = readouts.get(binding);
        if (widget != null) widget.text = text;
    }

    protected final void finish(String result) {
        caption("result", result);
        scene().gameCanvas().show(GameCanvas.Page.TITLE);
        input().setCursorCaptured(false);
        stopScore();
    }

    @Override protected void onExitScene(Scene scene) { stopScore(); }

    private void stopScore() {
        if (playingScore) {
            engine().audio().music().silence(.35f);
            playingScore = false;
        }
    }
}
