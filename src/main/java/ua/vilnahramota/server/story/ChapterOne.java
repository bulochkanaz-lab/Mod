package ua.vilnahramota.server.story;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Fact;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.network.BootOffer;
import ua.vilnahramota.network.HeroName;
import ua.vilnahramota.network.NamePrompt;
import ua.vilnahramota.server.scene.SceneRunner;
import ua.vilnahramota.server.world.Anchor;
import ua.vilnahramota.server.world.Zone;
import ua.vilnahramota.server.world.ZoneService;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static ua.vilnahramota.core.rules.ChapterOneRules.*;

/**
 * Розділ 1 «Ніхто» (сценарій; TECH_SPEC 3.4, Б1–Б3): машина станів c1.survive → c1.knights → c1.dungeon →
 * c1.auction → c2.work. Що бачить і чує гравець, лежить у сценах і розмовах контенту. Тут лише те, чого сцени
 * не вміють: коли приходять лицарі, обшук і чобіт, ніч у темниці й ім'я для писаря.
 */
public final class ChapterOne {
    /** Сцени розділу 1 у story/scenes. */
    public static final String SCENE_KNIGHTS = "c1.knights";
    public static final String SCENE_DUNGEON = "c1.dungeon";
    public static final String SCENE_SLEEP_HINT = "c1.sleep_hint";
    public static final String SCENE_AUCTION = "c1.auction";
    public static final String SCENE_SOLD = "c1.sold";
    /** Факт із розмови в темниці: від нього рахуються 15 днів до Дня Терезів (TECH_SPEC 3.3). */
    public static final String FACT_FIFTEEN_DAYS = "neighbour_15_days";

    /** Пости на дорозі й мосту (Б1) і зона мосту. У місто через них не пройти до лицарів. */
    private static final List<String> POSTS = List.of("road.checkpoint", "bridge.post");
    private static final String BRIDGE_ZONE = "bridge";
    private static final String BARRACKS_BED = "count.barracks_bed";
    private static final int CHECK_TICKS = 10;

    /** Кому в цій сесії вже відкрито вибір чобота чи ім'я: екран не відкривається вдруге поверх першого. */
    private static final Set<UUID> BOOT_OFFERED = new HashSet<>();
    private static final Set<UUID> NAME_PROMPTED = new HashSet<>();

    private ChapterOne() {
    }

