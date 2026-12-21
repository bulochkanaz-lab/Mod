package ua.vilnahramota.server.story;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.core.state.Clock;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.network.SceneCue;
import ua.vilnahramota.network.SleepForecast;
import ua.vilnahramota.server.world.ZoneService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Сюжетний годинник (TECH_SPEC 3.5, 3.6): небо за фазою, сон із прогнозом, «Зачекати» й точки повернення після сну.
 *
 * У розділі 1 календар звичайний: небо йде саме, ванільне ліжко пропускає ніч, а годинник лише рахує світанки
 * (новий сюжетний день) і фази за небом. З розділу 2 doDaylightCycle вимкнено, і небо веде годинник:
 * воно йде до кінця фази й там чекає. Ліжко тоді показує прогноз, а ніч минає під затемненням.
 *
 * Діє лише у світі «Вільної грамоти» (ZoneService.isStoryWorld, TECH_SPEC 2.7). Стан змінює через StoryService.
 */
public final class StoryClock {
    /** Скільки тіків екран темніє перед ніччю й світлішає після. */
    static final int NIGHT_FADE = 20;
    /** Те саме для «Зачекати». */
    static final int WAIT_FADE = 10;
    /** Наскільки можна відійти від ліжка, поки читаєш прогноз. Ваніль дає лягти з трьох блоків. */
    private static final double BED_REACH = 4;

    /** Ліжко, на яке гравець натиснув: сон підтверджують саме біля нього. */
    private static final Map<UUID, BlockPos> BEDS = new HashMap<>();
    private static final Map<UUID, Fade> FADES = new LinkedHashMap<>();
    /** Розділ 1: день неба, який уже пораховано. Порожньо, доки годинник не побачив небо. */
    private static Long lastSkyDay;
    /** Розділ 1: ванільний сон пропустив ніч, і після нового ранку потрібна точка sleep. */
    private static boolean sleepCheckpointDue;

    private enum Kind { NIGHT, WAIT }

    /**
     * Затемнення: спершу темніє, потім минає ніч або фаза, потім світлішає. Тримає самого гравця, а не лише UUID:
     * FakePlayer у GameTest немає в списку гравців сервера.
     */
    private static final class Fade {
        final ServerPlayer player;
        final Kind kind;
        final int length;
        int ticks;
        boolean passed;

        Fade(ServerPlayer player, Kind kind) {
            this.player = player;
            this.kind = kind;
            this.length = kind == Kind.NIGHT ? NIGHT_FADE : WAIT_FADE;
        }
    }

    private StoryClock() {
    }

