package ua.vilnahramota.server.content;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Balance;
import ua.vilnahramota.core.content.ContentChecker;
import ua.vilnahramota.core.content.ContentSet;
import ua.vilnahramota.core.content.Dialogue;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.content.Scene;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Завантажує контент історії з data/vilna_hramota/story/ (TECH_SPEC 4): balance.json, dialogues/, quests/,
 * scenes/, назви NPC з npcs/ і назви якорів із zones/. Працює під час запуску світу й після /reload.
 *
 * Зламаний файл пропускається з помилкою в лозі, решта контенту працює. Збірку такі файли не проходять:
 * їх зупиняє checkContent (TECH_SPEC 4.5).
 */
public final class ContentLoader extends SimpleJsonResourceReloadListener {
    /** Тека контенту в data/vilna_hramota/. */
    public static final String DIRECTORY = "story";

    private static final Gson GSON = new Gson();

    private static volatile ContentSet current = ContentSet.EMPTY;

    public ContentLoader() {
        super(GSON, DIRECTORY);
    }

    public static void register(AddReloadListenerEvent event) {
        event.addListener(new ContentLoader());
    }

    /** Контент, який зараз діє в грі. */
    public static ContentSet current() {
        return current;
    }

    /**
     * Лише для GameTest: підставляє свій контент і повертає попередній, щоб тест поставив його назад.
     * Гра контент так не змінює: лише через apply після /reload.
     */
    public static ContentSet replaceForTests(ContentSet content) {
        ContentSet previous = current;
        current = content;
        return previous;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Result result = read(files);
        List<String> problems = new ArrayList<>(result.problems());
        problems.addAll(ContentChecker.check(result.content(), runtimeKnown()));

        // Без нового balance.json лишаємо попередній: правила без чисел не працюють.
        result.content().balance().ifPresent(Balance::install);
        current = result.content();

        problems.forEach(problem -> VilnaHramota.LOGGER.error("Story content: {}", problem));
        ContentSet content = result.content();
        VilnaHramota.LOGGER.info("Story content loaded: {} dialogues, {} quests, {} scenes, {} NPC, {} anchors, balance {}, {} problems",
                content.dialogues().size(), content.quests().size(), content.scenes().size(), content.npcs().size(),
                content.anchors().size(), content.balance().isPresent() ? "ok" : "MISSING", problems.size());
    }

    /** Прочитаний контент і проблеми читання: зламаний JSON, невідомий файл, id не збігається з назвою файлу. */
    public record Result(ContentSet content, List<String> problems) {
    }

    /**
     * Розбирає файли так само, як їх дає SimpleJsonResourceReloadListener: ключ — шлях у story/ без ".json".
     * Цим самим методом користується checkContent.
     */
    public static Result read(Map<ResourceLocation, JsonElement> files) {
        List<String> problems = new ArrayList<>();
        Map<String, Dialogue> dialogues = new HashMap<>();
        Map<String, Quest> quests = new HashMap<>();
        Map<String, Scene> scenes = new HashMap<>();
        Set<String> npcs = new HashSet<>();
        Set<String> anchors = new HashSet<>();
        Optional<Balance> balance = Optional.empty();

        for (Map.Entry<ResourceLocation, JsonElement> entry : new TreeMap<>(files).entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement json = entry.getValue();
            String file = DIRECTORY + "/" + id.getPath() + ".json";
            if (!id.getNamespace().equals(VilnaHramota.MOD_ID)) {
                problems.add(id.getNamespace() + ":" + file + ": контент історії читається лише з простору " + VilnaHramota.MOD_ID);
                continue;
            }
            String path = id.getPath();
            int slash = path.indexOf('/');
            String folder = slash < 0 ? "" : path.substring(0, slash);
            String name = path.substring(slash + 1);
            switch (folder) {
                case "" -> {
                    if (path.equals("balance")) {
                        balance = parse(Balance.CODEC, json, file, problems);
                    } else {
                        problems.add(file + ": невідомий файл, у story/ лежить лише balance.json і теки");
                    }
                }
                case "dialogues" -> parse(Dialogue.CODEC, json, file, problems)
                        .filter(dialogue -> sameId(file, name, dialogue.id(), problems))
                        .ifPresent(dialogue -> dialogues.put(name, dialogue));
                case "quests" -> parse(Quest.CODEC, json, file, problems)
                        .filter(quest -> sameId(file, name, quest.id(), problems))
                        .ifPresent(quest -> quests.put(name, quest));
                case "scenes" -> parse(Scene.CODEC, json, file, problems)
                        .filter(scene -> sameId(file, name, scene.id(), problems))
                        .ifPresent(scene -> scenes.put(name, scene));
                case "npcs" -> {
                    // Формат NPC задає М4. Тут потрібна лише назва, щоб перевіряти посилання.
                    if (json.isJsonObject()) {
                        npcs.add(name);
                    } else {
                        problems.add(file + ": NPC має бути JSON-об'єктом");
                    }
                }
                case "zones" -> {
                    // Зони читає ZoneService (М3). Тут потрібні лише назви якорів (TECH_SPEC 4.1).
                    if (json.isJsonObject() && json.getAsJsonObject().get("anchors") instanceof JsonObject list) {
                        anchors.addAll(list.keySet());
                    }
                }
                default -> problems.add(file + ": невідома тека " + folder + "/");
            }
        }
        return new Result(new ContentSet(dialogues, quests, scenes, npcs, anchors, balance), problems);
    }

    /**
     * Що відомо під час гри. Переклади й sounds.json мода лежать у ресурсах клієнта, тому сервер їх не бачить:
     * ключі перекладу тут не перевіряються, а звуки мода приймаються. Усе це перевіряє checkContent під час збірки.
     */
    public static ContentChecker.Known runtimeKnown() {
        return known(sound -> namespace(sound).equals(VilnaHramota.MOD_ID), key -> true);
    }

    /**
     * Предмети, сутності й звуки з реєстрів гри.
     *
     * @param modSounds звук, якого немає в реєстрі, але є в assets/vilna_hramota/sounds.json
     * @param langKeys  ключ є в lang/uk_ua.json
     */
    public static ContentChecker.Known known(Predicate<String> modSounds, Predicate<String> langKeys) {
        return new ContentChecker.Known(
                item -> registered(BuiltInRegistries.ITEM, item) && !BuiltInRegistries.ITEM.getDefaultKey().toString().equals(normalize(item)),
                entity -> registered(BuiltInRegistries.ENTITY_TYPE, entity),
                sound -> registered(BuiltInRegistries.SOUND_EVENT, sound) || modSounds.test(sound),
                langKeys);
    }

    private static <T> Optional<T> parse(Codec<T> codec, JsonElement json, String file, List<String> problems) {
        DataResult<T> result = codec.parse(JsonOps.INSTANCE, json);
        result.error().ifPresent(error -> problems.add(file + ": " + error.message()));
        return result.result();
    }

    private static boolean sameId(String file, String name, String id, List<String> problems) {
        if (name.equals(id)) {
            return true;
        }
        problems.add(file + ": id «" + id + "» не збігається з назвою файлу «" + name + "»");
        return false;
    }

    private static boolean registered(Registry<?> registry, String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location != null && registry.containsKey(location);
    }

    private static String normalize(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? id : location.toString();
    }

    private static String namespace(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? "" : location.getNamespace();
    }
}
