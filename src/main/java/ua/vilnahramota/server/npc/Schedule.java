package ua.vilnahramota.server.npc;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.annotations.SerializedName;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.state.Phase;

import java.util.Map;
import java.util.TreeMap;

public record Schedule(String kind, String morning, String evening, String night, boolean child, boolean named,
                       @SerializedName("scene_only") boolean sceneOnly) {
    static Map<String, Schedule> all = Map.of();

    public String target(Phase phase) {
        return switch (phase) {
            case MORNING -> morning;
            case EVENING -> evening;
            case NIGHT -> night;
        };
    }

    static final class Loader extends SimpleJsonResourceReloadListener {
        private static final Gson JSON = new Gson();
        Loader() { super(JSON, "story/npcs"); }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
            var next = new TreeMap<String, Schedule>();
            files.forEach((key, data) -> {
                if (!key.getNamespace().equals(VilnaHramota.MOD_ID)) return;
                Schedule entry = JSON.fromJson(data, Schedule.class);
                if (!NpcDirector.TYPES.containsKey(entry.kind())) throw new IllegalArgumentException("NPC type: " + key);
                for (Phase phase : Phase.values()) {
                    if (!entry.sceneOnly() && (entry.target(phase) == null || entry.target(phase).isBlank()))
                        throw new IllegalArgumentException("Missing " + phase + " for " + key);
                }
                next.put(key.getPath(), entry);
            });
            all = Map.copyOf(next);
        }
    }
}