    // ---- Небо ----

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        if (!ZoneService.isStoryWorld(level)) {
            lastSkyDay = null;
            return;
        }
        StoryState state = StoryService.getState(server);
        boolean storyTime = CalendarRules.storyTime(state.progress().chapter());
        // 2.7: doDaylightCycle вимикається з розділу 2, бо часом керує сюжет.
        GameRules.BooleanValue daylight = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        if (daylight.get() == storyTime) {
            daylight.set(!storyTime, server);
        }
        if (storyTime) {
            lastSkyDay = null;
            followClock(server, level, state.clock());
        } else {
            followSky(server, level);
        }
        tickFades(server);
        if (sleepCheckpointDue) {
            sleepCheckpointDue = false;
            Checkpoints.afterSleep(server);
        }
    }

    /** Сюжетний час: небо йде до кінця фази й чекає. Стрибок (новий день, «Зачекати») одразу бачить клієнт. */
    private static void followClock(MinecraftServer server, ServerLevel level, Clock clock) {
        long now = level.getDayTime();
        long next = CalendarRules.nextSky(clock, now);
        if (next != now) {
            level.setDayTime(next);
            if (next != now + 1) {
                server.forceTimeSynchronization();
            }
        }
    }

    /** Розділ 1: кожен світанок — новий сюжетний день, фаза йде за небом. Назад фаза не повертається. */
    private static void followSky(MinecraftServer server, ServerLevel level) {
        long time = level.getDayTime();
        long skyDay = CalendarRules.skyDay(time);
        if (lastSkyDay == null || skyDay < lastSkyDay) {
            lastSkyDay = skyDay;
        }
        while (lastSkyDay < skyDay) {
            lastSkyDay++;
            StoryService.apply(server, new StoryEvent.NewDay());
        }
        Phase sky = CalendarRules.skyPhase(time);
        StoryState state = StoryService.getState(server);
        while (state.clock().phase().compareTo(sky) < 0) {
            state = StoryService.apply(server, new StoryEvent.EndPhase());
        }
    }

    // ---- Ліжко ----

    /**
     * Гравець ліг у ліжко. У розділі 1 це звичайний сон. З розділу 2 ванільний сон не починається: якщо ваніль
     * нічого не має проти (крім денного часу), гравець бачить прогноз. Далеко, перешкода чи чудовиська поруч
     * лишаються ванільними відмовами.
     */
    @SubscribeEvent
    public static void canSleep(CanPlayerSleepEvent event) {
        ServerPlayer player = event.getEntity();
        if (!ZoneService.isStoryWorld(player.level())
                || !CalendarRules.storyTime(StoryService.getState(player).progress().chapter())) {
            return;
        }
        Player.BedSleepingProblem problem = event.getProblem();
        if (problem != null && problem != Player.BedSleepingProblem.NOT_POSSIBLE_NOW) {
            return;
        }
        BlockPos bed = event.getPos();
        // Ваніль шукає чудовиськ лише вночі, а сюжетний сон можливий і з вечора.
        if (problem == Player.BedSleepingProblem.NOT_POSSIBLE_NOW && !player.isCreative() && monstersNear(player, bed)) {
            event.setProblem(Player.BedSleepingProblem.NOT_SAFE);
            return;
        }
        event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM);
        requestSleep(player, bed);
    }

    /** Прогноз перед сном (3.5): ті самі рядки, що дасть ранок. Відповідь — sleep або waitPhase. */
    public static boolean requestSleep(ServerPlayer player, BlockPos bed) {
        if (busy(player)) {
            return false;
        }
        StoryState state = StoryService.getState(player);
        BEDS.put(player.getUUID(), bed.immutable());
        StorySync.deliver(player, new SleepForecast(state.clock().phase(), state.clock().day(),
                CalendarRules.nextMorning(state).lines()));
        return true;
    }

    /**
     * Гравець прочитав прогноз і лягає спати. Сервер рахує прогноз наново: небезпечний рядок вимагає підтвердження.
     * Екран темніє, минає ніч, створюються точки повернення, і екран світлішає вже вранці.
     */
    public static boolean sleep(ServerPlayer player, boolean acceptDanger) {
        BlockPos bed = BEDS.remove(player.getUUID());
        if (bed == null || !nearBed(player, bed)) {
            VilnaHramota.LOGGER.warn("Ignored sleep from {}: no bed nearby", player.getName().getString());
            return false;
        }
        if (!ZoneService.isStoryWorld(player.level()) || busy(player)) {
            return false;
        }
        StoryState state = StoryService.getState(player);
        if (!CalendarRules.storyTime(state.progress().chapter())) {
            return false;
        }
        if (CalendarRules.nextMorning(state).danger() && !acceptDanger) {
            VilnaHramota.LOGGER.warn("Ignored sleep from {}: the forecast has a danger line that was not confirmed",
                    player.getName().getString());
            return false;
        }
        startFade(player, Kind.NIGHT);
        return true;
    }

    /** «Зачекати» (3.5): ранок стає вечором, вечір — ніччю. Ніч закінчує лише сон. */
    public static boolean waitPhase(ServerPlayer player) {
        if (!ZoneService.isStoryWorld(player.level()) || busy(player)) {
            return false;
        }
        StoryState state = StoryService.getState(player);
        if (!CalendarRules.storyTime(state.progress().chapter()) || !CalendarRules.canWait(state.clock().phase())) {
            return false;
        }
        BEDS.remove(player.getUUID());
        startFade(player, Kind.WAIT);
        return true;
    }

    /**
     * Наступний день одразу, без прогнозу й затемнення: /vg day next (TECH_SPEC 9.4). У розділі 1 небо переходить
     * на наступний світанок, як після ванільного сну. Точки повернення створюються так само, як після сну.
     */
    public static StoryState nextDay(MinecraftServer server) {
        StoryState state = StoryService.getState(server);
        if (CalendarRules.storyTime(state.progress().chapter())) {
            return passNight(server);
        }
        ServerLevel level = server.overworld();
        long skyDay = CalendarRules.skyDay(level.getDayTime());
        if (lastSkyDay == null) {
            lastSkyDay = skyDay;
        }
        level.setDayTime((skyDay + 1) * CalendarRules.DAY_TICKS);
        server.forceTimeSynchronization();
        followSky(server, level);
        Checkpoints.afterSleep(server);
        return StoryService.getState(server);
    }

    /** Ніч минає (3.5): новий день, світанок на небі, нічні зміни світу й точки повернення. */
    private static StoryState passNight(MinecraftServer server) {
        StoryState state = StoryService.apply(server, new StoryEvent.NewDay());
        ServerLevel level = server.overworld();
        level.setDayTime(CalendarRules.dawn(state.clock().day()));
        server.forceTimeSynchronization();
        NeoForge.EVENT_BUS.post(new NightPassedEvent(level));
        Checkpoints.afterSleep(server);
        return StoryService.getState(server);
    }

    private static void endPhase(MinecraftServer server) {
        StoryState state = StoryService.apply(server, new StoryEvent.EndPhase());
        followClock(server, server.overworld(), state.clock());
    }

    // ---- Затемнення ----

    private static void startFade(ServerPlayer player, Kind kind) {
        Fade fade = new Fade(player, kind);
        FADES.put(player.getUUID(), fade);
        StorySync.deliver(player, new SceneCue(SceneCue.Kind.BEGIN, 0));
        StorySync.deliver(player, new SceneCue(SceneCue.Kind.BLACK, fade.length));
    }

    private static void tickFades(MinecraftServer server) {
        List<Runnable> actions = new ArrayList<>();
        Iterator<Map.Entry<UUID, Fade>> iterator = FADES.entrySet().iterator();
        while (iterator.hasNext()) {
            Fade fade = iterator.next().getValue();
            ServerPlayer player = fade.player;
            if (player.isRemoved() || player.hasDisconnected()) {
                iterator.remove();
                continue;
            }
            fade.ticks++;
            if (!fade.passed && fade.ticks >= fade.length) {
                fade.passed = true;
                actions.add(() -> {
                    if (fade.kind == Kind.NIGHT) {
                        passNight(server);
                    } else {
                        endPhase(server);
                    }
                    light(player, SceneCue.Kind.CLEAR, fade.length);
                });
            } else if (fade.passed && fade.ticks >= 2 * fade.length) {
                iterator.remove();
                actions.add(() -> light(player, SceneCue.Kind.END, 0));
            }
        }
        actions.forEach(Runnable::run);
    }

    /** Світлішає лише тоді, коли не почалася сцена: сцена сама керує екраном. */
    private static void light(ServerPlayer player, SceneCue.Kind kind, int ticks) {
        if (StoryService.getState(player).progress().scene().isEmpty()) {
            StorySync.deliver(player, new SceneCue(kind, ticks));
        }
    }

    /** Ніч уже минає або йде затемнення «Зачекати». */
    public static boolean fading(ServerPlayer player) {
        return FADES.containsKey(player.getUUID());
    }

    // ---- Перевірки ----

    /** Під час сцени, розмови чи затемнення спати й чекати не можна. */
    private static boolean busy(ServerPlayer player) {
        return !player.isAlive() || player.isSpectator() || FADES.containsKey(player.getUUID())
                || DialogueService.isOpen(player) || !StoryService.getState(player).progress().scene().isEmpty();
    }

    private static boolean nearBed(ServerPlayer player, BlockPos bed) {
        if (player.level() != player.server.overworld() || !player.level().getBlockState(bed).is(BlockTags.BEDS)) {
            return false;
        }
        Vec3 center = Vec3.atBottomCenterOf(bed);
        return Math.abs(player.getX() - center.x) <= BED_REACH && Math.abs(player.getY() - center.y) <= BED_REACH
                && Math.abs(player.getZ() - center.z) <= BED_REACH;
    }

    /** Ванільна перевірка: чудовиська в коробці 16×10×16 навколо ліжка не дають заснути. */
    private static boolean monstersNear(ServerPlayer player, BlockPos bed) {
        Vec3 center = Vec3.atBottomCenterOf(bed);
        return !player.level().getEntitiesOfClass(Monster.class,
                new AABB(center.x - 8, center.y - 5, center.z - 8, center.x + 8, center.y + 5, center.z + 8),
                monster -> monster.isPreventingPlayerRest(player)).isEmpty();
    }

    // ---- Події ----

    /** Розділ 1: ванільний сон пропустив ніч. Новий ранок порахує tick, точку sleep зробить одразу після нього. */
    @SubscribeEvent
    public static void vanillaSleep(SleepFinishedTimeEvent event) {
        if (event.getLevel() instanceof ServerLevel level && ZoneService.isStoryWorld(level)
                && !CalendarRules.storyTime(StoryService.getState(level).progress().chapter())) {
            sleepCheckpointDue = true;
        }
    }

    /** Вихід посеред затемнення до ночі скасовує сон: день не минає, гравець ляже знову. */
    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        BEDS.remove(event.getEntity().getUUID());
        FADES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        BEDS.clear();
        FADES.clear();
        lastSkyDay = null;
        sleepCheckpointDue = false;
    }
}
