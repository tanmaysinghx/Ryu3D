package org.zeronura.nulzs.scene;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.audio.AudioMixer;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.input.ProjectInputActions;
import org.zeronura.nulzs.navigation.NavigationAgent;
import org.zeronura.nulzs.project.ProjectCreator;
import org.zeronura.nulzs.project.ProjectInfo;
import org.zeronura.nulzs.project.SkyglassSample;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class SkyglassSampleTest {
    @TempDir Path root;

    @Test void unrelatedProjectsAndLearnerEditsSurviveOpeningTheTutorialAgain() throws Exception {
        var other = new ProjectCreator(root, null).createSceneProject("Skyglass", "A user's own game");
        var sample = SkyglassSample.open(root);
        assertEquals("Skyglass2", sample.name());
        Path notes = sample.directory().resolve("FIELD_GUIDE.md");
        assertTrue(Files.readString(notes).contains("Master courier"));
        Files.writeString(notes, "My exercises");
        assertEquals(sample, SkyglassSample.open(root));
        assertEquals("My exercises", Files.readString(notes));
        assertEquals(other, ProjectInfo.load(other.directory()));
    }

    @Test void shippedBytecodeLoadsEverySceneAndTheGuidePointsToLiveObjects() throws Exception {
        var project = SkyglassSample.open(root);
        Path assets = project.assetsDirectory();
        assertFalse(ProjectInputActions.read(assets.resolve(ProjectInputActions.FILE)).actions().isEmpty());
        assertTrue(AudioMixer.read(assets.resolve(AudioMixer.FILE)).music() > 0);
        try (var loader = new URLClassLoader(new URL[]{project.classesDirectory().toUri().toURL()}, getClass().getClassLoader())) {
            assertInstanceOf(org.zeronura.nulzs.core.Game.class, loader.loadClass(project.gameClass()).getConstructor().newInstance());
            var scenes = new HashMap<String, Map<String, Entity>>();
            for (String name : new String[]{"Main", "Uplink", "Garden"}) {
                String file = "scenes/" + name + ".scene";
                var json = SceneFile.read(assets.resolve(file));
                var objects = new HashMap<String, Entity>();
                var problems = new ArrayList<String>();
                SceneFile.buildEntities(Json.objects(json, "entities"), loader, objects, new HashMap<>(), false, problems);
                var canvas = GameCanvas.fromJson(Json.object(json, "canvas"), problems);
                assertTrue(problems.isEmpty(), problems.toString());
                assertEquals(GameCanvas.Page.HUD, canvas.page());
                for (var widget : canvas.widgets) {
                    if (widget.action == GameCanvas.Action.LOAD_SCENE) assertTrue(Files.isRegularFile(assets.resolve(widget.target)));
                }
                scenes.put(file, objects);
            }
            var lessons = Json.objects(SceneFile.read(assets.resolve("tutorial/field-guide.json")), "lessons");
            assertEquals(12, lessons.size());
            for (var lesson : lessons) {
                assertNotNull(scenes.get(lesson.get("scene")).get(lesson.get("entity")), lesson.toString());
            }
            var agent = scenes.get("scenes/Main.scene").get("warden").require(NavigationAgent.class);
            for (var point : agent.patrolRoute.children()) {
                assertTrue(agent.surface.mesh().path(agent.transform().position, point.transform().position).reachable());
            }
        }
    }
}
