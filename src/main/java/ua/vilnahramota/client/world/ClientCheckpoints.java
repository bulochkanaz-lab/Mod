package ua.vilnahramota.client.world;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.server.story.Checkpoints;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Повернення до точки (TECH_SPEC 3.6): вийти зі світу → дочекатися зупинки внутрішнього сервера → підмінити теку →
 * відкрити світ через createWorldOpenFlows(). Працює лише в одиночній грі, як і весь мод.
 * Точки створює сервер (Checkpoints), а клієнт у одиночній грі читає їхню теку напряму.
 */
public final class ClientCheckpoints {
    private ClientCheckpoints() {
    }

    /** Тека світу, поки внутрішній сервер працює. Порожньо поза одиночною грою. */
    public static Optional<Path> world() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        return server == null ? Optional.empty() : Optional.of(Checkpoints.worldDir(server));
    }

    /** Точки цього світу в порядку видів. */
    public static List<Checkpoints.Info> list() {
        return world().map(Checkpoints::list).orElse(List.of());
    }

    /**
     * Повертає світ до точки. Кличе журнал, коли гравець підтвердив повернення.
     * Якщо підмінити теку не вдалося, світ лишається таким, яким був, і знову відкривається з повідомленням.
     */
    public static void restore(Checkpoints.Kind kind) {
        Minecraft mc = Minecraft.getInstance();
        Optional<Path> found = world();
        if (found.isEmpty() || mc.level == null) {
            return;
        }
        Path world = found.get();
        String levelId = world.getFileName().toString();
        // Як «Зберегти й вийти»: disconnect чекає, доки внутрішній сервер збереже світ і звільнить теку.
        mc.level.disconnect();
        mc.disconnect(new GenericMessageScreen(Component.translatable("vg.points.returning")));
        try {
            Checkpoints.restore(world, kind);
            VilnaHramota.LOGGER.info("World {} returned to checkpoint {}", levelId, kind.id);
        } catch (IOException | RuntimeException e) {
            VilnaHramota.LOGGER.error("Return of {} to checkpoint {} failed, the world is kept as it was", levelId, kind.id, e);
            SystemToast.add(mc.getToasts(), SystemToast.SystemToastId.WORLD_ACCESS_FAILURE,
                    Component.translatable("vg.points.failed.title"), Component.translatable("vg.points.failed"));
        }
        mc.createWorldOpenFlows().openWorld(levelId, () -> mc.setScreen(new TitleScreen()));
    }
}
