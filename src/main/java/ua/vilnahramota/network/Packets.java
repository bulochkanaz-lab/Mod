package ua.vilnahramota.network;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import ua.vilnahramota.client.screen.ClientDialogue;
import ua.vilnahramota.client.render.ClientScene;
import ua.vilnahramota.server.story.DialogueService;

/**
 * Пакети мода (TECH_SPEC 3.7): реєстрація через RegisterPayloadHandlersEvent → PayloadRegistrar,
 * надсилання через PacketDistributor. Обробники виконуються в головному потоці (типово для PayloadRegistrar).
 */
public final class Packets {
    /** Версія протоколу. Змінюється, коли змінюється формат пакетів. */
    private static final String VERSION = "2";

    private Packets() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        // Лямбда, а не посилання на метод: клієнтський клас завантажується лише на клієнті, коли пакет прийшов.
        registrar.playToClient(DialogueView.TYPE, DialogueView.STREAM_CODEC, (view, context) -> ClientDialogue.receive(view));
        registrar.playToClient(SceneCue.TYPE, SceneCue.STREAM_CODEC, (cue, context) -> ClientScene.receive(cue));
        registrar.playToServer(DialogueChoice.TYPE, DialogueChoice.STREAM_CODEC, (choice, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                DialogueService.receive(player, choice);
            }
        });
    }
}
