package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Map;

/** Вузол сюжету, квести й активна сцена (TECH_SPEC 3.2). */
public record Progress(String node, int chapter, Map<String, QuestState> quests,
                       String scene, int sceneStep, String ending, String heroName, SceneResume resume) {
    /** Вузли машини станів сюжету, TECH_SPEC 3.4. Кінцівки мають вигляд end.*. */
    public static final List<String> NODES = List.of(
            "c1.survive", "c1.knights", "c1.dungeon", "c1.auction",
            "c2.work", "c2.walk1", "c2.walk2", "c2.walk3", "c2.walk4", "c2.denounce", "c2.sides",
            "c3.boy", "c3.alley", "c3.case", "c3.trial", "c3.refused", "c3.price",
            "c4.ransom", "c4.charter", "c4.house",
            "c5.letters", "c5.buyers", "c5.workshop",
            "c6.law", "c6.names", "c6.vote", "c6.chest", "c6.chase", "c6.square", "c6.king");
    public static final String ENDING_PREFIX = "end.";

    public static final Progress INITIAL = new Progress(NODES.getFirst(), 1, Map.of(), "", 0, "", "", SceneResume.EMPTY);

    public static final Codec<Progress> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(Codec.STRING, "node", INITIAL.node).forGetter(Progress::node),
            StateCodecs.field(Codec.INT, "chapter", INITIAL.chapter).forGetter(Progress::chapter),
            StateCodecs.field(StateCodecs.stringMap(QuestState.CODEC), "quests", Map.of()).forGetter(Progress::quests),
            StateCodecs.field(Codec.STRING, "scene", "").forGetter(Progress::scene),
            StateCodecs.field(Codec.INT, "scene_step", 0).forGetter(Progress::sceneStep),
            StateCodecs.field(Codec.STRING, "ending", "").forGetter(Progress::ending),
            StateCodecs.field(Codec.STRING, "hero_name", "").forGetter(Progress::heroName),
            SceneResume.CODEC.optionalFieldOf("scene_resume", SceneResume.EMPTY).forGetter(Progress::resume)
    ).apply(i, Progress::new));

    public Progress {
        quests = StateCodecs.sortedMap(quests);
    }

    public static boolean isKnownNode(String node) {
        return NODES.contains(node) || (node.startsWith(ENDING_PREFIX) && node.length() > ENDING_PREFIX.length());
    }

    /** Номер розділу з назви вузла "c3.case" → 3. Для end.* та інших повертає -1. */
    public static int chapterOf(String node) {
        if (node.length() > 3 && node.charAt(0) == 'c' && node.charAt(2) == '.' && Character.isDigit(node.charAt(1))) {
            return node.charAt(1) - '0';
        }
        return -1;
    }

    public Progress withNode(String newNode, int newChapter) {
        return new Progress(newNode, newChapter, quests, scene, sceneStep, ending, heroName, resume);
    }

    public Progress withHeroName(String name) {
        return new Progress(node, chapter, quests, scene, sceneStep, ending, name, resume);
    }

    public Progress withQuests(Map<String, QuestState> newQuests) {
        return new Progress(node, chapter, newQuests, scene, sceneStep, ending, heroName, resume);
    }

    public Progress withScene(String newScene, int newSceneStep) {
        return withScene(newScene, newSceneStep, SceneResume.EMPTY);
    }

    public Progress withScene(String id, int step, SceneResume snapshot) {
        return new Progress(node, chapter, quests, id, step, ending, heroName, snapshot);
    }
}
