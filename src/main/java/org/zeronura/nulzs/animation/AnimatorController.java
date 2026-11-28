package org.zeronura.nulzs.animation;

import org.zeronura.nulzs.asset.AnimationClip;
import org.zeronura.nulzs.data.Json;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Shared, immutable graph. State zero is the entry; outgoing transitions are tested in file order. */
public record AnimatorController(List<State> states, List<Transition> transitions) {
    public static final String EXTENSION = ".animator.json";

    public record State(String name, String clipName, int clipIndex) {
        public static State forClip(String name, List<AnimationClip> clips, int index) {
            return new State(name, Objects.toString(clips.get(index).name, ""), index);
        }

        public int resolve(List<AnimationClip> clips) {
            if (clipIndex >= 0 && clipIndex < clips.size()
                    && clipName.equals(Objects.toString(clips.get(clipIndex).name, ""))) return clipIndex;
            for (int i = 0; i < clips.size(); i++) {
                if (!clipName.isEmpty() && clipName.equals(clips.get(i).name)) return i;
            }
            return -1;
        }
    }

    public enum Condition {
        ABOVE("Speed >"), AT_MOST("Speed <="), GROUNDED("Grounded"), AIRBORNE("Airborne");
        public final String label;
        Condition(String label) { this.label = label; }
        public boolean usesSpeed() { return this == ABOVE || this == AT_MOST; }
    }

    public record Transition(int from, int to, Condition condition, float threshold, float fadeSeconds) {
        boolean matches(float speed, boolean grounded) {
            return switch (condition) {
                case ABOVE -> speed > threshold;
                case AT_MOST -> speed <= threshold;
                case GROUNDED -> grounded;
                case AIRBORNE -> !grounded;
            };
        }
    }

    public AnimatorController {
        states = List.copyOf(states);
        transitions = List.copyOf(transitions);
        if (states.isEmpty()) throw new IllegalArgumentException("Add an entry state.");
        Set<String> names = new HashSet<>();
        for (State state : states) {
            if (state.name.isBlank() || !names.add(state.name)) throw new IllegalArgumentException("Give each state a unique name.");
            if (state.clipIndex < 0) throw new IllegalArgumentException("Choose a clip for " + state.name);
        }
        for (Transition edge : transitions) {
            if (edge.from < 0 || edge.to < 0 || edge.from >= states.size() || edge.to >= states.size()
                    || edge.from == edge.to || edge.condition == null || !Float.isFinite(edge.threshold)
                    || !Float.isFinite(edge.fadeSeconds) || edge.fadeSeconds < 0)
                throw new IllegalArgumentException("Invalid animation transition.");
        }
    }

    public static AnimatorController locomotion(List<AnimationClip> clips) {
        if (clips.isEmpty()) throw new IllegalArgumentException("Import at least one skeletal clip.");
        int walk = named(clips, "Walk", -1);
        int idle = named(clips, "Idle", clips.size() > 1 && walk == 0 ? 1 : 0);
        var states = new ArrayList<State>();
        var edges = new ArrayList<Transition>();
        states.add(State.forClip("Idle", clips, idle));
        if (clips.size() == 1) return new AnimatorController(states, edges);
        if (walk < 0) walk = idle == 0 ? 1 : 0;
        states.add(State.forClip("Walk", clips, walk));
        int run = named(clips, "Run", -1);
        boolean hasRun = run >= 0 && run != idle && run != walk;
        if (hasRun) states.add(State.forClip("Run", clips, run));
        int jump = named(clips, "Jump", -1);
        if (jump >= 0 && jump != idle && jump != walk && jump != run) {
            int airborne = states.size();
            states.add(State.forClip("Jump", clips, jump));
            for (int i = 0; i < airborne; i++) edges.add(new Transition(i, airborne, Condition.AIRBORNE, 0, 0.1f));
            edges.add(new Transition(airborne, 0, Condition.GROUNDED, 0, 0.1f));
        }
        if (hasRun) {
            edges.add(new Transition(0, 2, Condition.ABOVE, 4, 0.15f));
            edges.add(new Transition(1, 2, Condition.ABOVE, 4, 0.15f));
            edges.add(new Transition(2, 0, Condition.AT_MOST, 0.1f, 0.15f));
            edges.add(new Transition(2, 1, Condition.AT_MOST, 4, 0.15f));
        }
        edges.add(new Transition(0, 1, Condition.ABOVE, 0.1f, 0.15f));
        edges.add(new Transition(1, 0, Condition.AT_MOST, 0.1f, 0.15f));
        return new AnimatorController(states, edges);
    }

    private static int named(List<AnimationClip> clips, String name, int fallback) {
        for (int i = 0; i < clips.size(); i++) {
            if (name.equalsIgnoreCase(clips.get(i).name)) return i;
        }
        return fallback;
    }

    public Map<String, Object> save() {
        return Map.of("format", 1, "states", states.stream().map(s ->
                Map.of("name", s.name, "clip", s.clipName, "clipIndex", s.clipIndex)).toList(),
                "transitions", transitions.stream().map(t -> Map.of("from", t.from, "to", t.to,
                        "when", t.condition.name(), "threshold", t.threshold, "fade", t.fadeSeconds)).toList());
    }

    public static AnimatorController load(Map<String, Object> json) {
        if (Json.integer(json, "format") != 1) throw new IllegalArgumentException("Unsupported animator controller format.");
        return new AnimatorController(Json.objects(json, "states").stream().map(s -> new State(
                Json.string(s, "name"), Json.string(s, "clip"), Json.integer(s, "clipIndex"))).toList(),
                Json.objects(json, "transitions").stream().map(t -> new Transition(Json.integer(t, "from"),
                        Json.integer(t, "to"), Condition.valueOf(Json.string(t, "when")),
                        Json.decimal(t, "threshold"), Json.decimal(t, "fade"))).toList());
    }

    /** Each character binds the shared graph to its own imported clips and has its own clocks. */
    public static final class Player {
        private final AnimatorController graph;
        private final AnimationClip[] clips;
        private int state;
        private Transition fading;
        private double elapsed, targetTime;

        public Player(AnimatorController graph, List<AnimationClip> imported) {
            this.graph = graph;
            clips = new AnimationClip[graph.states.size()];
            for (int i = 0; i < clips.length; i++) {
                State s = graph.states.get(i);
                int index = s.resolve(imported);
                if (index < 0) throw new IllegalArgumentException("Missing clip for state " + s.name + ": " + s.clipName);
                clips[i] = imported.get(index);
            }
        }

        public int activeState() { return state; }

        /** The incoming state owns events as soon as a crossfade begins. */
        public AnimationClip activeClip() { return clips[state]; }
        public double activeTime(Animator animator) { return fading == null ? animator.getTime() : targetTime; }

        public void advance(Animator animator, float dt, float playbackRate, float speed, boolean grounded) {
            double step = dt * playbackRate;
            if (fading == null) {
                animator.setClip(clips[state]);
                for (Transition edge : graph.transitions) {
                    if (edge.from == state && edge.matches(speed, grounded)) {
                        fading = edge;
                        state = edge.to;
                        elapsed = targetTime = 0;
                        break;
                    }
                }
            }
            if (fading != null) {
                elapsed += Math.max(0, dt);
                targetTime += step;
                if (elapsed >= fading.fadeSeconds) {
                    animator.setBlend(null, 0);
                    animator.setClip(clips[state]);
                    animator.setTime(targetTime - step);
                    fading = null;
                } else {
                    animator.setBlendAtTime(clips[state], (float)(elapsed / fading.fadeSeconds), targetTime);
                }
            }
            animator.update(step);
        }
    }
}
