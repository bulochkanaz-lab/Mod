package ua.vilnahramota.core.content;

import ua.vilnahramota.core.content.Quest.Objective;
import ua.vilnahramota.core.content.Quest.ObjectiveType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Перевірка контенту з TECH_SPEC 4.5 і 9.4: посилання, переклади, досяжність вузлів.
 * Її запускає Gradle-завдання checkContent (тоді помилка зупиняє збірку) і завантажувач під час гри (тоді лише лог).
 *
 * Поки не перевіряються назви креслень (blueprint) і змін міста (apply_patch): їхні списки з'являться
 * разом із Blueprints і WorldPatches.
 */
public final class ContentChecker {
    /** На скільки найбільше може змінитися шкала за один ефект (TECH_SPEC 4.5). */
    public static final int MAX_SCALE_STEP = 40;

    /** Скільки варіантів може мати вузол: їх вибирають клавішами 1–4 (TECH_SPEC 7.7). */
    public static final int MAX_CHOICES = 4;

    /**
     * Прапорці, які ставить код, а не контент. Модуль, що ставить прапорець у Java, дописує його сюди,
     * інакше умова з цим прапорцем не пройде перевірку «читається, але ніде не ставиться».
     */
    public static final Set<String> FLAGS_SET_BY_CODE = Set.of();

    /** Які поля потрібні й дозволені цілі завдання кожного типу (TECH_SPEC 4.3). */
    private static final Map<ObjectiveType, Shape> SHAPES = shapes();

    private ContentChecker() {
    }

    /**
     * Що відомо поза контентом.
     *
     * @param item    предмет існує ("minecraft:bread")
     * @param entity  тип сутності існує ("minecraft:silverfish")
     * @param sound   звук існує ("vilna_hramota:hunting_horn")
     * @param langKey ключ є в lang/uk_ua.json
     */
    public record Known(Predicate<String> item, Predicate<String> entity, Predicate<String> sound,
                        Predicate<String> langKey) {
    }

    /** Усі знайдені проблеми, кожна у вигляді «де: що не так». Порожній список: контент правильний. */
    public static List<String> check(ContentSet content, Known known) {
        return new Run(content, known).run();
    }

    private record Shape(Set<String> required, Set<String> allowed) {
        static Shape of(Set<String> required, Set<String> optional) {
            Set<String> allowed = new HashSet<>(required);
            allowed.addAll(optional);
            return new Shape(required, Set.copyOf(allowed));
        }
    }

    private static Map<ObjectiveType, Shape> shapes() {
        Map<ObjectiveType, Shape> shapes = new EnumMap<>(ObjectiveType.class);
        shapes.put(ObjectiveType.TALK, Shape.of(Set.of("npc"), Set.of("dialogue")));
        shapes.put(ObjectiveType.REACH, Shape.of(Set.of("anchor"), Set.of()));
        shapes.put(ObjectiveType.COLLECT, Shape.of(Set.of("item"), Set.of("count")));
        shapes.put(ObjectiveType.DELIVER, Shape.of(Set.of("item", "npc"), Set.of("count", "dialogue")));
        shapes.put(ObjectiveType.CARRY, Shape.of(Set.of("item", "anchor"), Set.of("count")));
        shapes.put(ObjectiveType.BLUEPRINT, Shape.of(Set.of("blueprint"), Set.of("count")));
        shapes.put(ObjectiveType.INSPECT, Shape.of(Set.of("anchor"), Set.of()));
        shapes.put(ObjectiveType.DEFEAT, Shape.of(Set.of("entity"), Set.of("count")));
        shapes.put(ObjectiveType.WAIT, Shape.of(Set.of(), Set.of()));
        return shapes;
    }

    private static final class Run {
        private final ContentSet content;
        private final Known known;
        private final List<String> problems = new ArrayList<>();
        private final Set<String> flagsSet = new HashSet<>(FLAGS_SET_BY_CODE);
        /** Прапорець → перше місце, де його читають. */
        private final Map<String, String> flagsRead = new TreeMap<>();

        Run(ContentSet content, Known known) {
            this.content = content;
            this.known = known;
        }

