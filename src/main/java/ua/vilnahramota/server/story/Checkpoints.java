package ua.vilnahramota.server.story;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.StoryState;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Точки повернення (TECH_SPEC 3.6): копія теки світу в vilna_hramota/checkpoints/&lt;назва&gt;.
 * Так блоки, речі в скринях і сюжет завжди узгоджені, і нічого не дублюється.
 *
 * Створює їх сервер у своєму потоці: saveEverything(true, true, true) → копія в &lt;назва&gt;.tmp → заміна старої.
 * Теку з точками й session.lock не копіюємо. Відновлює клієнт, коли внутрішній сервер уже зупинився (client/world):
 * він кличе {@link #restore(Path, Kind)} і знову відкриває світ.
 *
 * Точок не більше шести: три звичайні й три розвилки. Кожна нова точка заміняє попередню того самого виду.
 */
public final class Checkpoints {
    /** Вид точки й назва її теки. */
    public enum Kind {
        /** Кожен сон, зберігається остання. */
        SLEEP("sleep"),
        /** Сон, коли в героя є адреса (з розділу 4): для кінцівки «Назавжди нічий» (Б4). */
        SAFE("safe"),
        /** Початок розділу: перший ранок нового розділу. */
        CHAPTER("chapter"),
        /** Розвилки (3.4): перед продажем рецепта, виборами й проханням до короля. Їх роблять модулі цих подій. */
        FORK_RECIPE("fork_recipe"),
        FORK_ELECTION("fork_election"),
        FORK_KING("fork_king");

        public final String id;

        Kind(String id) {
            this.id = id;
        }

        public static Optional<Kind> byId(String id) {
            return Arrays.stream(values()).filter(kind -> kind.id.equals(id)).findFirst();
        }
    }

    /**
     * Що лежить у точці: для журналу («Повернутися до сну, день 8, ранок») і налаштувань (розмір).
     *
     * @param created коли зроблено, мілісекунди від 1970 року
     * @param bytes   розмір копії
     */
    public record Info(Kind kind, int day, Phase phase, int chapter, String node, long created, long bytes) {
    }

    /** Тека точок у теці vilna_hramota світу. */
    public static final String FOLDER = "checkpoints";
    /** Опис точки в її теці. Під час відновлення у світ не потрапляє. */
    static final String INFO_FILE = "checkpoint.json";
    private static final String LOCK_FILE = "session.lock";
    private static final String TMP = ".tmp";
    /** Куди відновлення відкладає поточний світ, доки копіює точку. */
    private static final String RESTORE_OLD = ".restore_old";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private Checkpoints() {
    }

    /** Тека світу цього сервера. */
    public static Path worldDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
    }

    /** Тека точок повернення світу. */
    public static Path dir(Path world) {
        return world.resolve(VilnaHramota.MOD_ID).resolve(FOLDER);
    }

    // ---- Сервер ----

    /**
     * Точки після сну (3.6): sleep завжди; safe, коли в героя є адреса (з розділу 4);
     * chapter, коли це перший ранок нового розділу.
     */
    public static List<Info> afterSleep(MinecraftServer server) {
        StoryState state = StoryService.getState(server);
        int chapter = state.progress().chapter();
        List<Kind> kinds = new ArrayList<>(List.of(Kind.SLEEP));
        if (chapter >= 4 && state.housing().address() != Address.NONE) {
            kinds.add(Kind.SAFE);
        }
        if (chapter >= 2 && read(dir(worldDir(server)).resolve(Kind.CHAPTER.id)).map(Info::chapter).orElse(-1) != chapter) {
            kinds.add(Kind.CHAPTER);
        }
        return create(server, kinds);
    }

    /**
     * Зберігає світ і робить точки цих видів з одного збереження. Помилка гри не зупиняє:
     * її пише лог, а попередні точки лишаються як були.
     */
    public static List<Info> create(MinecraftServer server, List<Kind> kinds) {
        if (kinds.isEmpty()) {
            return List.of();
        }
        long started = System.nanoTime();
        Path world = worldDir(server);
        List<Info> made = new ArrayList<>();
        try {
            if (!server.saveEverything(true, true, true)) {
                VilnaHramota.LOGGER.warn("Checkpoint: the world was not saved completely before copying");
            }
            StoryState state = StoryService.getState(server);
            long created = System.currentTimeMillis();
            Path first = null;
            for (Kind kind : kinds) {
                made.add(write(world, first, kind, state, created));
                if (first == null) {
                    first = dir(world).resolve(kind.id);
                }
            }
        } catch (IOException | RuntimeException e) {
            VilnaHramota.LOGGER.error("Checkpoint {} failed, the previous ones are kept", kinds, e);
        }
        long bytes = made.isEmpty() ? 0 : made.getFirst().bytes();
        // TECH_SPEC 9.5: копія під час сну не має бути помітною паузою, тож час пишемо щоразу.
        VilnaHramota.LOGGER.info("Checkpoint {}: {} KB in {} ms", made.stream().map(info -> info.kind().id).toList(),
                bytes / 1024, (System.nanoTime() - started) / 1_000_000);
        return made;
    }

    // ---- Файли ----

    /**
     * Пише одну точку: копію світу (або вже готової точки source) у &lt;назва&gt;.tmp, опис, і лише тоді заміняє стару.
     * Так незавершена копія ніколи не стає точкою.
     */
    static Info write(Path world, Path source, Kind kind, StoryState state, long created) throws IOException {
        Path dir = dir(world);
        Files.createDirectories(dir);
        Path tmp = dir.resolve(kind.id + TMP);
        deleteTree(tmp);
        long bytes = source == null ? copyWorld(world, tmp) : copyTree(source, tmp, true);
        Info info = new Info(kind, state.clock().day(), state.clock().phase(), state.progress().chapter(),
                state.progress().node(), created, bytes);
        writeInfo(tmp, info);
        Path target = dir.resolve(kind.id);
        deleteTree(target);
        Files.move(tmp, target);
        return info;
    }

    /** Наявні точки світу в порядку видів. Незавершені й чужі теки пропускаються. */
    public static List<Info> list(Path world) {
        List<Info> infos = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            read(dir(world).resolve(kind.id)).ifPresent(infos::add);
        }
        return infos;
    }

    /** Стирає точку (налаштування, 3.6). */
    public static void delete(Path world, Kind kind) throws IOException {
        deleteTree(dir(world).resolve(kind.id));
    }

    /**
     * Повертає світ до точки (3.6). Кличе клієнт, коли внутрішній сервер уже зупинився й тека світу вільна.
     * Точки й session.lock лишаються на місці, тож після повернення всі точки доступні знову.
     * Якщо копіювання не вдалося, світ повертається таким, яким був до спроби.
     */
    public static void restore(Path world, Kind kind) throws IOException {
        Path source = dir(world).resolve(kind.id);
        if (read(source).isEmpty() || !Files.isRegularFile(source.resolve("level.dat"))) {
            throw new IOException("Checkpoint " + kind.id + " is missing or incomplete in " + world);
        }
        Path old = dir(world).resolve(RESTORE_OLD);
        deleteTree(old);
        Files.createDirectories(old);
        // 1. Поточний світ відкладаємо вбік. Перенесення в межах диска лише перейменовує теки.
        List<Path> moved = new ArrayList<>();
        try {
            for (Path entry : worldEntries(world)) {
                Path relative = world.relativize(entry);
                Path target = old.resolve(relative.toString());
                Files.createDirectories(target.getParent());
                Files.move(entry, target);
                moved.add(relative);
            }
        } catch (IOException | RuntimeException e) {
            putBack(world, old, moved);
            throw e;
        }
        // 2. Копіюємо точку. Не вдалося — прибираємо часткову копію й повертаємо відкладене.
        try {
            copyTree(source, world, false);
        } catch (IOException | RuntimeException e) {
            for (Path entry : worldEntries(world)) {
                deleteTree(entry);
            }
            putBack(world, old, moved);
            throw e;
        }
        deleteTree(old);
    }

    private static void putBack(Path world, Path old, List<Path> moved) throws IOException {
        for (Path relative : moved) {
            Path back = world.resolve(relative.toString());
            Files.createDirectories(back.getParent());
            Files.move(old.resolve(relative.toString()), back);
        }
        deleteTree(old);
    }

    /**
     * Те, з чого складається світ: усі теки й файли верхнього рівня, а в теці vilna_hramota усе, крім точок.
     * session.lock не чіпаємо.
     */
    private static List<Path> worldEntries(Path world) throws IOException {
        List<Path> entries = new ArrayList<>();
        Path modDir = world.resolve(VilnaHramota.MOD_ID);
        try (Stream<Path> top = Files.list(world)) {
            for (Path entry : top.toList()) {
                String name = entry.getFileName().toString();
                if (name.equals(LOCK_FILE)) continue;
                if (entry.equals(modDir) && Files.isDirectory(entry)) {
                    try (Stream<Path> inner = Files.list(entry)) {
                        inner.filter(path -> !path.getFileName().toString().equals(FOLDER)).forEach(entries::add);
                    }
                    continue;
                }
                entries.add(entry);
            }
        }
        return entries;
    }

    /** Копіює світ без теки точок і без session.lock. Повертає розмір копії. */
    static long copyWorld(Path world, Path target) throws IOException {
        Path skipDir = dir(world);
        Path lock = world.resolve(LOCK_FILE);
        long[] bytes = {0};
        Files.walkFileTree(world, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (dir.equals(skipDir)) return FileVisitResult.SKIP_SUBTREE;
                Files.createDirectories(target.resolve(world.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (file.equals(lock)) return FileVisitResult.CONTINUE;
                Path copy = target.resolve(world.relativize(file).toString());
                Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
                // Розмір беремо з копії: Windows оновлює розмір відкритого файлу (регіонів) у теці із запізненням.
                bytes[0] += Files.size(copy);
                return FileVisitResult.CONTINUE;
            }
        });
        return bytes[0];
    }

    /** Копіює теку. Опис точки копіюється лише між точками, у світ він не потрапляє. */
    private static long copyTree(Path source, Path target, boolean withInfo) throws IOException {
        Path info = source.resolve(INFO_FILE);
        long[] bytes = {0};
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(target.resolve(source.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!withInfo && file.equals(info)) return FileVisitResult.CONTINUE;
                Path copy = target.resolve(source.relativize(file).toString());
                Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
                if (!file.equals(info)) bytes[0] += Files.size(copy);
                return FileVisitResult.CONTINUE;
            }
        });
        return bytes[0];
    }

    static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path entry : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(entry);
            }
        }
    }

    private static void writeInfo(Path dir, Info info) throws IOException {
        JsonObject json = new JsonObject();
        json.addProperty("kind", info.kind().id);
        json.addProperty("day", info.day());
        json.addProperty("phase", info.phase().name());
        json.addProperty("chapter", info.chapter());
        json.addProperty("node", info.node());
        json.addProperty("created", info.created());
        json.addProperty("bytes", info.bytes());
        Files.writeString(dir.resolve(INFO_FILE), GSON.toJson(json), StandardCharsets.UTF_8);
    }

    /** Опис точки з її теки. Порожньо, якщо теки чи опису немає або він зіпсований. */
    static Optional<Info> read(Path dir) {
        Path file = dir.resolve(INFO_FILE);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            return Kind.byId(json.get("kind").getAsString()).map(kind -> new Info(kind, json.get("day").getAsInt(),
                    Phase.valueOf(json.get("phase").getAsString()), json.get("chapter").getAsInt(),
                    json.get("node").getAsString(), json.get("created").getAsLong(), json.get("bytes").getAsLong()));
        } catch (IOException | RuntimeException e) {
            VilnaHramota.LOGGER.warn("Checkpoint description {} is unreadable", file, e);
            return Optional.empty();
        }
    }
}