    /**
     * Машина розділу щопівсекунди для кожного гравця. На сервері GameTest вимкнена: тестові гравці стоять біля
     * мосту, і лицарі зірвали б чужі тести. Тести розділу кличуть check напряму.
     */
    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % CHECK_TICKS == 0
                && !GameTestHooks.isGametestServer()) {
            check(player);
        }
    }

    /** Один крок машини розділу 1 для гравця. */
    public static void check(ServerPlayer player) {
        if (!ZoneService.isStoryWorld(player.level()) || !player.isAlive() || player.isSpectator()) {
            return;
        }
        StoryState state = StoryService.getState(player);
        boolean quiet = state.progress().scene().isEmpty() && !DialogueService.isOpen(player);
        switch (state.progress().node()) {
            case SURVIVE -> survive(player, state, quiet);
            case KNIGHTS -> knights(player, state, quiet);
            case DUNGEON -> dungeon(player, state, quiet);
            case AUCTION -> auction(player, state, quiet);
            default -> {
            }
        }
    }

    // ---- c1.survive ----

    /** Звичайне виживання, доки не прийдуть лицарі: друга ніч, 40 хвилин або пост (3.4, Б1, Б3). */
    private static void survive(ServerPlayer player, StoryState state, boolean quiet) {
        MinecraftServer server = player.server;
        long now = player.level().getGameTime();
        Integer start = state.counters().get(SURVIVE_START);
        if (start == null) {
            forgetWindows(player);
            StoryService.apply(server, new StoryEvent.SetCounter(SURVIVE_START, (int) now));
            return;
        }
        if (quiet && knightsDue(state.clock().day(), now - start, atPost(player))) {
            StoryService.apply(server, new StoryEvent.Advance(SURVIVE, KNIGHTS));
            SceneRunner.start(player, SCENE_KNIGHTS);
        }
    }

    /** Гравець біля поста на дорозі чи мосту, на мосту або вже в місті (Б1). */
    static boolean atPost(ServerPlayer player) {
        for (String post : POSTS) {
            Anchor anchor = ZoneService.anchor(post);
            if (anchor != null && anchor.pos().closerThan(player.position(), postRadius())) {
                return true;
            }
        }
        Zone zone = ZoneService.at(player.blockPosition());
        return zone != null && (zone.id().equals(BRIDGE_ZONE) || zone.type() == Zone.Type.CITY);
    }

    // ---- c1.knights ----

    /**
     * Після сцени лицарів: хто здався, той вибирає, що сховати в чоботі; хто опирався, у того забирають усе.
     * Якщо сцени немає (розробник переставив вузол), вона починається знову.
     */
    private static void knights(ServerPlayer player, StoryState state, boolean quiet) {
        if (!quiet) {
            return;
        }
        if (state.hasFlag(SURRENDERED)) {
            if (BOOT_OFFERED.add(player.getUUID())) {
                StorySync.deliver(player, new BootOffer());
            }
        } else if (state.hasFlag(RESISTED)) {
            arrest(player, -1);
        } else {
            SceneRunner.start(player, SCENE_KNIGHTS);
        }
    }

    /** Гравець вибрав, що сховати в чоботі: слот інвентарю або -1. Пакет BootChoice. */
    public static boolean boot(ServerPlayer player, int slot) {
        StoryState state = StoryService.getState(player);
        if (!state.progress().node().equals(KNIGHTS) || !state.hasFlag(SURRENDERED) || state.hasFlag(ARRESTED)
                || !state.progress().scene().isEmpty()) {
            VilnaHramota.LOGGER.warn("Ignored boot choice from {}: no arrest is waiting", player.getName().getString());
            return false;
        }
        arrest(player, slot);
        return true;
    }

    /**
     * Обшук (сценарій, розділ 1): усе з інвентарю, броні й другої руки йде у сховище Confiscated, крім того,
     * що сховано в чоботі. Потім темниця.
     */
    static void arrest(ServerPlayer player, int bootSlot) {
        MinecraftServer server = player.server;
        Inventory inventory = player.getInventory();
        ItemStack boot = ItemStack.EMPTY;
        if (bootSlot >= 0 && bootSlot < inventory.getContainerSize()) {
            boot = inventory.getItem(bootSlot).split(bootItems());
        }
        List<ItemStack> taken = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.removeItemNoUpdate(slot);
            if (!stack.isEmpty()) {
                taken.add(stack);
            }
        }
        ItemStack carried = player.containerMenu.getCarried();
        if (!carried.isEmpty()) {
            taken.add(carried);
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
        Confiscated.add(server, taken);
        if (!boot.isEmpty()) {
            inventory.add(boot);
        }
        player.inventoryMenu.broadcastChanges();
        StoryService.apply(server, new StoryEvent.SetFlag(ARRESTED, true));
        StoryService.apply(server, new StoryEvent.Advance(KNIGHTS, DUNGEON));
        BOOT_OFFERED.remove(player.getUUID());
        enterDungeon(player);
    }

    // ---- c1.dungeon ----

    private static void enterDungeon(ServerPlayer player) {
        StoryService.apply(player.server, new StoryEvent.SetCounter(DUNGEON_START, (int) player.level().getGameTime()));
        SceneRunner.start(player, SCENE_DUNGEON);
    }

    /**
     * Темниця: щойно сусід сказав про 15 днів, у календарі з'являється День Терезів. Через 5 хвилин без сну
     * сусід сам каже «Спи, вранці торг» (3.4).
     */
    private static void dungeon(ServerPlayer player, StoryState state, boolean quiet) {
        MinecraftServer server = player.server;
        if (!state.clock().deadlines().containsKey(DAY_OF_SCALES)) {
            for (Fact fact : state.facts()) {
                if (fact.id().equals(FACT_FIFTEEN_DAYS)) {
                    StoryService.apply(server, new StoryEvent.SetDeadline(DAY_OF_SCALES, executionDay(fact.day())));
                }
            }
        }
        Integer start = state.counters().get(DUNGEON_START);
        if (!quiet || state.hasFlag(SLEEP_HINT)) {
            return;
        }
        if (start == null) {
            enterDungeon(player); // розробник прийшов сюди командою /vg goto c1.dungeon
        } else if (player.level().getGameTime() - start >= sleepHintTicks()) {
            StoryService.apply(server, new StoryEvent.SetFlag(SLEEP_HINT, true));
            SceneRunner.start(player, SCENE_SLEEP_HINT);
        }
    }

    /**
     * Гравець ліг на солом'яне ліжко в темниці: «Гравець ліг спати» (3.4). Ванільний сон не починається, бо в розділі 1
     * він можливий лише вночі, а торг уже вранці. Ніч минає в сцені торгу.
     */
    @SubscribeEvent
    public static void sleep(CanPlayerSleepEvent event) {
        ServerPlayer player = event.getEntity();
        if (!ZoneService.isStoryWorld(player.level()) || !StoryService.getState(player).progress().node().equals(DUNGEON)) {
            return;
        }
        Player.BedSleepingProblem problem = event.getProblem();
        if (problem != null && problem != Player.BedSleepingProblem.NOT_POSSIBLE_NOW) {
            return;
        }
        event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM);
        dungeonNight(player);
    }

    /** Ніч у темниці: вузол торгу й сцена, яка починається темрявою ночі. */
    public static boolean dungeonNight(ServerPlayer player) {
        StoryState state = StoryService.getState(player);
        if (!state.progress().node().equals(DUNGEON) || !state.progress().scene().isEmpty() || DialogueService.isOpen(player)) {
            return false;
        }
        StoryService.apply(player.server, new StoryEvent.Advance(DUNGEON, AUCTION));
        return SceneRunner.start(player, SCENE_AUCTION);
    }

    // ---- c1.auction ----

    /**
     * Торг: поки сцена тримає екран чорним, небо переходить на світанок і робиться точка сну. Писар питає ім'я,
     * граф платить, і з двору графа починається розділ 2. Адреса героя тепер барак графа (TECH_SPEC 3.3, 3.4).
     */
    private static void auction(ServerPlayer player, StoryState state, boolean quiet) {
        MinecraftServer server = player.server;
        if (state.hasFlag(NIGHT_PASSED) && !state.hasFlag(DAWN)) {
            StoryService.apply(server, new StoryEvent.SetFlag(DAWN, true));
            StoryClock.nextDay(server);
            return;
        }
        if (!quiet) {
            return;
        }
        if (state.hasFlag(SOLD)) {
            StoryService.apply(server, new StoryEvent.Advance(AUCTION, WORK));
            StoryService.setAddress(server, Address.BARRACKS);
            Anchor bed = ZoneService.anchor(BARRACKS_BED);
            if (bed != null) {
                player.setRespawnPosition(Level.OVERWORLD, bed.blockPos(), bed.yaw(), true, false);
            }
            NAME_PROMPTED.remove(player.getUUID());
        } else if (!state.hasFlag(NAME_ASKED)) {
            SceneRunner.start(player, SCENE_AUCTION);
        } else if (state.progress().heroName().isEmpty()) {
            if (NAME_PROMPTED.add(player.getUUID())) {
                StorySync.deliver(player, new NamePrompt());
            }
        } else {
            SceneRunner.start(player, SCENE_SOLD);
        }
    }

    /**
     * Ім'я для писаря: пакет HeroName. Порожнє теж приймається, тоді береться нік (3.4). Коди форматування
     * й керівні символи прибираються, бо ім'я повернеться у фіналі.
     */
    public static boolean name(ServerPlayer player, String typed) {
        StoryState state = StoryService.getState(player);
        if (!state.progress().node().equals(AUCTION) || !state.hasFlag(NAME_ASKED) || !state.progress().heroName().isEmpty()) {
            VilnaHramota.LOGGER.warn("Ignored hero name from {}: the scribe is not asking", player.getName().getString());
            return false;
        }
        String name = clean(typed);
        if (name.isEmpty()) {
            name = player.getGameProfile().getName();
        }
        StoryService.apply(player.server, new StoryEvent.SetHeroName(name));
        return SceneRunner.start(player, SCENE_SOLD);
    }

    static String clean(String typed) {
        StringBuilder out = new StringBuilder();
        typed.codePoints()
                .filter(c -> c != '§' && !Character.isISOControl(c))
                .forEach(out::appendCodePoint);
        String name = out.toString().strip().replaceAll("\\s+", " ");
        return name.length() > HeroName.MAX_LENGTH ? name.substring(0, HeroName.MAX_LENGTH).strip() : name;
    }

    // ---- Події ----

    /** Чи чекає сервер відповіді з вікна чобота або імені. */
    static boolean waitsForWindow(Player player) {
        return BOOT_OFFERED.contains(player.getUUID()) || NAME_PROMPTED.contains(player.getUUID());
    }

    /** Вікна на клієнті вже немає, тож check відкриє його знову. */
    private static void forgetWindows(Player player) {
        BOOT_OFFERED.remove(player.getUUID());
        NAME_PROMPTED.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        forgetWindows(event.getEntity());
    }

    /** Екран смерті закриває вікно чобота чи імені. Без цього розділ зупинився б до перезаходу. */
    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        forgetWindows(event.getEntity());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        BOOT_OFFERED.clear();
        NAME_PROMPTED.clear();
    }
}