        List<String> run() {
            if (content.balance().isEmpty()) {
                problem("balance.json", "файла немає або його не прочитано");
            }
            for (String npc : content.npcs()) {
                if (npc.equals(Scene.PLAYER)) {
                    problem("npcs/" + npc + ".json", "назва «player» зайнята: так у сценах позначають гравця");
                }
                if (content.anchors().contains(npc)) {
                    problem("npcs/" + npc + ".json", "така сама назва є в якоря, і ціль у сцені стала б неоднозначною");
                }
            }
            content.dialogues().values().forEach(this::dialogue);
            content.quests().values().forEach(this::quest);
            content.scenes().values().forEach(this::scene);
            flagsRead.forEach((flag, where) -> {
                if (!flagsSet.contains(flag)) {
                    problem(where, "прапорець «" + flag + "» читається, але ніде не ставиться");
                }
            });
            return List.copyOf(problems);
        }

        // ---- Діалоги ----

        private void dialogue(Dialogue dialogue) {
            String at = "діалог " + dialogue.id();
            Map<String, Dialogue.Node> nodes = dialogue.nodes();
            if (nodes.isEmpty()) {
                problem(at, "немає жодного вузла");
                return;
            }
            if (!nodes.containsKey(dialogue.start())) {
                problem(at, "start веде в невідомий вузол «" + dialogue.start() + "»");
            }
            nodes.forEach((name, node) -> node(dialogue, at + ", вузол " + name, node));

            Set<String> reachable = reachableNodes(dialogue);
            Set<String> finishing = finishingNodes(dialogue);
            for (String name : nodes.keySet()) {
                if (!reachable.contains(name)) {
                    problem(at + ", вузол " + name, "недосяжний від start «" + dialogue.start() + "»");
                } else if (!finishing.contains(name) && wellFormed(dialogue, nodes.get(name))) {
                    problem(at + ", вузол " + name, "звідси розмова ніколи не закінчиться: немає шляху до end");
                }
            }
        }

        private void node(Dialogue dialogue, String at, Dialogue.Node node) {
            int exits = (node.next().isPresent() ? 1 : 0) + (node.choices().isEmpty() ? 0 : 1) + (node.end() ? 1 : 0);
            if (exits == 0) {
                problem(at, "немає виходу: потрібне next, choices або end");
            } else if (exits > 1) {
                problem(at, "кілька виходів: залиш одне з next, choices, end");
            }
            node.next().ifPresent(next -> nextNode(dialogue, at, next));
            if (node.choices().isEmpty() && node.text().isEmpty()) {
                problem(at, "немає тексту репліки (text)");
            }
            if (node.major() && node.choices().isEmpty()) {
                problem(at, "major буває лише у вузлі з choices: це рамка головного вибору");
            }
            if (node.choices().size() > MAX_CHOICES) {
                problem(at, node.choices().size() + " варіантів, а клавіш вибору лише " + MAX_CHOICES + " (1–" + MAX_CHOICES + ")");
            }
            node.text().ifPresent(key -> lang(at, key));
            node.speaker().ifPresent(npc -> npc(at, "speaker", npc));
            node.lookAt().ifPresent(npc -> npc(at, "look_at", npc));
            effects(at, node.effects());

            for (int n = 0; n < node.choices().size(); n++) {
                Dialogue.Choice choice = node.choices().get(n);
                String choiceAt = at + ", варіант " + (n + 1);
                lang(choiceAt, choice.text());
                if (choice.next().isPresent() == choice.end()) {
                    problem(choiceAt, "потрібне або next, або end");
                }
                choice.next().ifPresent(next -> nextNode(dialogue, choiceAt, next));
                choice.condition().ifPresent(condition -> condition(choiceAt, condition));
                effects(choiceAt, choice.effects());
            }
        }

        private void nextNode(Dialogue dialogue, String at, String next) {
            if (!dialogue.nodes().containsKey(next)) {
                problem(at, "next веде в невідомий вузол «" + next + "»");
            }
        }

        /** Вузол має рівно один вихід, і всі його посилання ведуть у наявні вузли. */
        private static boolean wellFormed(Dialogue dialogue, Dialogue.Node node) {
            int exits = (node.next().isPresent() ? 1 : 0) + (node.choices().isEmpty() ? 0 : 1) + (node.end() ? 1 : 0);
            if (exits != 1 || node.next().filter(next -> !dialogue.nodes().containsKey(next)).isPresent()) {
                return false;
            }
            return node.choices().stream().allMatch(choice -> choice.next().isPresent() != choice.end()
                    && choice.next().filter(next -> !dialogue.nodes().containsKey(next)).isEmpty());
        }

        private static List<String> successors(Dialogue.Node node) {
            List<String> next = new ArrayList<>();
            node.next().ifPresent(next::add);
            node.choices().forEach(choice -> choice.next().ifPresent(next::add));
            return next;
        }

