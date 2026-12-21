package ua.vilnahramota.server.world;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.jetbrains.annotations.Nullable;
import ua.vilnahramota.VilnaHramota;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/** Одна карта для внутрішнього сервера. Лише потік сервера змінює дані світу. */
public final class ZoneService extends SimpleJsonResourceReloadListener {
    private static final ResourceLocation MAP = ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "map");
    private static Layout layout;
    private static ServerLevel overworld;
    private static Path directory;
    private static Anchors local;
    private static Map<String, Anchor> anchors = Map.of();
    private static boolean marked;
    private static boolean generatedHere;

    private ZoneService() {
        super(new Gson(), "story/zones");
    }

    @SubscribeEvent
    public static void reload(AddReloadListenerEvent event) {
        event.addListener(new ZoneService());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        if (!files.containsKey(MAP)) throw new IllegalStateException("Missing story/zones/map.json");
        layout = Layout.read(files.get(MAP).getAsJsonObject());
        if (overworld != null) loadOverrides();
    }

    @SubscribeEvent
    public static void load(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            overworld = level;
            directory = level.getServer().getWorldPath(LevelResource.ROOT).resolve(VilnaHramota.MOD_ID);
            marked = Files.isRegularFile(directory.resolve("story"));
            loadOverrides();
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == overworld) {
            overworld = null;
            local = null;
            anchors = Map.of();
            marked = false;
            generatedHere = false;
        }
    }

    private static void loadOverrides() {
        local = new Anchors(directory);
        anchors = local.merge(layout.anchors());
    }

    static void markStoryWorld() throws IOException {
        Files.createDirectories(directory);
        Path marker = directory.resolve("story");
        if (!Files.isRegularFile(marker)) Files.createFile(marker);
        marked = true;
    }

    public static boolean isStoryWorld(LevelAccessor level) {
        return marked && level == overworld;
    }

    /** Пошук у геометрії карти, зокрема до /vg greybox. Правила діють лише в isStoryWorld. */
    @Nullable
    public static Zone at(BlockPos pos) {
        return layout.at(pos);
    }

    @Nullable
    public static Zone byId(String id) {
        return layout.zones().stream().filter(zone -> zone.id().equals(id)).findFirst().orElse(null);
    }

    @Nullable
    public static Anchor anchor(String name) {
        return anchors.get(name);
    }

    static Set<String> names() {
        return anchors.keySet();
    }

    static void setAnchor(String name, Anchor anchor) throws IOException {
        local.set(name, anchor);
        anchors = local.merge(layout.anchors());
    }

    static boolean matches(List<String> names, BlockPos pos) {
        for (String name : names) {
            if (anchor(name).blockPos().equals(pos)) return true;
        }
        return false;
    }

    static void generate(ServerLevel level) throws IOException {
        layout.greybox().generate(level, anchors);
        markStoryWorld();
        generatedHere = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void finishGeneration(ServerStoppingEvent event) {
        var level = event.getServer().overworld();
        if (!generatedHere || !isStoryWorld(level) || !event.getServer().isSingleplayer()
                || !level.players().isEmpty() || level.noSave()) return;
        // У 1.21.1 stopServer викликає processUnloads без ліміту часу. Якщо чанк ще
        // генерується, черга без кінця ставить його назад, не даючи виконати генерацію.
        // Чергуємо короткі порції вивантаження з роботою основного потоку чанків.
        var chunks = level.getChunkSource();
        long start = System.nanoTime();
        while (chunks.chunkMap.hasWork() && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(10)) {
            chunks.removeTicketsOnClosing();
            long slice = System.nanoTime();
            chunks.tick(() -> System.nanoTime() - slice < TimeUnit.MILLISECONDS.toNanos(1), false);
            if (!chunks.pollTask()) LockSupport.parkNanos(100_000);
        }
    }

    static Blueprints.Plan blueprint(String name) {
        return layout.blueprints().get(name);
    }

    record Layout(List<Zone> zones, Map<String, Anchor> anchors, Greybox greybox, Map<String, Blueprints.Plan> blueprints) {
        static Layout read(JsonObject data) {
            if (GsonHelper.getAsInt(data, "map_version") != 1) {
                throw new IllegalArgumentException("Unsupported map_version");
            }
            var anchors = Anchors.CODEC.parse(JsonOps.INSTANCE, data.get("anchors")).getOrThrow();
            var zones = new ArrayList<Zone>();
            GsonHelper.getAsJsonObject(data, "zones").entrySet().forEach(entry -> {
                Zone zone = Zone.read(entry.getKey(), entry.getValue().getAsJsonObject());
                if (!anchors.keySet().containsAll(zone.chests()) || !anchors.keySet().containsAll(zone.editable())) {
                    throw new IllegalArgumentException("Unknown anchor in zone " + zone.id());
                }
                zones.add(zone);
            });
            // Підзона має перевагу над містом незалежно від порядку в JSON.
            zones.sort(Comparator.comparingLong(Zone::volume).thenComparing(Zone::id));
            var greybox = Greybox.read(GsonHelper.getAsJsonObject(data, "greybox"), zones, anchors);
            return new Layout(List.copyOf(zones), anchors, greybox, Blueprints.read(data, anchors));
        }

        @Nullable
        Zone at(BlockPos pos) {
            for (Zone zone : zones) {
                if (zone.contains(pos)) return zone;
            }
            return null;
        }
    }
}
