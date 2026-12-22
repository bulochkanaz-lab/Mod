package ua.vilnahramota.core.event;

import ua.vilnahramota.core.rules.AddressRules;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.core.rules.ScaleRules;
import ua.vilnahramota.core.rules.WorkshopRules;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.CaseFile;
import ua.vilnahramota.core.state.Clock;
import ua.vilnahramota.core.state.Evidence;
import ua.vilnahramota.core.state.Fact;
import ua.vilnahramota.core.state.Housing;
import ua.vilnahramota.core.state.Life;
import ua.vilnahramota.core.state.NpcState;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.Progress;
import ua.vilnahramota.core.state.QuestState;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.SceneResume;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.core.state.Workshop;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Усе, що змінює стан історії (TECH_SPEC 2.5). Застосовує подію лише StoryService.apply (2.6, правило 2).
 * Подія не перевіряє, чи дозволена дія: це робить той, хто її створює (правила в core/rules).
 */
public sealed interface StoryEvent {
    StoryState applyTo(StoryState state);

    /** Шкала отримує значення в межах 0–100. */
    record SetScale(Scale scale, int value) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withScales(ScaleRules.set(state.scales(), scale, value));
        }
    }

    /** Шкала змінюється на delta в межах 0–100. Ефект add_scale (TECH_SPEC 4.2). */
    record AddScale(Scale scale, int delta) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withScales(ScaleRules.add(state.scales(), scale, delta));
        }
    }

    /** Ставить або знімає прапорець. Ефект set_flag (TECH_SPEC 4.2). */
    record SetFlag(String flag, boolean value) implements StoryEvent {
        public SetFlag {
            if (flag == null || flag.isBlank()) throw new IllegalArgumentException("Flag name is empty");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            Set<String> flags = new TreeSet<>(state.flags());
            if (value) {
                flags.add(flag);
            } else {
                flags.remove(flag);
            }
            return state.withFlags(flags);
        }
    }

    /** Кількість монет, не менша за нуль. */
    record SetCoins(int coins) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withPurse(state.purse().withCoins(Math.max(0, coins)));
        }
    }

    /**
     * Ефект add_coins (TECH_SPEC 4.2). Монет не стає менше за нуль.
     * Податки й штрафи, що переходять у борг, рахує Economy.charge.
     */
    record AddCoins(int delta) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            long coins = (long) state.purse().coins() + delta;
            return state.withPurse(state.purse().withCoins((int) Math.max(0, Math.min(Integer.MAX_VALUE, coins))));
        }
    }

    /** Вибір у провулку (TECH_SPEC 3.4, c3.alley). Наслідки для шкал дає контент, а не ця подія. */
    record ChooseAlley(Alley alley) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withCaseFile(state.caseFile().withAlley(alley));
        }
    }

    /**
     * Вільна грамота «Ніхто, вільний» (сценарій, розділ 4). Ефект grant_charter (TECH_SPEC 4.2).
     * Барак графа був місцем раба. Вільний містянин мусить знайти адресу сам, тож барак із книги викреслено
     * і з наступного ранку діє закон прописки (TECH_SPEC 6.2).
     */
    record GrantCharter() implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            Housing housing = state.housing().withCharter();
            if (housing.address() == Address.BARRACKS) {
                housing = housing.withAddress(Address.NONE, 0);
            }
            return state.withHousing(housing);
        }
    }

    /**
     * Нова адреса в книзі. Із нею лічильник ранків без адреси обнуляється.
     * У родині Тимоша терпіння Ганни стартує за вироком, а після виїзду знову стає NO_PATIENCE
     * і ставиться прапорець AddressRules.FAMILY_LEFT_FLAG: назад родина не приймає.
     */
    record SetAddress(Address address) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            Housing housing = state.housing();
            if (housing.address() == address) {
                return state;
            }
            Scales scales = state.scales();
            if (address == Address.FAMILY) {
                scales = scales.with(Scale.PATIENCE_HANNA, AddressRules.familyStartPatience(state.caseFile()));
            } else if (housing.address() == Address.FAMILY) {
                scales = scales.with(Scale.PATIENCE_HANNA, Scales.NO_PATIENCE);
                Set<String> flags = new TreeSet<>(state.flags());
                flags.add(AddressRules.FAMILY_LEFT_FLAG);
                state = state.withFlags(flags);
            }
            int daysWithout = address == Address.NONE ? housing.daysWithout() : 0;
            return state.withHousing(housing.withAddress(address, daysWithout)).withScales(scales);
        }
    }

    /** Наступний етап майстерні, найбільше третій. Кожен новий етап додає гнів барона. */
    record AdvanceWorkshop() implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            Workshop workshop = state.workshop();
            if (!WorkshopRules.canAdvance(workshop.stage())) {
                return state;
            }
            Scales scales = ScaleRules.add(state.scales(), Scale.ANGER_BARON, WorkshopRules.angerPerStage());
            return state.withWorkshop(workshop.withStage(workshop.stage() + 1)).withScales(scales);
        }
    }

    /**
     * Ефект add_debt (TECH_SPEC 4.2): борг змінюється на delta й не стає меншим за нуль.
     * Штрафи, що спершу списують монети, рахує Economy.charge (6.2).
     */
    record AddDebt(int delta) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            long debt = (long) state.purse().debt() + delta;
            return state.withPurse(state.purse().withDebt((int) Math.max(0, Math.min(Integer.MAX_VALUE, debt))));
        }
    }

    /** Знайдено доказ у справі Тимоша. Ефект add_evidence (TECH_SPEC 4.2, 6.4). */
    record AddEvidence(Evidence evidence) implements StoryEvent {
        public AddEvidence {
            Objects.requireNonNull(evidence);
        }

        @Override
        public StoryState applyTo(StoryState state) {
            CaseFile caseFile = state.caseFile();
            if (caseFile.evidence().contains(evidence)) {
                return state;
            }
            Set<Evidence> evidence = EnumSet.of(this.evidence);
            evidence.addAll(caseFile.evidence());
            return state.withCaseFile(caseFile.withEvidence(evidence));
        }
    }

    /** Завдання стає активним. Уже розпочате чи виконане не змінюється. Ефект start_quest (TECH_SPEC 4.2). */
    record StartQuest(String quest) implements StoryEvent {
        public StartQuest {
            requireName(quest, "Quest");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            Progress progress = state.progress();
            if (progress.quests().containsKey(quest)) {
                return state;
            }
            Map<String, QuestState> quests = new TreeMap<>(progress.quests());
            quests.put(quest, QuestState.STARTED);
            return state.withProgress(progress.withQuests(quests));
        }
    }

    /** Новий стан завдання. Його обчислює QuestRules, а записує QuestService (М7). */
    record SetQuest(String quest, QuestState questState) implements StoryEvent {
        public SetQuest {
            requireName(quest, "Quest");
            Objects.requireNonNull(questState);
        }

        @Override
        public StoryState applyTo(StoryState state) {
            Progress progress = state.progress();
            if (questState.equals(progress.quests().get(quest))) {
                return state;
            }
            Map<String, QuestState> quests = new TreeMap<>(progress.quests());
            quests.put(quest, questState);
            return state.withProgress(progress.withQuests(quests));
        }
    }

    /**
     * Сцена стає активною з першого кроку. Її відтворює SceneRunner (М6), а після виходу з гри
     * продовжує з progress.scene_step (TECH_SPEC 4.4, Б25). Ефект start_scene (4.2).
     */
    record StartScene(String scene) implements StoryEvent {
        public StartScene {
            requireName(scene, "Scene");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            return state.withProgress(state.progress().withScene(scene, 0));
        }
    }

    /** Оновлення безпечного кроку або завершення поточної сцени. */
    record SaveScene(String scene, int step, SceneResume resume) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withProgress(state.progress().withScene(scene, step, resume));
        }
    }

    /**
     * Зміна в місті записується в стан. Блоки ставить WorldPatches один раз на кожну назву (TECH_SPEC 8).
     * Ефект apply_patch (4.2).
     */
    record ApplyPatch(String patch) implements StoryEvent {
        public ApplyPatch {
            requireName(patch, "Patch");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            if (state.patches().contains(patch)) {
                return state;
            }
            Set<String> patches = new TreeSet<>(state.patches());
            patches.add(patch);
            return state.withPatches(patches);
        }
    }

    /**
     * Дія на пів дня завершує фазу (TECH_SPEC 3.5): ранок → вечір → ніч. Ніч закінчує лише сон,
     * тому вночі ефект нічого не змінює. Ефект end_phase (4.2).
     */
    record EndPhase() implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            Clock clock = state.clock();
            Phase next = switch (clock.phase()) {
                case MORNING -> Phase.EVENING;
                case EVENING, NIGHT -> Phase.NIGHT;
            };
            return next == clock.phase() ? state : state.withClock(clock.withPhase(next));
        }
    }

    /**
     * Ніч минула (TECH_SPEC 3.5): новий день, ранок і все, що стається щоранку. Прогноз перед сном
     * рахує те саме (CalendarRules.nextMorning), тож показане перед сном і є тим, що станеться.
     */
    record NewDay() implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return CalendarRules.nextMorning(state).state();
        }
    }

    /** Герой дізнався факт сьогодні. Повторно той самий факт не записується. Ефект record_fact (TECH_SPEC 4.2). */
    record RecordFact(String fact) implements StoryEvent {
        public RecordFact {
            requireName(fact, "Fact");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            if (state.facts().stream().anyMatch(known -> known.id().equals(fact))) {
                return state;
            }
            List<Fact> facts = new ArrayList<>(state.facts());
            facts.add(new Fact(fact, state.clock().day()));
            return state.withFacts(facts);
        }
    }

    /**
     * Змінює те, що історія пам'ятає про NPC (TECH_SPEC 3.2): стан, ім'я над головою, якір.
     * Порожнє поле лишає старе значення. Ефект set_npc (4.2).
     */
    record SetNpc(String npc, Optional<Life> life, Optional<Boolean> named, Optional<String> anchor) implements StoryEvent {
        public SetNpc {
            requireName(npc, "NPC");
            Objects.requireNonNull(life);
            Objects.requireNonNull(named);
            Objects.requireNonNull(anchor);
        }

        @Override
        public StoryState applyTo(StoryState state) {
            NpcState current = state.npc(npc);
            NpcState next = new NpcState(life.orElse(current.life()), named.orElse(current.named()),
                    anchor.orElse(current.anchor()), current.memory());
            if (next.equals(current) && state.npcs().containsKey(npc)) {
                return state;
            }
            Map<String, NpcState> npcs = new TreeMap<>(state.npcs());
            npcs.put(npc, next);
            return state.withNpcs(npcs);
        }
    }

    /**
     * Перехід машини станів сюжету (TECH_SPEC 3.4): лише з вузла from і лише вперед. Якщо вузол уже інший
     * (перехід уже стався або розробник переставив вузол), подія нічого не змінює. Розділ береться з назви вузла.
     */
    record Advance(String from, String to) implements StoryEvent {
        public Advance {
            if (from == null || !Progress.isKnownNode(from)) throw new IllegalArgumentException("Unknown node: " + from);
            if (to == null || !Progress.isKnownNode(to)) throw new IllegalArgumentException("Unknown node: " + to);
        }

        @Override
        public StoryState applyTo(StoryState state) {
            Progress progress = state.progress();
            if (!progress.node().equals(from)) {
                return state;
            }
            int chapter = Progress.chapterOf(to);
            return state.withProgress(progress.withNode(to, chapter < 0 ? progress.chapter() : chapter));
        }
    }

    /**
     * Ім'я, яке гравець назвав писареві (TECH_SPEC 3.4, c1.auction). У книзі все одно «Ніхто»,
     * а це ім'я повертається у фіналі. Порожнє ім'я сюди не потрапляє: замість нього береться нік.
     */
    record SetHeroName(String name) implements StoryEvent {
        public SetHeroName {
            requireName(name, "Hero");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            return state.withProgress(state.progress().withHeroName(name));
        }
    }

    /** Лічильник state.counters (TECH_SPEC 3.2): назва й значення. */
    record SetCounter(String name, int value) implements StoryEvent {
        public SetCounter {
            requireName(name, "Counter");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            Map<String, Integer> counters = new java.util.TreeMap<>(state.counters());
            counters.put(name, value);
            return state.withCounters(counters);
        }
    }

    /** Дедлайн у календарі (TECH_SPEC 3.2, 7.2): назва й день. HUD показує «До суду 2 дні». */
    record SetDeadline(String name, int day) implements StoryEvent {
        public SetDeadline {
            requireName(name, "Deadline");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            return state.withClock(state.clock().withDeadline(name, day));
        }
    }

    /** Перехід до вузла без умов. Лише для /vg goto: справжні переходи робить машина станів (TECH_SPEC 3.4). */
    record GoTo(String node) implements StoryEvent {
        public GoTo {
            if (node == null || !Progress.isKnownNode(node)) throw new IllegalArgumentException("Unknown node: " + node);
        }

        @Override
        public StoryState applyTo(StoryState state) {
            int chapter = Progress.chapterOf(node);
            Progress progress = state.progress();
            return state.withProgress(progress.withNode(node, chapter < 0 ? progress.chapter() : chapter));
        }
    }

    /** Стан нової гри. */
    record Reset() implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return StoryState.initial();
        }
    }

    private static void requireName(String name, String what) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException(what + " name is empty");
    }
}
