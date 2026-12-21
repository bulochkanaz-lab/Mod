package ua.vilnahramota.client.hud;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.client.render.ClientScene;
import ua.vilnahramota.client.render.QuestRenderer;
import ua.vilnahramota.client.screen.ClientStory;
import ua.vilnahramota.client.screen.JournalScreen;
import ua.vilnahramota.network.StorySnapshot;
import ua.vilnahramota.network.StorySnapshot.Goal;

import java.util.Locale;
import java.util.Map;

import static net.minecraft.network.chat.Component.translatable;

@EventBusSubscriber(modid = VilnaHramota.MOD_ID, value = Dist.CLIENT)
public final class QuestHud {
    public static final KeyMapping JOURNAL = new KeyMapping("key.vilna_hramota.journal", GLFW.GLFW_KEY_J, "key.categories.vilna_hramota");
    private static final int GOLD = 0xffffd487, PAPER = 0xfffff5dc, BACK = 0xcf201c1a;
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    private static Goal previous;
    private static int idle;
    private static String requested = "";

    private QuestHud() {}

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(JOURNAL);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "objective"),
                (gui, delta) -> render(gui));
    }

    /** Явний запит у журналі діє для вибраного завдання, не змінюючи налаштувань. */
    public static void requestPath(String quest) {
        requested = quest;
        ClientStory.track(quest);
    }

    public static void requestPathOff() {
        requested = "";
    }

    public static boolean showPath(Goal goal) {
        return goal.quest().equals(requested) || QuestHints.MODE.get() == QuestHints.Mode.PATH;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            previous = null;
            requested = "";
            return;
        }
        while (JOURNAL.consumeClick()) {
            if (mc.screen == null && !ClientScene.active() && ClientStory.snapshot().isPresent()) {
                mc.setScreen(new JournalScreen());
            }
        }
        if (mc.isPaused() || mc.screen != null || ClientScene.active()) return;
        var goal = ClientStory.snapshot().flatMap(StorySnapshot::goal).orElse(null);
        if (previous != null && previous.quest().equals(requested)
                && (goal == null || !previous.quest().equals(goal.quest()))) requested = "";
        if (goal == null || previous == null || !goal.quest().equals(previous.quest())
                || !goal.objective().equals(previous.objective()) || goal.done() != previous.done()) idle = 0;
        previous = goal;
        if (goal != null && goal.hintAfterSeconds() > 0 && !showPath(goal)
                && QuestHints.MODE.get() != QuestHints.Mode.OFF && QuestRenderer.destination(goal).isPresent()
                && ++idle == goal.hintAfterSeconds() * 20) {
            mc.player.displayClientMessage(translatable("vg.hud.offer", JOURNAL.getTranslatedKeyMessage()), true);
        }
    }

    public static Component objective(String key, int done, int needed) {
        return needed > 1 ? translatable("vg.hud.progress", translatable(key), done, needed) : translatable(key);
    }

    private static void render(GuiGraphics gui) {
        var mc = Minecraft.getInstance();
        var state = ClientStory.snapshot().orElse(null);
        if (state == null || mc.player == null || mc.options.hideGui || ClientScene.active()
                || mc.screen instanceof JournalScreen || mc.getDebugOverlay().showDebugScreen()) return;
        var font = mc.font;
        var day = translatable("vg.hud.day", state.day());
        var phase = translatable("vg.hud.phase." + state.phase().name().toLowerCase(Locale.ROOT));
        var deadline = deadline(state);
        int w = Math.max(font.width(day), Math.max(font.width(phase), font.width(deadline)));
        int right = gui.guiWidth() - 12;
        int shift = mc.getToasts().getToast(RecipeToast.class, Toast.NO_TOKEN) == null ? 0 : 32;
        int clockBottom = shift + (deadline.getString().isEmpty() ? 37 : 49);
        gui.fill(right - w - 5, shift + 6, right + 5, clockBottom, BACK);
        gui.fill(right + 4, shift + 6, right + 6, clockBottom, GOLD);
        gui.drawString(font, day, right - font.width(day), shift + 12, GOLD);
        gui.drawString(font, phase, right - font.width(phase), shift + 24, PAPER);
        gui.drawString(font, deadline, right - font.width(deadline), shift + 36, 0xffffb495);

        state.goal().ifPresent(goal -> {
            Component text = objective(goal.text(), goal.done(), goal.needed());
            if (goal.halfDay()) {
                // Пісочний годинник ще до початку дії на пів дня (TECH_SPEC 3.5).
                text = text.copy().append("  ").append(translatable("vg.halfday"));
            }
            int limit = Math.max(70, right - Math.max(w, shift > 0 ? 156 : 0) - 47);
            var lines = font.split(text, limit);
            var destination = QuestRenderer.destination(goal)
                    .filter(pos -> mc.level.dimension() == Level.OVERWORLD && (QuestHints.MODE.get() != QuestHints.Mode.OFF || showPath(goal)));
            var hints = destination.map(pos -> {
                var line = direction(pos).copy();
                QuestRenderer.action(goal, pos).ifPresent(action -> line.append("  ·  ").append(action));
                return font.split(line, limit);
            }).orElseGet(java.util.List::of);
            int width = Math.max(hints.stream().mapToInt(font::width).max().orElse(0),
                    lines.stream().mapToInt(font::width).max().orElse(0));
            int bottom = 13 + 12 * (lines.size() + hints.size());
            gui.fill(6, 6, 31 + width, bottom, BACK);
            gui.fill(6, 6, 8, bottom, GOLD);
            gui.drawString(font, "◆", 12, 12, GOLD);
            int y = 12;
            for (var line : lines) {
                gui.drawString(font, line, 25, y, PAPER);
                y += 12;
            }
            for (var hint : hints) {
                gui.drawString(font, hint, 25, y, GOLD);
                y += 12;
            }
        });

        int y = clockBottom + 14;
        for (var toast : ClientStory.toasts()) {
            var cue = toast.cue();
            var label = translatable(cue.delta() > 0 ? "vg.hud.up" : "vg.hud.down", translatable("vg.scale." + cue.scale()));
            var reason = cue.reason().isBlank() ? Component.empty() : translatable(cue.reason());
            int left = right - Math.max(font.width(label), font.width(reason));
            int bottom = y + (cue.reason().isBlank() ? 14 : 26);
            gui.fill(left - 5, y - 5, right + 5, bottom, BACK);
            gui.drawString(font, label, left, y, cue.delta() > 0 ? 0xffa7efbc : 0xffffad9a);
            gui.drawString(font, reason, left, y + 12, PAPER);
            y = bottom + 9;
        }
    }

    private static Component direction(Vec3 pos) {
        var player = Minecraft.getInstance().player;
        var diff = pos.subtract(player.position());
        double yaw = Math.toDegrees(Math.atan2(-diff.x, diff.z)) - player.getYRot();
        if (diff.length() < 1) return translatable("vg.hud.here");
        return translatable("vg.hud.distance", ARROWS[Math.floorMod(Math.round(yaw / 45), 8)], Math.round(diff.length()));
    }

    private static Component deadline(StorySnapshot state) {
        return state.deadlines().entrySet().stream().filter(e -> e.getValue() >= state.day())
                .min(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .map(entry -> {
                    int days = entry.getValue() - state.day();
                    var key = "vg.deadline." + entry.getKey();
                    var name = translatable(I18n.exists(key) ? key : "vg.deadline.generic");
                    String form = days % 100 >= 11 && days % 100 <= 14 ? "many"
                            : days % 10 == 1 ? "one" : days % 10 >= 2 && days % 10 <= 4 ? "few" : "many";
                    return translatable("vg.deadline." + (days == 0 ? "today" : form), name, days);
                }).orElse(Component.empty());
    }
}