        private static Set<String> reachableNodes(Dialogue dialogue) {
            Set<String> reached = new HashSet<>();
            ArrayDeque<String> queue = new ArrayDeque<>();
            if (dialogue.nodes().containsKey(dialogue.start())) {
                queue.add(dialogue.start());
                reached.add(dialogue.start());
            }
            while (!queue.isEmpty()) {
                for (String next : successors(dialogue.nodes().get(queue.poll()))) {
                    if (dialogue.nodes().containsKey(next) && reached.add(next)) {
                        queue.add(next);
                    }
                }
            }
            return reached;
        }

        /** Вузли, з яких можна дійти до end. */
        private static Set<String> finishingNodes(Dialogue dialogue) {
            Set<String> finishing = new HashSet<>();
            dialogue.nodes().forEach((name, node) -> {
                if (node.end() || node.choices().stream().anyMatch(Dialogue.Choice::end)) {
                    finishing.add(name);
                }
            });
            boolean changed = true;
            while (changed) {
                changed = false;
                for (Map.Entry<String, Dialogue.Node> entry : dialogue.nodes().entrySet()) {
                    if (!finishing.contains(entry.getKey()) && successors(entry.getValue()).stream().anyMatch(finishing::contains)) {
                        finishing.add(entry.getKey());
                        changed = true;
                    }
                }
            }
            return finishing;
        }

        // ---- Завдання ----

        private void quest(Quest quest) {
            String at = "завдання " + quest.id();
            lang(at + ", title", quest.title());
            Set<String> ids = new LinkedHashSet<>();
            for (Objective objective : quest.objectives()) {
                if (!ids.add(objective.id())) {
                    problem(at, "ціль «" + objective.id() + "» повторюється");
                }
            }
            for (Objective objective : quest.objectives()) {
                objective(at + ", ціль " + objective.id(), objective, ids);
            }
            List<String> waiting = waitingForEachOther(quest);
            if (!waiting.isEmpty()) {
                problem(at, "цілі чекають одна на одну через after: " + waiting);
            }
            effects(at + ", on_complete", quest.onComplete());
        }

        private void objective(String at, Objective objective, Set<String> ids) {
            lang(at, objective.text());
            for (String after : objective.after()) {
                if (after.equals(objective.id())) {
                    problem(at, "after посилається на саму ціль");
                } else if (!ids.contains(after)) {
                    problem(at, "after: невідома ціль «" + after + "»");
                }
            }

            Map<String, Boolean> present = new LinkedHashMap<>();
            present.put("npc", objective.npc().isPresent());
            present.put("anchor", objective.anchor().isPresent());
            present.put("item", objective.item().isPresent());
            present.put("blueprint", objective.blueprint().isPresent());
            present.put("entity", objective.entity().isPresent());
            present.put("count", objective.count().isPresent());
            present.put("dialogue", objective.dialogue().isPresent());
            Shape shape = SHAPES.get(objective.type());
            String type = ContentCodecs.lower(objective.type());
            present.forEach((field, isPresent) -> {
                if (!isPresent && shape.required().contains(field)) {
                    problem(at, "для типу " + type + " потрібне поле " + field);
                }
                if (isPresent && !shape.allowed().contains(field)) {
                    problem(at, "тип " + type + " не має поля " + field);
                }
            });

            objective.npc().ifPresent(npc -> npc(at, "npc", npc));
            objective.anchor().ifPresent(anchor -> anchor(at, anchor));
            objective.item().ifPresent(item -> item(at, item));
            objective.dialogue().ifPresent(dialogue -> {
                if (!content.dialogues().containsKey(dialogue)) {
                    problem(at, "dialogue: невідомий діалог «" + dialogue + "»");
                }
            });
            objective.entity().ifPresent(entity -> {
                if (!known.entity().test(entity)) {
                    problem(at, "невідомий тип сутності «" + entity + "»");
                }
            });
        }

        /** Цілі, які ніколи не стануть доступними, бо after утворює коло. */
        private static List<String> waitingForEachOther(Quest quest) {
            Map<String, Set<String>> waitsFor = new LinkedHashMap<>();
            for (Objective objective : quest.objectives()) {
                waitsFor.computeIfAbsent(objective.id(), id -> new HashSet<>()).addAll(objective.after());
            }
            Set<String> done = new HashSet<>();
            boolean changed = true;
            while (changed) {
                changed = false;
                for (Map.Entry<String, Set<String>> entry : waitsFor.entrySet()) {
                    if (!done.contains(entry.getKey()) && entry.getValue().stream()
                            .allMatch(after -> done.contains(after) || !waitsFor.containsKey(after))) {
                        done.add(entry.getKey());
                        changed = true;
                    }
                }
            }
            return waitsFor.keySet().stream().filter(id -> !done.contains(id)).toList();
        }

