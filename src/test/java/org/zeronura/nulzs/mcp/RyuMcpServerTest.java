package org.zeronura.nulzs.mcp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zeronura.nulzs.data.Json;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RyuMcpServerTest {

    @TempDir
    Path tempDir;

    @Test
    void initializeAndToolsListFollowMcpProtocol() {
        RyuMcpServer server = new RyuMcpServer(tempDir.resolve("projects"), tempDir.resolve("engine.properties"));

        Map<String, Object> initResp = Json.parseObject(server.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2024-11-05\"}}"));
        Map<String, Object> initResult = Json.object(initResp, "result");
        assertEquals("2024-11-05", Json.string(initResult, "protocolVersion"));
        assertEquals("ryu3d", Json.string(Json.object(initResult, "serverInfo"), "name"));

        // Notifications must not produce a response
        assertNull(server.handleLine("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));

        Map<String, Object> listResp = Json.parseObject(server.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}"));
        List<Map<String, Object>> tools = Json.objects(Json.object(listResp, "result"), "tools");
        List<String> names = tools.stream().map(t -> Json.string(t, "name")).toList();
        assertTrue(names.containsAll(List.of(
                "list_projects", "create_project", "get_project_info",
                "list_scenes", "read_scene", "list_assets", "build_project", "set_default_project")));
    }

    @Test
    void createListInspectAndReadSceneEndToEnd() {
        Path projectsRoot = tempDir.resolve("projects");
        Path settings = tempDir.resolve("engine.properties");
        RyuMcpServer server = new RyuMcpServer(projectsRoot, settings);

        Map<String, Object> createResp = callTool(server, 10, "create_project", Map.of(
                "name", "SpaceRacer",
                "template", "blank",
                "description", "Arcade racer"));
        assertFalse(Json.bool(createResp, "isError", true));

        Map<String, Object> listResp = callTool(server, 11, "list_projects", Map.of());
        Map<String, Object> listData = Json.parseObject(textOf(listResp));
        assertEquals(1, Json.integer(listData, "count"));

        Map<String, Object> infoResp = callTool(server, 12, "get_project_info", Map.of("project", "SpaceRacer"));
        Map<String, Object> infoData = Json.parseObject(textOf(infoResp));
        assertEquals("SpaceRacer", Json.string(infoData, "name"));
        assertFalse(Json.list(infoData, "scenes").isEmpty());
        assertFalse(Json.list(infoData, "scripts").isEmpty());

        String firstScene = (String) Json.list(infoData, "scenes").get(0);
        Map<String, Object> sceneResp = callTool(server, 13, "read_scene", Map.of(
                "project", "SpaceRacer",
                "scene", firstScene));
        assertFalse(Json.bool(sceneResp, "isError", true));
        Map<String, Object> sceneData = Json.parseObject(textOf(sceneResp));
        assertEquals(firstScene, Json.string(sceneData, "scene"));
        assertNotNull(sceneData.get("data"));

        Map<String, Object> defResp = callTool(server, 14, "set_default_project", Map.of("project", "SpaceRacer"));
        assertEquals("SpaceRacer", Json.string(Json.parseObject(textOf(defResp)), "defaultProject"));
    }

    @Test
    void rejectsPathTraversalAndMissingProjects() {
        RyuMcpServer server = new RyuMcpServer(tempDir.resolve("projects"), tempDir.resolve("engine.properties"));
        callTool(server, 1, "create_project", Map.of("name", "TestGame", "template", "blank"));

        Map<String, Object> traversal = callTool(server, 2, "read_scene", Map.of(
                "project", "TestGame",
                "scene", "../../secret.txt"));
        assertTrue(Json.bool(traversal, "isError", false));

        Map<String, Object> missing = callTool(server, 3, "get_project_info", Map.of("project", "DoesNotExist"));
        assertTrue(Json.bool(missing, "isError", false));
    }

    private static Map<String, Object> callTool(RyuMcpServer server, int id, String name, Map<String, Object> args) {
        Map<String, Object> req = Map.of(
                "jsonrpc", "2.0",
                "id", id,
                "method", "tools/call",
                "params", Map.of("name", name, "arguments", args));
        Map<String, Object> resp = Json.parseObject(server.handleLine(Json.compact(req)));
        return Json.object(resp, "result");
    }

    private static String textOf(Map<String, Object> toolResult) {
        return Json.string(Json.objects(toolResult, "content").get(0), "text");
    }
}
