package ua.vilnahramota.server.story;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Balance;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.content.Quest.Objective;
import ua.vilnahramota.core.content.Quest.ObjectiveType;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.core.rules.QuestRules;
import ua.vilnahramota.core.state.Clock;
import ua.vilnahramota.core.state.QuestState;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.network.JournalPage;
import ua.vilnahramota.network.StorySnapshot;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.world.Anchor;
import ua.vilnahramota.server.world.ZoneService;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Завдання гравця (TECH_SPEC 4.3, 7.2, 7.4): прогрес цілей, нагороди, мета на HUD і сторінка журналу.
 * Стан пише лише через StoryService (подія SetQuest), правила рахує QuestRules.
 *
 * Як зараховуються цілі:
 * - talk, deliver — клік по NPC (QuestService.talkTo, рішення автора 2026-12-21): розмова з поля dialogue,
 *   її кінець зараховує ціль; без dialogue одразу. Для deliver речі забираються в кінці.
 * - blueprint — кожен поставлений блок креслення (QuestService.blueprintPlaced).
 * - reach, carry — гравець біля якоря (radius з balance.json); для carry речі забираються.
 * - collect — скільки речей зараз у гравця; inspect — клік по блоку біля якоря;
 *   defeat — гравець переміг сутність; wait — змінилася фаза дня.
 */
public final class QuestService {
    /** Як часто перевіряти reach, collect, carry і wait, у тіках гравця. */
    private static final int CHECK_TICKS = 10;
    /** Наскільки близько до якоря має бути блок, щоб клік по ньому був «оглядом» (inspect). */
    private static final double INSPECT_DISTANCE = 1.5;

    /** Розмова з цілі talk/deliver, яка зараз іде. */
    private record Pending(String quest, String objective, String dialogue) {
    }

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    /** Завдання, яке гравець вибрав у журналі («Показати шлях»). */
    private static final Map<UUID, String> TRACKED = new HashMap<>();
    /** Останнє розпочате завдання: його мета на HUD, доки гравець не вибере інше. */
    private static String lastStarted = "";
    /** День і фаза під час останньої перевірки: wait виконано, щойно вони змінилися (зокрема після сну вранці). */
    private static Clock lastClock;
    /** Де стоїть креслення: його знає код креслень (server/world, М7 Astra). Поки його немає, напряму до креслення нема. */
    private static Function<String, Optional<Vec3>> blueprints = blueprint -> Optional.empty();

    private QuestService() {
    }

    // ---- Для інших модулів ----

    /**
     * Додає прогрес цілі. Якщо всі цілі виконано, завдання завершується й видає on_complete.
     *
     * @return true, якщо прогрес зараховано
     */
    public static boolean progress(ServerPlayer player, String questId, String objectiveId, int amount) {
        Quest quest = ContentLoader.current().quests().get(questId);
        QuestState state = StoryService.getState(player).progress().quests().get(questId);
        if (quest == null || !QuestRules.active(state)) {
            return false;
        }
        return save(player, quest, state, QuestRules.advance(quest, state, objectiveId, amount));
    }

    /**
     * Клік по NPC (рішення автора 2026-12-21). Шукає доступну ціль talk чи deliver з цим NPC, спершу у вибраному
     * завданні. Під час розмови чи сцени нічого не робить.
     *
     * @return true, якщо почалася розмова або ціль зараховано; false — у NPC для гравця зараз немає справи
     */
    public static boolean talkTo(ServerPlayer player, String npc) {
        if (DialogueService.isOpen(player) || !StoryService.getState(player).progress().scene().isEmpty()) {
            return false;
        }
        for (Map.Entry<String, Quest> entry : activeQuests(player)) {
            QuestState state = StoryService.getState(player).progress().quests().get(entry.getKey());
            for (Objective objective : QuestRules.available(entry.getValue(), state)) {
                boolean talk = objective.type() == ObjectiveType.TALK || objective.type() == ObjectiveType.DELIVER;
                if (!talk || !objective.npc().orElse("").equals(npc) || !hasItems(player, objective)) {
                    continue;
                }
                if (objective.dialogue().isEmpty()) {
                    return finishTalk(player, entry.getKey(), objective);
                }
                String dialogue = objective.dialogue().get();
                if (DialogueService.start(player, dialogue)) {
                    PENDING.put(player.getUUID(), new Pending(entry.getKey(), objective.id(), dialogue));
                    return true;
                }
                VilnaHramota.LOGGER.error("Quest {}, objective {}: dialogue {} did not start", entry.getKey(), objective.id(), dialogue);
            }
        }
        return false;
    }

