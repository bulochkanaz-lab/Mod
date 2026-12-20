package ua.vilnahramota.server.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import ua.vilnahramota.VilnaHramota;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;

/** Правки автора зберігаємо в теці конкретного світу, окремо від ресурсів мода. */
final class Anchors {
    static final Codec<Map<String, Anchor>> CODEC = Codec.unboundedMap(Codec.STRING, Anchor.CODEC);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private Map<String, Anchor> overrides = Map.of();
    private boolean readable = true;

    Anchors(Path directory) {
        file = directory.resolve("anchors.json");
        if (Files.notExists(file)) return;
        try (var reader = Files.newBufferedReader(file)) {
            var data = JsonParser.parseReader(reader).getAsJsonObject();
            overrides = CODEC.parse(JsonOps.INSTANCE, data.get("anchors")).getOrThrow();
        } catch (IOException | RuntimeException e) {
            readable = false;
            VilnaHramota.LOGGER.error("Cannot read {}, keeping the original file", file, e);
        }
    }

    Map<String, Anchor> merge(Map<String, Anchor> defaults) {
        var combined = new TreeMap<>(defaults);
        combined.putAll(overrides);
        return combined;
    }

    void set(String name, Anchor value) throws IOException {
        if (!readable) throw new IOException("Refusing to replace unreadable " + file);
        var updated = new TreeMap<>(overrides);
        updated.put(name, value);
        var data = new JsonObject();
        data.add("anchors", CODEC.encodeStart(JsonOps.INSTANCE, updated).getOrThrow());
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "anchors-", ".tmp");
        try {
            Files.writeString(temp, GSON.toJson(data));
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            overrides = updated;
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
