package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.data.Json;
import org.zeronura.nulzs.scene.Entity;
import org.zeronura.nulzs.scene.PrefabLinks;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Groups linked members by their nearest instance root, including nested placements of the same prefab. */
final class PrefabUsages {
    private PrefabUsages() {}

    private record Member(String id, String name, String parent, Path asset, boolean root, int overrides) {}

    private static Path asset(Path root, PrefabLinks.Link link) {
        if (link == null) return null;
        try {
            Path relative = Path.of(link.asset());
            Path file = root.resolve(relative).normalize();
            return relative.isAbsolute() || !file.startsWith(root) ? null : file;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    static boolean matches(Entity entity, Path root, Path target) {
        return entity != null && !entity.isDestroyed() && target.equals(asset(root, entity.prefabLink()));
    }

    static List<AssetUsages.Use> live(Path root, Path target, SceneDocument doc) {
        List<Member> members = new ArrayList<>();
        for (var entity : doc.scene.entities()) {
            if (entity.isDestroyed()) continue;
            var link = entity.prefabLink();
            boolean linked = matches(entity, root, target);
            members.add(new Member(doc.idOf(entity), entity.name(), entity.parent() == null ? null : doc.idOf(entity.parent()),
                    linked ? target : null, linked && link.root(), linked ? doc.prefabOverrides(entity).size() : 0));
        }
        Map<Path, List<AssetUsages.Use>> results = new HashMap<>();
        group(AssetUsages.normalize(doc.file), members, results);
        return results.getOrDefault(target, List.of());
    }

    static void index(Path root, Path scene, List<Map<String, Object>> entities, ClassLoader loader,
                      Map<Path, List<AssetUsages.Use>> results) {
        List<Member> members = new ArrayList<>();
        for (var entity : entities) {
            var link = PrefabLinks.read(entity);
            Path file = asset(root, link);
            members.add(new Member(Json.string(entity, "id", ""), Json.string(entity, "name", "Entity"),
                    Json.string(entity, "parent", null), file, link != null && link.root(),
                    file == null ? 0 : PrefabLinks.overrides(entity, loader).size()));
        }
        group(scene, members, results);
    }

    private static void group(Path scene, List<Member> members, Map<Path, List<AssetUsages.Use>> results) {
        Map<String, Member> byId = new HashMap<>();
        for (var member : members) byId.putIfAbsent(member.id, member);
        Map<Member, Integer> counts = new LinkedHashMap<>();
        for (var member : members) {
            if (member.asset == null) continue;
            Member owner = member;
            Member ancestor = member;
            var visited = new HashSet<String>();
            while (!owner.root && ancestor.parent != null && visited.add(ancestor.id)) {
                ancestor = byId.get(ancestor.parent);
                if (ancestor == null) break;
                if (member.asset.equals(ancestor.asset)) owner = ancestor;
            }
            counts.merge(owner, member.overrides, Integer::sum);
        }
        counts.forEach((member, count) -> {
            String id = byId.get(member.id) == member ? member.id : "";
            var use = new AssetUsages.Use(scene, id, member.name, count, !member.root);
            results.computeIfAbsent(member.asset, ignored -> new ArrayList<>()).add(use);
        });
    }
}