    /**
     * Гравець поставив блок креслення (TECH_SPEC 4.3). Кожен блок — +1 до цілі blueprint з цим кресленням.
     *
     * @return true, якщо блок зараховано якійсь цілі
     */
    public static boolean blueprintPlaced(ServerPlayer player, String blueprint) {
        for (Map.Entry<String, Quest> entry : activeQuests(player)) {
            QuestState state = StoryService.getState(player).progress().quests().get(entry.getKey());
            for (Objective objective : QuestRules.available(entry.getValue(), state)) {
                if (objective.type() == ObjectiveType.BLUEPRINT && objective.blueprint().orElse("").equals(blueprint)) {
                    return progress(player, entry.getKey(), objective.id(), 1);
                }
            }
        }
        return false;
    }

    /** Код креслень підключає сюди пошук позиції креслення за назвою, щоб HUD показував, куди йти. */
    public static void setBlueprintTargets(Function<String, Optional<Vec3>> finder) {
        blueprints = Objects.requireNonNull(finder);
    }

    /** Відмова від завдання, якщо can_decline (TECH_SPEC 3.4: відмова не карається). */
    public static boolean decline(ServerPlayer player, String questId) {
        Quest quest = ContentLoader.current().quests().get(questId);
        QuestState state = StoryService.getState(player).progress().quests().get(questId);
        if (quest == null || state == null) {
            return false;
        }
        QuestState next = QuestRules.decline(quest, state);
        if (next.equals(state)) {
            return false;
        }
        StoryService.apply(player.server, new StoryEvent.SetQuest(questId, next));
        return true;
    }

    /** «Показати шлях» у журналі (TECH_SPEC 7.4): мета цього завдання стає метою на HUD. */
    public static boolean track(ServerPlayer player, String questId) {
        if (!QuestRules.active(StoryService.getState(player).progress().quests().get(questId))) {
            return false;
        }
        TRACKED.put(player.getUUID(), questId);
        StorySync.markDirty();
        return true;
    }

    /** Завдання, мета якого зараз на HUD: вибране в журналі, інакше останнє розпочате, інакше перше активне. */
    public static Optional<String> tracked(ServerPlayer player) {
        Map<String, QuestState> quests = StoryService.getState(player).progress().quests();
        String chosen = TRACKED.get(player.getUUID());
        if (chosen != null && QuestRules.active(quests.get(chosen)) && ContentLoader.current().quests().containsKey(chosen)) {
            return Optional.of(chosen);
        }
        if (QuestRules.active(quests.get(lastStarted)) && ContentLoader.current().quests().containsKey(lastStarted)) {
            return Optional.of(lastStarted);
        }
        return activeQuests(player).stream().map(Map.Entry::getKey).findFirst();
    }

    /** Мета на HUD (TECH_SPEC 7.2): перша доступна ціль вибраного завдання і куди йти. */
    public static Optional<StorySnapshot.Goal> goal(ServerPlayer player) {
        return tracked(player).flatMap(questId -> {
            Quest quest = ContentLoader.current().quests().get(questId);
            QuestState state = StoryService.getState(player).progress().quests().get(questId);
            return QuestRules.goal(quest, state).map(objective -> new StorySnapshot.Goal(questId, quest.title(),
                    objective.id(), objective.text(), QuestRules.progress(state, objective), objective.needed(),
                    target(player, objective), quest.hintAfterSeconds(), CalendarRules.halfDay(quest)));
        });
    }