        // ---- Сцени ----

        private void scene(Scene scene) {
            String at = "сцена " + scene.id();
            Map<String, Integer> labels = new HashMap<>();
            List<Scene.Step> steps = scene.steps();
            for (int n = 0; n < steps.size(); n++) {
                int index = n;
                steps.get(n).label().ifPresent(label -> {
                    if (labels.putIfAbsent(label, index) != null) {
                        problem(at, "мітка «" + label + "» повторюється");
                    }
                });
            }
            for (int n = 0; n < steps.size(); n++) {
                Scene.Step step = steps.get(n);
                step(at + ", крок " + (n + 1) + " (" + step.action().kind() + ")", step.action(), labels);
            }
            Set<Integer> reached = reachableSteps(steps, labels);
            for (int n = 0; n < steps.size(); n++) {
                if (!reached.contains(n)) {
                    problem(at + ", крок " + (n + 1) + " (" + steps.get(n).action().kind() + ")",
                            "недосяжний: перед ним stop або branch з else, а мітки, що веде сюди, немає");
                }
            }
        }

        private void step(String at, Scene.Action action, Map<String, Integer> labels) {
            switch (action) {
                case Scene.Spawn spawn -> {
                    npc(at, "npc", spawn.npc());
                    target(at, "near", spawn.near());
                }
                case Scene.Walk walk -> {
                    npc(at, "npc", walk.npc());
                    target(at, "to", walk.to());
                    walk.followers().forEach(id -> npc(at, "followers", id));
                    if (walk.followers().contains(walk.npc()) || walk.followers().stream().distinct().count() != walk.followers().size()) {
                        problem(at, "той самий NPC у загоні двічі");
                    }
                    if (walk.passBy() > 0 && (walk.timeout().isEmpty() || walk.stopAt() != 0 || walk.onHit().isPresent()
                            || walk.onTimeout().isPresent() || !walk.followers().isEmpty())) {
                        problem(at, "фоновий пробіг pass_by потребує timeout і не має stop_at, followers чи переходів");
                    }
                    walk.onTimeout().ifPresent(label -> label(at, "on_timeout", label, labels));
                    walk.onHit().ifPresent(label -> label(at, "on_hit", label, labels));
                    if (walk.onTimeout().isPresent() && walk.timeout().isEmpty()) {
                        problem(at, "on_timeout без timeout");
                    }
                }
                case Scene.Look look -> {
                    npc(at, "npc", look.npc());
                    target(at, "at", look.at());
                }
                case Scene.Say say -> {
                    npc(at, "npc", say.npc());
                    lang(at, say.text());
                }
                case Scene.ShowDialogue dialogue -> {
                    if (!content.dialogues().containsKey(dialogue.id())) {
                        problem(at, "невідомий діалог «" + dialogue.id() + "»");
                    }
                }
                case Scene.Camera camera -> {
                    target(at, "to", camera.to());
                    if (camera.ride() && !content.anchors().contains(camera.to())) {
                        problem(at, "ride: герой їде лише до якоря, а «" + camera.to() + "» не якір");
                    }
                }
                case Scene.Sound sound -> {
                    sound(at, sound.sound());
                    target(at, "at", sound.at());
                }
                case Scene.Teleport teleport -> {
                    if (!Scene.PLAYER.equals(teleport.target())) {
                        npc(at, "target", teleport.target());
                    }
                    anchor(at, teleport.anchor());
                }
                case Scene.Branch branch -> {
                    condition(at, branch.condition());
                    label(at, "then", branch.then(), labels);
                    branch.otherwise().ifPresent(label -> label(at, "else", label, labels));
                }
                case Scene.SetFlag setFlag -> {
                    if (setFlag.value()) {
                        flagsSet.add(setFlag.flag());
                    }
                }
                case Scene.RunEffects run -> effects(at, run.effects());
                case Scene.StartScene start -> sceneRef(at, start.scene());
                case Scene.Wait wait -> {
                }
                case Scene.Fade fade -> {
                }
                case Scene.Stop stop -> {
                }
            }
        }

        private void label(String at, String field, String label, Map<String, Integer> labels) {
            if (!labels.containsKey(label)) {
                problem(at, field + ": невідома мітка «" + label + "»");
            }
        }

