package org.zeronura.nulzs.mcp;

import org.zeronura.nulzs.core.EngineVersion;
import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.project.ProjectCreator;
import org.zeronura.nulzs.project.ProjectInfo;
import org.zeronura.nulzs.project.Projects;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Model Context Protocol (MCP) stdio server for Ryu3D.
 *
 * <p>Exposes project, scene, asset, and build tools over newline-delimited JSON-RPC 2.0 so AI agents such as
 * Claude Code, Cursor, Codex, and Antigravity can inspect and work on Ryu3D projects directly.
 */
public final class RyuMcpServer {

    private static final String PROTOCOL_VERSION = "2024-11-05";

    private final Path projectsRoot;
    private final Path settingsFile;

    public RyuMcpServer(Path projectsRoot, Path settingsFile) {
        this.projectsRoot = projectsRoot;
        this.settingsFile = settingsFile;
    }

    public static void main(String[] args) throws IOException {
        PrintStream rpcOut = System.out;
        System.setOut(System.err);
        new RyuMcpServer(Projects.DEFAULT_ROOT, Projects.SETTINGS_FILE).serve(System.in, rpcOut);
    }

    /** Reads newline-delimited JSON-RPC requests from {@code in} and writes responses to {@code out}. */
    public void serve(InputStream in, PrintStream out) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = reader.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String response = handleLine(trimmed);
            if (response != null) {
                out.println(response);
                out.flush();
            }
        }
    }

    /** Processes one JSON-RPC message; returns null for notifications that expect no reply. */
    public String handleLine(String jsonLine) {
        Object id = null;
        try {
            Map<String, Object> request = Json.parseObject(jsonLine);
            id = request.get("id");
            boolean hasId = request.containsKey("id") && id != null;
            String method = Json.string(request, "method", "");
            if (method.isEmpty()) {
                return hasId ? errorResponse(id, -32600, "Missing method") : null;
            }
            if (!hasId || method.startsWith("notifications/")) {
                return null;
            }
            Map<String, Object> params = mapOrEmpty(request.get("params"));
            Object result = switch (method) {
                case "initialize" -> handleInitialize();
                case "ping" -> Map.of();
                case "tools/list" -> Map.of("tools", toolDefinitions());
                case "tools/call" -> handleToolCall(params);
                default -> throw new RpcException(-32601, "Method not found: " + method);
            };
            return successResponse(id, result);
        } catch (RpcException ex) {
            return id != null ? errorResponse(id, ex.code, ex.getMessage()) : null;
        } catch (IllegalArgumentException ex) {
            return errorResponse(id, -32700, "Invalid JSON: " + ex.getMessage());
        } catch (Exception ex) {
            return id != null ? errorResponse(id, -32603, ex.getMessage() != null ? ex.getMessage() : "Internal error") : null;
        }
    }

    private Map<String, Object> handleInitialize() {
        Map<String, Object> serverInfo = new LinkedHashMap<>();
        serverInfo.put("name", "ryu3d");
        serverInfo.put("version", EngineVersion.current());

        Map<String, Object> capabilities = new LinkedHashMap<>();
        capabilities.put("tools", Map.of());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", PROTOCOL_VERSION);
        result.put("capabilities", capabilities);
        result.put("serverInfo", serverInfo);
        result.put("instructions", "Ryu3D game engine MCP server. Use list_projects or create_project to inspect or create games under projects/.");
        return result;
    }

    private Map<String, Object> handleToolCall(Map<String, Object> params) {
        String name = Json.string(params, "name", "");
        if (name.isEmpty()) {
            throw new RpcException(-32602, "Missing tool name");
        }
        Map<String, Object> args = mapOrEmpty(params.get("arguments"));
        try {
            String output = switch (name) {
                case "list_projects" -> toolListProjects();
                case "create_project" -> toolCreateProject(args);
                case "get_project_info" -> toolGetProjectInfo(args);
                case "list_scenes" -> toolListScenes(args);
                case "read_scene" -> toolReadScene(args);
                case "list_assets" -> toolListAssets(args);
                case "build_project" -> toolBuildProject(args);
                case "set_default_project" -> toolSetDefaultProject(args);
                default -> throw new RpcException(-32602, "Unknown tool: " + name);
            };
            return toolResult(output, false);
        } catch (RpcException ex) {
            throw ex;
        } catch (Exception ex) {
            return toolResult("Error: " + (ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName()), true);
        }
    }

    private String toolListProjects() {
        String active = Projects.activeProject(settingsFile).orElse(null);
        List<Map<String, Object>> items = new ArrayList<>();
        for (ProjectInfo project : Projects.list(projectsRoot)) {
            items.add(projectSummary(project, active));
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("projectsRoot", projectsRoot.toAbsolutePath().toString());
        payload.put("defaultProject", active);
        payload.put("count", items.size());
        payload.put("projects", items);
        return Json.pretty(payload);
    }

    private String toolCreateProject(Map<String, Object> args) throws IOException {
        String name = requiredString(args, "name");
        String template = Json.string(args, "template", "third-person").trim().toLowerCase(Locale.ROOT);
        String description = Json.string(args, "description", "");
        ProjectCreator creator = new ProjectCreator(projectsRoot, null);
        ProjectInfo created = switch (template) {
            case "third-person", "third_person", "starter" -> creator.createThirdPersonProject(name, description);
            case "blank", "scene", "3d" -> creator.createSceneProject(name, description);
            default -> throw new IllegalArgumentException("Unsupported template '" + template + "'. Use 'third-person' or 'blank'.");
        };
        return Json.pretty(projectSummary(created, Projects.activeProject(settingsFile).orElse(null)));
    }

    private String toolGetProjectInfo(Map<String, Object> args) throws IOException {
        ProjectInfo project = resolveProject(requiredString(args, "project"));
        String active = Projects.activeProject(settingsFile).orElse(null);
        Map<String, Object> info = new LinkedHashMap<>(projectSummary(project, active));
        info.put("hasOwnBuild", project.hasOwnBuild());
        info.put("sourceRoot", project.sourceRoot().toAbsolutePath().toString());
        info.put("assetsDirectory", project.assetsDirectory().toAbsolutePath().toString());
        info.put("scenes", findRelativeFiles(project.assetsDirectory(), ".scene"));
        info.put("scripts", findRelativeFiles(project.sourceRoot(), ".java"));
        return Json.pretty(info);
    }

    private String toolListScenes(Map<String, Object> args) throws IOException {
        ProjectInfo project = resolveProject(requiredString(args, "project"));
        List<String> scenes = findRelativeFiles(project.assetsDirectory(), ".scene");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", project.name());
        payload.put("scenes", scenes);
        return Json.pretty(payload);
    }

    private String toolReadScene(Map<String, Object> args) throws IOException {
        ProjectInfo project = resolveProject(requiredString(args, "project"));
        String sceneArg = requiredString(args, "scene");
        Path assetsDir = project.assetsDirectory().toAbsolutePath().normalize();
        Path scenePath = assetsDir.resolve(sceneArg).normalize();
        if (!scenePath.startsWith(assetsDir)) {
            throw new IllegalArgumentException("Scene path must stay inside the project's assets directory.");
        }
        if (!Files.isRegularFile(scenePath)) {
            throw new IllegalArgumentException("Scene file not found: " + sceneArg);
        }
        String raw = Files.readString(scenePath);
        Object parsed = Json.parse(raw);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", project.name());
        payload.put("scene", assetsDir.relativize(scenePath).toString().replace('\\', '/'));
        payload.put("data", parsed);
        return Json.pretty(payload);
    }

    private String toolListAssets(Map<String, Object> args) throws IOException {
        ProjectInfo project = resolveProject(requiredString(args, "project"));
        String extension = Json.string(args, "extension", "").trim().toLowerCase(Locale.ROOT);
        if (!extension.isEmpty() && !extension.startsWith(".")) {
            extension = "." + extension;
        }
        List<String> files = findRelativeFiles(project.assetsDirectory(), extension);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", project.name());
        payload.put("count", files.size());
        payload.put("assets", files);
        return Json.pretty(payload);
    }

    private String toolBuildProject(Map<String, Object> args) throws IOException, InterruptedException {
        ProjectInfo project = resolveProject(requiredString(args, "project"));
        Path workDir = project.hasOwnBuild() ? project.directory() : Path.of(".");
        String mvn = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "mvn.cmd" : "mvn";
        ProcessBuilder pb = new ProcessBuilder(mvn, "-q", "compile")
                .directory(workDir.toFile())
                .redirectErrorStream(true);
        Process process = pb.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(120, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new IOException("Maven build timed out after 120 seconds.");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", project.name());
        payload.put("success", process.exitValue() == 0);
        payload.put("exitCode", process.exitValue());
        payload.put("output", output.strip());
        return Json.pretty(payload);
    }

    private String toolSetDefaultProject(Map<String, Object> args) throws IOException {
        String name = Json.string(args, "project", "").trim();
        if (name.isEmpty()) {
            Projects.setActiveProject(settingsFile, null);
            return Json.pretty(Map.of("defaultProject", ""));
        }
        ProjectInfo project = resolveProject(name);
        Projects.setActiveProject(settingsFile, project.name());
        return Json.pretty(Map.of("defaultProject", project.name()));
    }

    private ProjectInfo resolveProject(String name) {
        return Projects.find(projectsRoot, name)
                .orElseThrow(() -> new IllegalArgumentException("Project not found: " + name));
    }

    private static Map<String, Object> projectSummary(ProjectInfo project, String activeProject) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", project.name());
        map.put("description", project.description());
        map.put("gameClass", project.gameClass());
        map.put("width", project.width());
        map.put("height", project.height());
        map.put("compiled", Files.isDirectory(project.classesDirectory()));
        map.put("isDefault", activeProject != null && project.name().equalsIgnoreCase(activeProject));
        map.put("directory", project.directory().toAbsolutePath().toString());
        return map;
    }

    private static List<String> findRelativeFiles(Path root, String extension) throws IOException {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(p -> root.relativize(p).toString().replace('\\', '/'))
                    .filter(rel -> extension.isEmpty() || rel.toLowerCase(Locale.ROOT).endsWith(extension))
                    .sorted()
                    .toList();
        }
    }

    private static List<Map<String, Object>> toolDefinitions() {
        return List.of(
                tool("list_projects", "List all Ryu3D projects under projects/ with metadata and build status.",
                        Map.of(), List.of()),
                tool("create_project", "Create a new Ryu3D game project with its own pom.xml, starter scene, and Game class.",
                        Map.of(
                                "name", prop("string", "Project name in PascalCase (e.g. SpaceRacer)."),
                                "template", prop("string", "Template to use: 'third-person' (default) or 'blank'."),
                                "description", prop("string", "Optional short project description.")
                        ), List.of("name")),
                tool("get_project_info", "Inspect a Ryu3D project's settings, scenes, scripts, and paths.",
                        Map.of("project", prop("string", "Project name or folder name.")), List.of("project")),
                tool("list_scenes", "List all .scene files in a project's assets/ directory.",
                        Map.of("project", prop("string", "Project name or folder name.")), List.of("project")),
                tool("read_scene", "Read and parse a .scene JSON file from a project's assets/ directory.",
                        Map.of(
                                "project", prop("string", "Project name or folder name."),
                                "scene", prop("string", "Relative path under assets/, e.g. scenes/Main.scene.")
                        ), List.of("project", "scene")),
                tool("list_assets", "List asset files in a project's assets/ directory, optionally filtered by extension.",
                        Map.of(
                                "project", prop("string", "Project name or folder name."),
                                "extension", prop("string", "Optional file extension filter (e.g. png, ogg, glb, scene).")
                        ), List.of("project")),
                tool("build_project", "Compile a Ryu3D project with Maven and return build status and compiler diagnostics.",
                        Map.of("project", prop("string", "Project name or folder name.")), List.of("project")),
                tool("set_default_project", "Set or clear the default project launched by ./engine run.",
                        Map.of("project", prop("string", "Project name to set as default, or empty string to clear.")), List.of())
        );
    }

    private static Map<String, Object> tool(String name, String description, Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty()) {
            schema.put("required", required);
        }
        Map<String, Object> def = new LinkedHashMap<>();
        def.put("name", name);
        def.put("description", description);
        def.put("inputSchema", schema);
        return def;
    }

    private static Map<String, Object> prop(String type, String description) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", type);
        map.put("description", description);
        return map;
    }

    private static Map<String, Object> toolResult(String text, boolean isError) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "text");
        item.put("text", text);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", List.of(item));
        result.put("isError", isError);
        return result;
    }

    private static String successResponse(Object id, Object result) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("result", result);
        return Json.compact(response);
    }

    private static String errorResponse(Object id, int code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("error", error);
        return Json.compact(response);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOrEmpty(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private static String requiredString(Map<String, Object> args, String key) {
        String value = Json.string(args, key, "").trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Missing required argument: " + key);
        }
        return value;
    }

    private static final class RpcException extends RuntimeException {
        final int code;

        RpcException(int code, String message) {
            super(message);
            this.code = code;
        }
    }
}