    /** Сторінка журналу «Завдання» (TECH_SPEC 7.4): поточні, виконані, відкладені. */
    public static JournalPage journal(ServerPlayer player) {
        Map<String, QuestState> quests = StoryService.getState(player).progress().quests();
        String tracked = tracked(player).orElse("");
        List<JournalPage.QuestEntry> entries = new ArrayList<>();
        quests.forEach((id, state) -> {
            Quest quest = ContentLoader.current().quests().get(id);
            if (quest == null) {
                return;
            }
            List<Objective> available = QuestRules.available(quest, state);
            List<JournalPage.ObjectiveEntry> objectives = quest.objectives().stream()
                    .map(objective -> new JournalPage.ObjectiveEntry(objective.id(), objective.text(),
                            QuestRules.progress(state, objective), objective.needed(), available.contains(objective)))
                    .toList();
            entries.add(new JournalPage.QuestEntry(id, quest.title(), quest.chapter(), state.status(), id.equals(tracked),
                    quest.canDecline() && QuestRules.active(state), objectives, CalendarRules.halfDay(quest)));
        });
        entries.sort(Comparator.comparing((JournalPage.QuestEntry entry) -> entry.chapter()).thenComparing(JournalPage.QuestEntry::id));
        return new JournalPage(entries);
    }

    /**
     * Перевіряє цілі, які залежать від місця, речей і часу: reach, collect, carry, wait.
     * Її кличе тік гравця; тести кличуть напряму.
     */
    public static void check(ServerPlayer player) {
        Clock clock = StoryService.getState(player).clock();
        Clock moment = new Clock(clock.day(), clock.phase(), Map.of());
        boolean phaseChanged = lastClock != null && !lastClock.equals(moment);
        lastClock = moment;
        for (Map.Entry<String, Quest> entry : activeQuests(player)) {
            String questId = entry.getKey();
            Quest quest = entry.getValue();
            QuestState state = StoryService.getState(player).progress().quests().get(questId);
            for (Objective objective : QuestRules.available(quest, state)) {
                switch (objective.type()) {
                    case REACH -> {
                        if (near(player, objective)) {
                            progress(player, questId, objective.id(), objective.needed());
                        }
                    }
                    case COLLECT -> setProgress(player, questId, objective.id(),
                            StoryService.countItems(player, objective.item().orElse("")));
                    case CARRY -> {
                        if (hasItems(player, objective) && near(player, objective)) {
                            StoryService.takeItems(player, objective.item().orElse(""), objective.needed());
                            progress(player, questId, objective.id(), objective.needed());
                        }
                    }
                    case WAIT -> {
                        if (phaseChanged) {
                            progress(player, questId, objective.id(), 1);
                        }
                    }
                    default -> {
                    }
                }
            }
        }
    }

    // ---- Події ----

