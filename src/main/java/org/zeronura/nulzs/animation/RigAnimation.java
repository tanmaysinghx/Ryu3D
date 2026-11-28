package org.zeronura.nulzs.animation;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.zeronura.nulzs.scene.ComponentFields;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/** Scene-owned FK rotation and two-bone IK target tracks, sampled at fractional frames. */
public final class RigAnimation {
    public static final int FPS = 30;

    public record Channel(String joint, String middle, String root) {
        public static Channel fk(String joint) { return new Channel(joint, "", ""); }
        public boolean ik() { return !middle.isEmpty(); }
    }

    public record Pose(Vector3f value, Vector3f pole) {}
    private record Key(Vector3f value, Vector3f pole, Quaternionf rotation) {}
    private final Map<Channel, NavigableMap<Integer, Key>> tracks = new LinkedHashMap<>();
    private int lastFrame;
    int revision;

    public boolean isEmpty() { return tracks.isEmpty(); }
    public int lastFrame() { return lastFrame; }
    Set<Channel> channels() { return tracks.keySet(); }

    public Channel ikFor(String endJoint) {
        for (Channel channel : tracks.keySet()) {
            if (channel.ik() && channel.joint.equals(endJoint)) return channel;
        }
        return null;
    }

    /** Keep the end joint's keyed targets when its chain is reassigned. */
    public boolean rebindIk(Channel channel) {
        if (!channel.ik()) return false;
        Channel previous = ikFor(channel.joint);
        if (previous == null || previous.equals(channel)) return false;
        tracks.put(channel, tracks.remove(previous));
        revision++;
        return true;
    }

    public List<Integer> frames(Channel channel) {
        var keys = tracks.get(channel);
        return keys == null ? List.of() : List.copyOf(keys.keySet());
    }

    public void key(Channel channel, int frame, Vector3f value, Vector3f pole) {
        if (frame < 0 || !value.isFinite() || !pole.isFinite() || channel.joint().isBlank()
                || channel.middle().isEmpty() != channel.root().isEmpty()) return;
        float radians = (float) (Math.PI / 180);
        rebindIk(channel);
        var rotation = channel.ik() ? null : new Quaternionf().rotationYXZ(value.y * radians, value.x * radians, value.z * radians);
        tracks.computeIfAbsent(channel, ignored -> new TreeMap<>())
                .put(frame, new Key(new Vector3f(value), new Vector3f(pole), rotation));
        lastFrame = Math.max(lastFrame, frame);
        revision++;
    }

    public void remove(Channel channel, int frame) {
        var keys = tracks.get(channel);
        if (keys == null || keys.remove(frame) == null) return;
        if (keys.isEmpty()) tracks.remove(channel);
        if (frame == lastFrame) lastFrame = tracks.values().stream().mapToInt(NavigableMap::lastKey).max().orElse(0);
        revision++;
    }

    // Outside a track's own key range, hold its nearest key. All tracks share the same loop length.
    void sample(Channel channel, double frame, Vector3f value, Vector3f pole, Quaternionf rotation) {
        var keys = tracks.get(channel);
        var a = keys.floorEntry((int) Math.floor(frame));
        var b = keys.ceilingEntry((int) Math.ceil(frame));
        if (a == null) a = keys.firstEntry();
        if (b == null) b = keys.lastEntry();
        int start = a.getKey(), end = b.getKey();
        float t = start == end ? 0 : (float) ((frame - start) / (end - start));
        Key first = a.getValue(), second = b.getValue();
        value.set(first.value).lerp(second.value, t);
        pole.set(first.pole).lerp(second.pole, t);
        if (!channel.ik()) rotation.set(first.rotation).slerp(second.rotation, t);
    }

    /** Inspector values, preserving the Euler spelling of an existing rotation key. */
    public Pose pose(Channel channel, int frame, Vector3f initialValue) {
        var keys = tracks.get(channel);
        Vector3f value = new Vector3f(initialValue), pole = new Vector3f();
        if (keys != null) {
            Quaternionf rotation = new Quaternionf();
            sample(channel, frame, value, pole, rotation);
            if (!channel.ik() && !keys.containsKey(frame)) {
                rotation.getEulerAnglesYXZ(value).mul((float) (180 / Math.PI));
            }
        }
        return new Pose(value, pole);
    }

    public List<Object> save() {
        List<Object> result = new ArrayList<>();
        tracks.forEach((channel, keys) -> {
            Map<String, Object> track = new LinkedHashMap<>();
            track.put("joint", channel.joint);
            if (channel.ik()) {
                track.put("middle", channel.middle);
                track.put("root", channel.root);
            }
            List<Object> points = new ArrayList<>();
            keys.forEach((frame, key) -> {
                var row = new ArrayList<Object>();
                row.add(frame);
                row.add(ComponentFields.vector(key.value));
                if (channel.ik()) row.add(ComponentFields.vector(key.pole));
                points.add(row);
            });
            track.put("keys", points);
            result.add(track);
        });
        return result;
    }

    public void load(Object data) {
        tracks.clear();
        lastFrame = 0;
        revision++;
        if (!(data instanceof List<?> entries)) return;
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> track) || !(track.get("joint") instanceof String joint)
                    || !(track.get("keys") instanceof List<?> keys)) continue;
            Channel channel = new Channel(joint, Objects.toString(track.get("middle"), ""), Objects.toString(track.get("root"), ""));
            for (Object point : keys) {
                if (!(point instanceof List<?> row) || row.size() < 2 || !(row.get(0) instanceof Number frame)) continue;
                var value = new Vector3f(ComponentFields.floats(row.get(1), 3));
                var pole = row.size() < 3 ? new Vector3f() : new Vector3f(ComponentFields.floats(row.get(2), 3));
                key(channel, frame.intValue(), value, pole);
            }
        }
    }
}
