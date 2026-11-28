package org.zeronura.nulzs.project;

import org.zeronura.nulzs.studio.ScriptCompiler;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.zip.ZipInputStream;

/** Opens the user's workshop copy or extracts the bundled sample on first use. */
public final class SkyglassSample {
    private static final String GAME = "org.ryu3d.samples.skyglass.SkyglassGame";

    private SkyglassSample() {}

    public static void main(String[] args) throws IOException {
        System.out.println(open(Projects.DEFAULT_ROOT).directory());
    }

    public static ProjectInfo open(Path projects) throws IOException {
        Files.createDirectories(projects);
        String name = "Skyglass";
        for (int copy = 2; Files.exists(projects.resolve(name)); copy++) {
            Path existing = projects.resolve(name);
            if (Files.isRegularFile(existing.resolve(".skyglass-workshop")) && Files.isRegularFile(existing.resolve(ProjectInfo.FILE_NAME))) {
                ProjectInfo project = ProjectInfo.load(existing);
                if (GAME.equals(project.gameClass())) return project;
            }
            name = "Skyglass" + copy;
        }
        // Stage outside the project list. Publish the complete, playable folder in a single move.
        Path stage = Files.createTempDirectory(projects.toAbsolutePath().getParent(), ".skyglass-");
        try {
            try (var stream = SkyglassSample.class.getResourceAsStream("/samples/Skyglass.zip")) {
                if (stream != null) unpack(stream, stage);
                else copyFromCheckout(stage);
            }
            Files.writeString(stage.resolve(".skyglass-workshop"), "1\n");
            Files.writeString(stage.resolve(".gitignore"), "target/\n");
            Files.writeString(stage.resolve("pom.xml"), ProjectCreator.pomSource(name));
            new ProjectInfo(name, stage, GAME, "Restore a storm observatory and tune its final transmission.",
                    1280, 720, true, false).save();
            Path destination = projects.resolve(name);
            Files.move(stage, destination);
            return ProjectInfo.load(destination);
        } finally {
            if (Files.exists(stage)) {
                try (var paths = Files.walk(stage)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void unpack(InputStream stream, Path stage) throws IOException {
        try (var zip = new ZipInputStream(stream)) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.isDirectory()) continue;
                Path file = stage.resolve(entry.getName()).normalize();
                if (!file.startsWith(stage)) throw new IOException("Invalid sample entry");
                Files.createDirectories(file.getParent());
                Files.copy(zip, file);
            }
        }
    }

    // An IDE can compile the engine directly without running Maven's sample bundling step.
    private static void copyFromCheckout(Path stage) throws IOException {
        Path source = Path.of("samples", "Skyglass");
        if (!Files.isRegularFile(source.resolve("FIELD_GUIDE.md"))) throw new IOException("Bundled Skyglass sample is missing");
        Files.copy(source.resolve("FIELD_GUIDE.md"), stage.resolve("FIELD_GUIDE.md"));
        for (String folder : new String[]{"assets", "src"}) {
            try (var paths = Files.walk(source.resolve(folder))) {
                for (Path path : paths.filter(Files::isRegularFile).toList()) {
                    Path target = stage.resolve(source.relativize(path));
                    Files.createDirectories(target.getParent());
                    Files.copy(path, target);
                }
            }
        }
        ScriptCompiler.compileProject(stage.resolve("src/main/java"), stage.resolve("target/classes"));
    }
}