    /** Кличе StorySync після кожної зміни стану: щойно розпочате завдання стає метою на HUD. */
    static void stateChanged(StoryState before, StoryState after) {
        after.progress().quests().forEach((id, state) -> {
            if (QuestRules.active(state) && !QuestRules.active(before.progress().quests().get(id))) {
                lastStarted = id;
                TRACKED.clear();
            }
        });
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % CHECK_TICKS == 0) {
            check(player);
        }
    }

    /** Розмова з цілі talk/deliver закінчилася: якщо гравець дійшов до кінця, ціль зараховано. */
    @SubscribeEvent
    public static void dialogueClosed(DialogueEvent.Closed event) {
        Pending pending = PENDING.get(event.player().getUUID());
        if (pending == null || !pending.dialogue().equals(event.dialogue())) {
            return;
        }
        PENDING.remove(event.player().getUUID());
        if (!event.finished()) {
            return;
        }
        Quest quest = ContentLoader.current().quests().get(pending.quest());
        if (quest == null) {
            return;
        }
        quest.objectives().stream().filter(objective -> objective.id().equals(pending.objective())).findFirst()
                .filter(objective -> hasItems(event.player(), objective))
                .ifPresent(objective -> finishTalk(event.player(), pending.quest(), objective));
    }

    /** Огляд (inspect): клік по блоку біля якоря цілі. */
    @SubscribeEvent
    public static void inspect(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Vec3 clicked = Vec3.atCenterOf(event.getPos());
        for (Map.Entry<String, Quest> entry : activeQuests(player)) {
            QuestState state = StoryService.getState(player).progress().quests().get(entry.getKey());
            for (Objective objective : QuestRules.available(entry.getValue(), state)) {
                Anchor anchor = objective.anchor().map(ZoneService::anchor).orElse(null);
                if (objective.type() == ObjectiveType.INSPECT && anchor != null
                        && anchor.pos().distanceTo(clicked) <= INSPECT_DISTANCE) {
                    progress(player, entry.getKey(), objective.id(), objective.needed());
                }
            }
        }
    }

    /** Перемога над сутністю (defeat): +1 за кожну. */
    @SubscribeEvent
    public static void defeat(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType());
        for (Map.Entry<String, Quest> entry : activeQuests(player)) {
            QuestState state = StoryService.getState(player).progress().quests().get(entry.getKey());
            for (Objective objective : QuestRules.available(entry.getValue(), state)) {
                if (objective.type() == ObjectiveType.DEFEAT
                        && type.equals(objective.entity().map(ResourceLocation::tryParse).orElse(null))) {
                    progress(player, entry.getKey(), objective.id(), 1);
                }
            }
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
        TRACKED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        PENDING.clear();
        TRACKED.clear();
        lastStarted = "";
        lastClock = null;
    }

    // ---- Усередині ----

    /** Активні завдання гравця, що є в контенті: спершу вибране, далі за розділом і назвою. */
    private static List<Map.Entry<String, Quest>> activeQuests(ServerPlayer player) {
        Map<String, QuestState> quests = StoryService.getState(player).progress().quests();
        String chosen = TRACKED.getOrDefault(player.getUUID(), lastStarted);
        List<Map.Entry<String, Quest>> active = new ArrayList<>();
        quests.forEach((id, state) -> {
            Quest quest = ContentLoader.current().quests().get(id);
            if (quest != null && QuestRules.active(state)) {
                active.add(Map.entry(id, quest));
            }
        });
        active.sort(Comparator.comparing((Map.Entry<String, Quest> entry) -> !entry.getKey().equals(chosen))
                .thenComparing(entry -> entry.getValue().chapter())
                .thenComparing(Map.Entry::getKey));
        return active;
    }

    private static boolean save(ServerPlayer player, Quest quest, QuestState before, QuestState after) {
        if (after.equals(before)) {
            return false;
        }
        StoryService.apply(player.server, new StoryEvent.SetQuest(quest.id(), after));
        if (QuestRules.complete(quest, after)) {
            // Спершу done, потім нагороди: так ефекти не можуть завершити завдання вдруге.
            StoryService.apply(player.server, new StoryEvent.SetQuest(quest.id(), QuestRules.finish(after)));
            StoryService.applyEffects(player, quest.onComplete(), quest.title());
        }
        return true;
    }

    private static void setProgress(ServerPlayer player, String questId, String objectiveId, int value) {
        Quest quest = ContentLoader.current().quests().get(questId);
        QuestState state = StoryService.getState(player).progress().quests().get(questId);
        if (quest != null && QuestRules.active(state)) {
            save(player, quest, state, QuestRules.setProgress(quest, state, objectiveId, value));
        }
    }

    /** talk зараховується одразу; deliver ще забирає речі. */
    private static boolean finishTalk(ServerPlayer player, String questId, Objective objective) {
        if (objective.type() == ObjectiveType.DELIVER) {
            StoryService.takeItems(player, objective.item().orElse(""), objective.needed());
        }
        return progress(player, questId, objective.id(), objective.needed());
    }

    /** Для deliver і carry потрібні речі в інвентарі; інші цілі речей не просять. */
    private static boolean hasItems(ServerPlayer player, Objective objective) {
        boolean needsItems = objective.type() == ObjectiveType.DELIVER || objective.type() == ObjectiveType.CARRY;
        return !needsItems || StoryService.countItems(player, objective.item().orElse("")) >= objective.needed();
    }

    private static boolean near(ServerPlayer player, Objective objective) {
        Anchor anchor = objective.anchor().map(ZoneService::anchor).orElse(null);
        double radius = Balance.current().quests().reachRadius();
        return anchor != null && player.position().distanceToSqr(anchor.pos()) <= radius * radius;
    }

    /**
     * Куди йти до мети (TECH_SPEC 7.1: гравець завжди знає, куди йти). NPC — де він зараз, якщо поруч;
     * якір — його позиція. Для collect, defeat, wait місця немає.
     */
    private static Optional<Vec3> target(ServerPlayer player, Objective objective) {
        Optional<Vec3> npc = objective.npc().map(NpcDirector::find).map(Mob::position);
        if (npc.isPresent()) {
            return npc;
        }
        if (objective.blueprint().isPresent()) {
            return blueprints.apply(objective.blueprint().get());
        }
        return objective.anchor().map(ZoneService::anchor).map(Anchor::pos);
    }
}
