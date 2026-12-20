package ua.vilnahramota.core.content;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Увесь контент історії з data/vilna_hramota/story/ (TECH_SPEC 2.5, 4).
 *
 * @param npcs    назви файлів npcs/*.json; формат самих NPC задає М4
 * @param anchors назви якорів із zones/*.json (TECH_SPEC 4.1)
 * @param balance balance.json, якщо його прочитано
 */
public record ContentSet(Map<String, Dialogue> dialogues, Map<String, Quest> quests, Map<String, Scene> scenes,
                         Set<String> npcs, Set<String> anchors, Optional<Balance> balance) {
    public static final ContentSet EMPTY = new ContentSet(Map.of(), Map.of(), Map.of(), Set.of(), Set.of(), Optional.empty());

    public ContentSet {
        dialogues = Collections.unmodifiableSortedMap(new TreeMap<>(dialogues));
        quests = Collections.unmodifiableSortedMap(new TreeMap<>(quests));
        scenes = Collections.unmodifiableSortedMap(new TreeMap<>(scenes));
        npcs = Collections.unmodifiableSortedSet(new TreeSet<>(npcs));
        anchors = Collections.unmodifiableSortedSet(new TreeSet<>(anchors));
    }
}
