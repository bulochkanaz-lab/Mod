package ua.vilnahramota.server.story;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ua.vilnahramota.core.rules.ChapterOneRules;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.network.JournalAction;
import ua.vilnahramota.network.StoryHidden;
import ua.vilnahramota.network.StorySnapshot;
import ua.vilnahramota.network.ToastCue;
import ua.vilnahramota.server.world.ZoneService;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Що клієнт знає про історію (TECH_SPEC 3.7, 7.2, 7.4): StorySnapshot для HUD, ToastCue про зміну шкал,
 * JournalPage на запит. Клієнт сам стану не бачить, усе приходить звідси.
 *
 * Знімок надсилається під час входу, після зміни стану й раз на секунду, якщо мета зрушила (NPC іде), —
 * і лише тоді, коли він відрізняється від надісланого, тож не частіше разу на тік.
 */
public final class StorySync {
    /** Раз на скільки тіків перевіряти, чи зрушила мета (NPC, до якого йти, рухається). */
    private static final int TARGET_REFRESH_TICKS = 20;

    private static final Map<UUID, StorySnapshot> SENT = new HashMap<>();
    private static boolean dirty;
    private static String reason = "";

    private StorySync() {
    }

    /** Виконує дію з причиною для тостів, наприклад нагороди завдання з його назвою. */
    static <T> T withReason(String reasonKey, Supplier<T> action) {
        String previous = reason;
        reason = reasonKey == null ? "" : reasonKey;
        try {
            return action.get();
        } finally {
            reason = previous;
        }
    }

    /** Стан змінився (кличе лише StoryService.apply). */
    static void changed(MinecraftServer server, StoryState before, StoryState after) {
        dirty = true;
        for (Scale scale : Scale.values()) {
            int from = before.scales().get(scale);
            int to = after.scales().get(scale);
            // Заселення в родину (-1 → терпіння з вироку) і виїзд не є зміною шкали для тосту.
            if (from != to && from != Scales.NO_PATIENCE && to != Scales.NO_PATIENCE) {
                ToastCue toast = new ToastCue(scale.id(), to - from, reason);
                server.getPlayerList().getPlayers().forEach(player -> deliver(player, toast));
            }
        }
        QuestService.stateChanged(before, after);
    }

    /** Мета або вибране завдання змінилися без зміни стану: надіслати знімок у найближчий тік. */
    static void markDirty() {
        dirty = true;
    }

    /** Знімок для HUD цього гравця. */
    public static StorySnapshot snapshot(ServerPlayer player) {
        StoryState state = StoryService.getState(player);
        Scales scales = state.scales();
        return new StorySnapshot(state.clock().day(), state.clock().phase(), state.progress().chapter(),
                scales.trustZlata(), scales.respectCity(), scales.patienceHanna(), scales.angerBaron(),
                state.purse().coins(), state.purse().debt(), state.clock().deadlines(), QuestService.goal(player));
    }

    /** Відповідь на JournalAction: дія з журналу, потім нова сторінка. */
    public static void journal(ServerPlayer player, JournalAction action) {
        switch (action.action()) {
            case TRACK -> QuestService.track(player, action.quest());
            case DECLINE -> QuestService.decline(player, action.quest());
            case OPEN -> {
            }
        }
        deliver(player, QuestService.journal(player));
    }

    /**
     * Надсилає пакет, якщо з'єднання його приймає. Тестові гравці без мода (GameTest) наших каналів не мають,
     * і NeoForge кидає виняток на спробу надіслати їм пакет. У FakePlayer клієнта немає зовсім: його з'єднання
     * не має каналу, і сама перевірка каналів падає.
     */
    static void deliver(ServerPlayer player, CustomPacketPayload payload) {
        // Звичайні світи мод не чіпає (TECH_SPEC 2.7): без знімка клієнт не малює HUD і не відкриває журнал.
        if (!inStoryWorld(player) || player instanceof FakePlayer) {
            return;
        }
        if (player.connection != null && player.connection.hasChannel(payload)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static boolean inStoryWorld(ServerPlayer player) {
        return ZoneService.isStoryWorld(player.server.overworld());
    }

    /** Чи має клієнт цього гравця знімок, тобто чи видно HUD і чи відкривається журнал. */
    static boolean shown(ServerPlayer player) {
        return SENT.containsKey(player.getUUID());
    }

    static void send(ServerPlayer player) {
        // Поки світ без позначки, знімок не запам'ятовуємо: після /vg greybox він піде одразу.
        if (!inStoryWorld(player)) {
            return;
        }
        // М9: у звичайному виживанні розділу 1 «про сюжет ніщо не натякає» (сценарій), тож HUD і журналу ще немає.
        if (ChapterOneRules.SURVIVE.equals(StoryService.getState(player).progress().node())) {
            // Історія повернулася на початок (/vg reset): клієнт ще тримає старий знімок, забираємо його.
            if (SENT.remove(player.getUUID()) != null) {
                deliver(player, new StoryHidden());
            }
            return;
        }
        StorySnapshot snapshot = snapshot(player);
        if (!snapshot.equals(SENT.get(player.getUUID()))) {
            SENT.put(player.getUUID(), snapshot);
            deliver(player, snapshot);
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!dirty && server.getTickCount() % TARGET_REFRESH_TICKS != 0) {
            return;
        }
        dirty = false;
        server.getPlayerList().getPlayers().forEach(StorySync::send);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SENT.remove(player.getUUID());
            send(player);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        SENT.clear();
        dirty = false;
        reason = "";
    }
}
