package ua.vilnahramota.server.story;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Dialogue;
import ua.vilnahramota.core.content.DialogueSession;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.network.DialogueChoice;
import ua.vilnahramota.network.DialogueView;
import ua.vilnahramota.server.content.ContentLoader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Розмови гравців (TECH_SPEC 4.2, 7.3). Рішення приймає сервер, клієнт лише показує вікно й надсилає вибір (2.6, правило 6).
 *
 * На кожен вузол сервер шле DialogueView. Гравець відповідає DialogueChoice. Сервер перевіряє, що сесія відкрита,
 * вузол поточний, а варіант є й видимий (3.7); виконує ефекти через StoryService і шле наступний вузол.
 * Сесія живе в пам'яті: після виходу з гри розмову починає заново той, хто її запустив (сцена з safe_point, Б25).
 */
public final class DialogueService {
    private static final Map<UUID, Open> OPEN = new HashMap<>();
    private static int lastSession;

    private DialogueService() {
    }

    private record Open(int session, DialogueSession walk) {
    }

    /** Починає розмову з контенту за id. false, якщо такого діалогу немає. */
    public static boolean start(ServerPlayer player, String dialogueId) {
        Dialogue dialogue = ContentLoader.current().dialogues().get(dialogueId);
        if (dialogue == null) {
            VilnaHramota.LOGGER.warn("Dialogue {} is not loaded", dialogueId);
            return false;
        }
        return start(player, dialogue);
    }

    /** Починає розмову. Попередня розмова цього гравця, якщо вона ще йде, зупиняється. */
    public static boolean start(ServerPlayer player, Dialogue dialogue) {
        return open(player, dialogue, dialogue.start(), true);
    }

    public static boolean resume(ServerPlayer player, String id, String node) {
        var dialogue = ContentLoader.current().dialogues().get(id);
        return dialogue != null && open(player, dialogue, node, false);
    }

    private static boolean open(ServerPlayer player, Dialogue dialogue, String node, boolean fresh) {
        if (!dialogue.nodes().containsKey(node)) {
            VilnaHramota.LOGGER.error("Dialogue {} has no node {}", dialogue.id(), node);
            return false;
        }
        Open previous = OPEN.remove(player.getUUID());
        if (previous != null) {
            NeoForge.EVENT_BUS.post(new DialogueEvent.Closed(player, previous.walk().dialogue().id(), false));
        }
        Open open = new Open(++lastSession, new DialogueSession(dialogue, node));
        OPEN.put(player.getUUID(), open);
        if (fresh) StoryService.applyEffects(player, open.walk().start());
        show(player, open);
        return true;
    }

    /** Відповідь гравця. Неправильний пакет ігнорується й пишеться в лог (TECH_SPEC 3.7). */
    public static void receive(ServerPlayer player, DialogueChoice choice) {
        Open open = OPEN.get(player.getUUID());
        if (open == null || open.session() != choice.session() || !open.walk().nodeId().equals(choice.node())) {
            VilnaHramota.LOGGER.warn("Ignored dialogue answer from {}: {} (open: {})", player.getGameProfile().getName(), choice,
                    open == null ? "none" : open.session() + "/" + open.walk().nodeId());
            return;
        }
        DialogueSession.Step step = choice.choice() == DialogueChoice.NEXT
                ? open.walk().next()
                : open.walk().choose(choice.choice(), StoryService.context(player));
        if (!step.accepted()) {
            VilnaHramota.LOGGER.warn("Ignored dialogue answer from {}: {}", player.getGameProfile().getName(), step.problem());
            return;
        }
        StoryService.applyEffects(player, step.effects());
        if (step.closed()) {
            finish(player, open, true);
        } else {
            show(player, open);
        }
    }

    /** Чи йде зараз розмова в цього гравця. */
    public static boolean isOpen(ServerPlayer player) {
        return OPEN.containsKey(player.getUUID());
    }

    /** Поточний вузол розмови гравця. */
    public static Optional<String> currentNode(ServerPlayer player) {
        return Optional.ofNullable(OPEN.get(player.getUUID())).map(open -> open.walk().nodeId());
    }

    /** Номер поточної сесії: його повертає клієнт у DialogueChoice. */
    public static Optional<Integer> currentSession(ServerPlayer player) {
        return Optional.ofNullable(OPEN.get(player.getUUID())).map(Open::session);
    }

    /** Зупиняє розмову без ефектів і закриває вікно, наприклад коли сцену перервано. */
    public static void stop(ServerPlayer player) {
        Open open = OPEN.get(player.getUUID());
        if (open != null) {
            finish(player, open, false);
        }
    }

    private static void show(ServerPlayer player, Open open) {
        Optional<Dialogue.Node> current = open.walk().node();
        if (current.isEmpty()) {
            VilnaHramota.LOGGER.error("Dialogue {} lost node {}", open.walk().dialogue().id(), open.walk().nodeId());
            finish(player, open, false);
            return;
        }
        Dialogue.Node node = current.get();
        List<DialogueView.Option> options = new ArrayList<>();
        for (int index : open.walk().visibleChoices(StoryService.context(player))) {
            Dialogue.Choice choice = node.choices().get(index);
            options.add(new DialogueView.Option(index, choice.text(),
                    CalendarRules.halfDay(choice.effects(), ContentLoader.current())));
        }
        if (!node.choices().isEmpty() && options.isEmpty()) {
            // Усі варіанти сховані умовами: інакше гравець застряг би у вікні.
            VilnaHramota.LOGGER.error("Dialogue {}, node {}: every choice is hidden, closing", open.walk().dialogue().id(),
                    open.walk().nodeId());
            finish(player, open, false);
            return;
        }
        String speaker = node.speaker().orElse("");
        boolean named = !speaker.isEmpty() && StoryService.getState(player).npc(speaker).named();
        DialogueEvent.Line line = NeoForge.EVENT_BUS.post(
                new DialogueEvent.Line(player, open.walk().dialogue().id(), open.walk().nodeId(), node, named));
        PacketDistributor.sendToPlayer(player, new DialogueView(open.session(), open.walk().dialogue().id(),
                open.walk().nodeId(), speaker, line.speakerNamed(), node.text().orElse(""), options, node.end(), node.major()));
    }

    private static void finish(ServerPlayer player, Open open, boolean finished) {
        OPEN.remove(player.getUUID(), open);
        PacketDistributor.sendToPlayer(player, DialogueView.closed(open.session()));
        NeoForge.EVENT_BUS.post(new DialogueEvent.Closed(player, open.walk().dialogue().id(), finished));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Open open = OPEN.remove(player.getUUID());
            if (open != null) {
                NeoForge.EVENT_BUS.post(new DialogueEvent.Closed(player, open.walk().dialogue().id(), false));
            }
        }
    }

    @SubscribeEvent
    public static void serverStopping(ServerStoppingEvent event) {
        OPEN.clear();
    }
}
