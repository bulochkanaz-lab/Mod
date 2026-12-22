package ua.vilnahramota.network;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import ua.vilnahramota.client.screen.ClientDialogue;
import ua.vilnahramota.client.render.ClientScene;
import ua.vilnahramota.client.screen.ClientStory;
import ua.vilnahramota.server.story.ChapterOne;
import ua.vilnahramota.server.story.DialogueService;
import ua.vilnahramota.server.story.StoryClock;
import ua.vilnahramota.server.story.StorySync;

/**
 * Пакети мода (TECH_SPEC 3.7): реєстрація через RegisterPayloadHandlersEvent → PayloadRegistrar,
 * надсилання через PacketDistributor. Обробники виконуються в головному потоці (типово для PayloadRegistrar).
 */
public final class Packets {
    /** Версія протоколу. Змінюється, коли змінюється формат пакетів. */
    private static final String VERSION = "5";

    private Packets() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        // Лямбда, а не посилання на метод: клієнтський клас завантажується лише на клієнті, коли пакет прийшов.
        registrar.playToClient(DialogueView.TYPE, DialogueView.STREAM_CODEC, (view, context) -> ClientDialogue.receive(view));
        registrar.playToClient(SceneCue.TYPE, SceneCue.STREAM_CODEC, (cue, context) -> ClientScene.receive(cue));
        // М7: HUD, тости й журнал.
        registrar.playToClient(StorySnapshot.TYPE, StorySnapshot.STREAM_CODEC, (snapshot, context) -> ClientStory.receive(snapshot));
        registrar.playToClient(ToastCue.TYPE, ToastCue.STREAM_CODEC, (toast, context) -> ClientStory.receive(toast));
        registrar.playToClient(JournalPage.TYPE, JournalPage.STREAM_CODEC, (page, context) -> ClientStory.receive(page));
        registrar.playToServer(JournalAction.TYPE, JournalAction.STREAM_CODEC, (action, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                StorySync.journal(player, action);
            }
        });
        registrar.playToServer(DialogueChoice.TYPE, DialogueChoice.STREAM_CODEC, (choice, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                DialogueService.receive(player, choice);
            }
        });
        // М8: прогноз перед сном, сон і «Зачекати».
        registrar.playToClient(SleepForecast.TYPE, SleepForecast.STREAM_CODEC, (forecast, context) -> ClientStory.receive(forecast));
        registrar.playToServer(SleepConfirm.TYPE, SleepConfirm.STREAM_CODEC, (confirm, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                StoryClock.sleep(player, confirm.acceptDanger());
            }
        });
        registrar.playToServer(WaitPhase.TYPE, WaitPhase.STREAM_CODEC, (wait, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                StoryClock.waitPhase(player);
            }
        });
        // М9: у виживанні сюжету не видно; чобіт і ім'я для писаря в розділі 1.
        registrar.playToClient(StoryHidden.TYPE, StoryHidden.STREAM_CODEC, (hidden, context) -> ClientStory.receive(hidden));
        registrar.playToClient(BootOffer.TYPE, BootOffer.STREAM_CODEC, (offer, context) -> ClientStory.receive(offer));
        registrar.playToServer(BootChoice.TYPE, BootChoice.STREAM_CODEC, (choice, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                ChapterOne.boot(player, choice.slot());
            }
        });
        registrar.playToClient(NamePrompt.TYPE, NamePrompt.STREAM_CODEC, (prompt, context) -> ClientStory.receive(prompt));
        registrar.playToServer(HeroName.TYPE, HeroName.STREAM_CODEC, (name, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                ChapterOne.name(player, name.name());
            }
        });
    }
}
