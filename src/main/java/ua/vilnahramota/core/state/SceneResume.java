package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Постановка в safe_point та вже пройдені переходи після нього (Б25). */
public record SceneResume(Map<String, Pose> actors, Map<String, String> looks, String camera, boolean black,
                          List<Integer> route, String dialogueNode) {
    public record Pose(double x, double y, double z, float yaw, float pitch) {
        public Pose {
            // NBT зберігає -0.0 як 0.0, зокрема для горизонтального погляду.
            if (yaw == 0) yaw = 0;
            if (pitch == 0) pitch = 0;
        }

        static final Codec<Pose> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.DOUBLE.fieldOf("x").forGetter(Pose::x),
                Codec.DOUBLE.fieldOf("y").forGetter(Pose::y),
                Codec.DOUBLE.fieldOf("z").forGetter(Pose::z),
                Codec.FLOAT.fieldOf("yaw").forGetter(Pose::yaw),
                Codec.FLOAT.fieldOf("pitch").forGetter(Pose::pitch)
        ).apply(i, Pose::new));
    }

    public static final SceneResume EMPTY = new SceneResume(Map.of(), Map.of(), "", false, List.of(), "");
    static final Codec<SceneResume> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.stringMap(Pose.CODEC).fieldOf("actors").forGetter(SceneResume::actors),
            StateCodecs.stringMap(Codec.STRING).fieldOf("looks").forGetter(SceneResume::looks),
            Codec.STRING.fieldOf("camera").forGetter(SceneResume::camera),
            Codec.BOOL.fieldOf("black").forGetter(SceneResume::black),
            Codec.INT.listOf().fieldOf("route").forGetter(SceneResume::route),
            Codec.STRING.fieldOf("dialogue_node").forGetter(SceneResume::dialogueNode)
    ).apply(i, SceneResume::new));

    public SceneResume {
        actors = StateCodecs.sortedMap(actors);
        looks = StateCodecs.sortedMap(looks);
        route = List.copyOf(route);
    }

    public SceneResume advance(int next) {
        var steps = new ArrayList<>(route);
        steps.add(next);
        return new SceneResume(actors, looks, camera, black, steps, "");
    }

    public SceneResume inDialogue(String node) {
        return new SceneResume(actors, looks, camera, black, route, node);
    }
}