        private static Set<Integer> reachableSteps(List<Scene.Step> steps, Map<String, Integer> labels) {
            Set<Integer> reached = new HashSet<>();
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            queue.add(0);
            reached.add(0);
            while (!queue.isEmpty()) {
                int n = queue.poll();
                List<Integer> next = new ArrayList<>();
                switch (steps.get(n).action()) {
                    case Scene.Stop stop -> {
                    }
                    case Scene.Branch branch -> {
                        next.add(labels.getOrDefault(branch.then(), -1));
                        next.add(branch.otherwise().map(label -> labels.getOrDefault(label, -1)).orElse(n + 1));
                    }
                    case Scene.Walk walk -> {
                        next.add(n + 1);
                        walk.onTimeout().ifPresent(label -> next.add(labels.getOrDefault(label, -1)));
                        walk.onHit().ifPresent(label -> next.add(labels.getOrDefault(label, -1)));
                    }
                    default -> next.add(n + 1);
                }
                for (int step : next) {
                    if (step >= 0 && step < steps.size() && reached.add(step)) {
                        queue.add(step);
                    }
                }
            }
            return reached;
        }

        // ---- Ефекти й умови ----

        private void effects(String at, List<Effect> effects) {
            for (Effect effect : effects) {
                switch (effect) {
                    case Effect.SetFlag setFlag -> {
                        if (setFlag.value()) {
                            flagsSet.add(setFlag.flag());
                        }
                    }
                    case Effect.AddScale addScale -> {
                        if (Math.abs((long) addScale.value()) > MAX_SCALE_STEP) {
                            problem(at, "add_scale " + addScale.scale().id() + " на " + addScale.value()
                                    + ": за один ефект шкала змінюється щонайбільше на " + MAX_SCALE_STEP);
                        }
                    }
                    case Effect.GiveItem give -> item(at, give.item());
                    case Effect.TakeItem take -> item(at, take.item());
                    case Effect.StartQuest start -> {
                        if (!content.quests().containsKey(start.quest())) {
                            problem(at, "start_quest: невідоме завдання «" + start.quest() + "»");
                        }
                    }
                    case Effect.StartScene start -> sceneRef(at, start.scene());
                    case Effect.SetNpc setNpc -> {
                        npc(at, "set_npc", setNpc.npc());
                        setNpc.anchor().ifPresent(anchor -> anchor(at, anchor));
                    }
                    case Effect.PlaySound play -> sound(at, play.sound());
                    default -> {
                    }
                }
            }
        }

        private void condition(String at, Condition condition) {
            switch (condition) {
                case Condition.Flag flag -> flagsRead.putIfAbsent(flag.flag(), at);
                case Condition.Not not -> condition(at, not.condition());
                case Condition.All all -> all.conditions().forEach(inner -> condition(at, inner));
                case Condition.Any any -> any.conditions().forEach(inner -> condition(at, inner));
                case Condition.HasItem hasItem -> item(at, hasItem.item());
                case Condition.NpcIs npcIs -> npc(at, "npc_is", npcIs.npc());
                default -> {
                }
            }
        }

        // ---- Посилання ----

        private void sceneRef(String at, String scene) {
            if (!content.scenes().containsKey(scene)) {
                problem(at, "start_scene: невідома сцена «" + scene + "»");
            }
        }

        private void npc(String at, String field, String npc) {
            if (!content.npcs().contains(npc)) {
                problem(at, field + ": невідомий NPC «" + npc + "» (немає npcs/" + npc + ".json)");
            }
        }

        private void anchor(String at, String anchor) {
            if (!content.anchors().contains(anchor)) {
                problem(at, "невідомий якір «" + anchor + "»");
            }
        }

        private void target(String at, String field, String target) {
            if (!Scene.PLAYER.equals(target) && !content.npcs().contains(target) && !content.anchors().contains(target)) {
                problem(at, field + ": «" + target + "» не гравець, не NPC і не якір");
            }
        }

        private void item(String at, String item) {
            if (!known.item().test(item)) {
                problem(at, "невідомий предмет «" + item + "»");
            }
        }

        private void sound(String at, String sound) {
            if (!known.sound().test(sound)) {
                problem(at, "невідомий звук «" + sound + "»");
            }
        }

        private void lang(String at, String key) {
            if (!known.langKey().test(key)) {
                problem(at, "ключа «" + key + "» немає в lang/uk_ua.json");
            }
        }

        private void problem(String at, String what) {
            problems.add(at + ": " + what);
        }
    }
}
