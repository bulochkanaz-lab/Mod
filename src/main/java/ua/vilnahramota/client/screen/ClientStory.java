package ua.vilnahramota.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.network.BootChoice;
import ua.vilnahramota.network.BootOffer;
import ua.vilnahramota.network.HeroName;
import ua.vilnahramota.network.JournalAction;
import ua.vilnahramota.network.NamePrompt;
import ua.vilnahramota.network.SleepConfirm;
import ua.vilnahramota.network.SleepForecast;
import ua.vilnahramota.network.WaitPhase;
import ua.vilnahramota.network.JournalPage;
import ua.vilnahramota.network.StoryHidden;
import ua.vilnahramota.network.StorySnapshot;
import ua.vilnahramota.network.ToastCue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Що клієнт знає про історію (TECH_SPEC 3.7): останній StorySnapshot, тости ToastCue і сторінка журналу.
 * Тут лише дані: HUD (7.2) і журнал (7.4) малюють із них і просять сервер через openJournal, track, decline.
 * Клієнт нічого не вирішує (2.6, правило 6).
 */
@EventBusSubscriber(modid = VilnaHramota.MOD_ID, value = Dist.CLIENT)
public final class ClientStory {
    /** Скільки тіків видно тост про зміну шкали (TECH_SPEC 7.2: 3 секунди). */
    public static final int TOAST_TICKS = 60;

    private static StorySnapshot snapshot;
    private static JournalPage journal;
    private static final List<Toast> toasts = new ArrayList<>();
    private static int journalVersion;

    private ClientStory() {
    }

    /**
     * Тост на екрані.
     *
     * @param age скільки тіків він уже видно; лишилося TOAST_TICKS - age
     */
    public record Toast(ToastCue cue, int age) {
    }

    public static void receive(StorySnapshot value) {
        snapshot = value;
    }

    /** Історія почалася спочатку: сюжету ще не видно, тож забути все, що про нього знали. */
    public static void receive(StoryHidden hidden) {
        snapshot = null;
        journal = null;
        toasts.clear();
    }

    public static void receive(ToastCue value) {
        toasts.add(new Toast(value, 0));
    }

    public static void receive(JournalPage value) {
        journal = value;
        journalVersion++;
    }

    /** Останній знімок від сервера; порожньо до першого. */
    public static Optional<StorySnapshot> snapshot() {
        return Optional.ofNullable(snapshot);
    }

    /** Тости, які ще видно, від найстаршого. */
    public static List<Toast> toasts() {
        return Collections.unmodifiableList(toasts);
    }

    /** Остання сторінка журналу; порожньо, доки журнал не відкривали. */
    public static Optional<JournalPage> journal() {
        return Optional.ofNullable(journal);
    }

    /** Зростає з кожною новою сторінкою: екрану журналу є з чим порівняти, щоб оновитися. */
    public static int journalVersion() {
        return journalVersion;
    }

    /** Журнал відкрито: попросити свіжу сторінку. */
    public static void openJournal() {
        send(new JournalAction(JournalAction.Action.OPEN, ""));
    }

    /** «Показати шлях»: мета цього завдання стане метою на HUD. */
    public static void track(String quest) {
        send(new JournalAction(JournalAction.Action.TRACK, quest));
    }

    /** «Відмовитися» від завдання з can_decline. */
    public static void decline(String quest) {
        send(new JournalAction(JournalAction.Action.DECLINE, quest));
    }

    /** М8: прогноз перед сном прийшов, бо гравець натиснув на ліжко. */
    public static void receive(SleepForecast forecast) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null) {
            mc.setScreen(new SleepScreen(forecast));
        }
    }

    /** Лягти спати після прогнозу. acceptDanger: гравець підтвердив небезпечні рядки. */
    public static void sleep(boolean acceptDanger) {
        send(new SleepConfirm(acceptDanger));
    }

    /** М9: герой здався й може сховати в чоботі один предмет. */
    public static void receive(BootOffer offer) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.setScreen(new BootScreen());
        }
    }

    /** М9: писар питає ім'я. */
    public static void receive(NamePrompt prompt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.setScreen(new NameScreen());
        }
    }

    /** Що сховати в чоботі: слот інвентарю або -1. */
    public static void boot(int slot) {
        send(new BootChoice(slot));
    }

    /** Ім'я для писаря; порожнє теж можна. */
    public static void heroName(String name) {
        send(new HeroName(name));
    }

    /** «Зачекати» (TECH_SPEC 3.5): ранок стає вечором, вечір — ніччю. Кнопку може мати й журнал. */
    public static void waitPhase() {
        send(new WaitPhase());
    }

    private static void send(CustomPacketPayload payload) {
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(payload);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null) {
            snapshot = null;
            journal = null;
            toasts.clear();
            return;
        }
        if (Minecraft.getInstance().isPaused()) {
            return;
        }
        toasts.replaceAll(toast -> new Toast(toast.cue(), toast.age() + 1));
        toasts.removeIf(toast -> toast.age() >= TOAST_TICKS);
    }
}
