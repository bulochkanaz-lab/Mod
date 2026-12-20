package ua.vilnahramota.server.content;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.ContentChecker;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Читає теку story/ з диска так, як її бачить гра (SimpleJsonResourceReloadListener): ключ — шлях без story/ і .json,
 * JSON суворий. Тут і запускається перевірка checkContent (TECH_SPEC 4.5).
 */
final class ContentFiles {
    private static final Gson GSON = new Gson();

    private ContentFiles() {
    }

    /** Файли з теки story/ і проблеми читання: зламаний JSON, недопустима назва файлу. */
    record Read(Map<ResourceLocation, JsonElement> files, List<String> problems) {
        Read with(String path, JsonElement json) {
            Map<ResourceLocation, JsonElement> more = new TreeMap<>(files);
            more.put(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, path), json);
            return new Read(more, problems);
        }
    }

    static Read read(Path... storyDirectories) {
        Map<ResourceLocation, JsonElement> files = new TreeMap<>();
        List<String> problems = new ArrayList<>();
        for (Path directory : storyDirectories) {
            if (!Files.isDirectory(directory)) {
                problems.add(directory + ": теки немає");
                continue;
            }
            for (Path file : jsonFiles(directory)) {
                String relative = directory.relativize(file).toString().replace('\\', '/');
                String where = ContentLoader.DIRECTORY + "/" + relative;
                String path = relative.substring(0, relative.length() - ".json".length());
                ResourceLocation id = ResourceLocation.tryBuild(VilnaHramota.MOD_ID, path);
                if (id == null) {
                    problems.add(where + ": недопустима назва файлу, гра його не побачить (лише a-z, 0-9, / . _ -)");
                    continue;
                }
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    JsonElement json = GsonHelper.fromJson(GSON, reader, JsonElement.class);
                    if (json == null) {
                        problems.add(where + ": порожній файл");
                    } else if (files.put(id, json) != null) {
                        problems.add(where + ": такий файл уже є");
                    }
                } catch (IOException | RuntimeException e) {
                    problems.add(where + ": не вдалося прочитати JSON: " + e.getMessage());
                }
            }
        }
        return new Read(files, problems);
    }

    /**
     * Повна перевірка: читання файлів, розбір, посилання, переклади й досяжність.
     *
     * @param lang   lang/uk_ua.json
     * @param sounds assets/vilna_hramota/sounds.json; файла може й не бути
     */
    static List<String> check(Read read, Path lang, Path sounds) {
        List<String> problems = new ArrayList<>(read.problems());
        ContentLoader.Result result = ContentLoader.read(read.files());
        problems.addAll(result.problems());
        Set<String> langKeys = keys(lang);
        Set<String> modSounds = keys(sounds);
        ContentChecker.Known known = ContentLoader.known(
                sound -> sound.startsWith(VilnaHramota.MOD_ID + ":") && modSounds.contains(sound.substring(VilnaHramota.MOD_ID.length() + 1)),
                langKeys::contains);
        problems.addAll(ContentChecker.check(result.content(), known));
        return problems;
    }

    /** Ключі верхнього рівня JSON-об'єкта, або порожньо, якщо файла немає. */
    static Set<String> keys(Path file) {
        if (!Files.isRegularFile(file)) {
            return Set.of();
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return Set.copyOf(GsonHelper.fromJson(GSON, reader, JsonObject.class).keySet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> jsonFiles(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
