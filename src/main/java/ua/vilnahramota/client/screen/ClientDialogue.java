package ua.vilnahramota.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.network.DialogueChoice;
import ua.vilnahramota.network.DialogueView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Розмова на клієнті: останній вигляд від сервера, історія для клавіші H і відповідь гравця (TECH_SPEC 3.7, 7.3).
 * Клієнт нічого не вирішує: він показує DialogueView і надсилає DialogueChoice (2.6, правило 6).
 */
@EventBusSubscriber(modid = VilnaHramota.MOD_ID, value = Dist.CLIENT)
public final class ClientDialogue {
    /** Скільки тіків чекати на відповідь сервера, перш ніж знову дозволити вибір. */
    private static final int ANSWER_TIMEOUT_TICKS = 40;

    private static DialogueView current;
    private static final List<Line> history = new ArrayList<>();
    private static int waiting;
    private static Portrait portrait = (graphics, npc, x, y, size, partialTick) -> {
    };

    private ClientDialogue() {
    }

    /**
     * Портрет мовця у вікні розмови (TECH_SPEC 7.3: «малюється з моделі NPC»). Його малює код NPC (М4)
     * через setPortrait; поки портрета немає, лишається порожня рамка.
     */
    @FunctionalInterface
    public interface Portrait {
        void render(GuiGraphics graphics, String npc, int x, int y, int size, float partialTick);
    }

    /** Що вже сказали в цій розмові (клавіша H). */
    public record Line(String speakerId, Component speaker, Component text, boolean answer) {
    }

    public static void setPortrait(Portrait value) {
        portrait = Objects.requireNonNull(value);
    }

    static Portrait portrait() {
        return portrait;
    }

    /** Пакет від сервера: новий вузол або кінець розмови. */
    public static void receive(DialogueView view) {
        Minecraft minecraft = Minecraft.getInstance();
        if (view.isClosed()) {
            if (current != null && current.session() == view.session()) {
                current = null;
                history.clear();
                if (minecraft.screen instanceof DialogueScreen) {
                    minecraft.setScreen(null);
                }
            }
            return;
        }
        if (current == null || current.session() != view.session()) {
            history.clear();
        }
        if (!view.text().isEmpty()) {
            history.add(new Line(view.speaker(), speakerLabel(view), Component.translatable(view.text()), false));
        }
        current = view;
        waiting = 0;
        if (minecraft.screen instanceof DialogueScreen screen) {
            screen.show(view);
        } else {
            minecraft.setScreen(new DialogueScreen(view));
        }
    }

    /** Відповідь гравця: номер варіанта у вузлі або DialogueChoice.NEXT. */
    static void answer(int choice) {
        if (current == null || waiting > 0) {
            return;
        }
        if (choice != DialogueChoice.NEXT) {
            current.options().stream().filter(option -> option.index() == choice).findFirst().ifPresent(option ->
                    history.add(new Line("", Component.translatable("dialogue.hero"), Component.translatable(option.text()), true)));
        }
        waiting = ANSWER_TIMEOUT_TICKS;
        PacketDistributor.sendToServer(new DialogueChoice(current.session(), current.node(), choice));
    }

    /** Відповідь надіслано, сервер ще не відповів. */
    static boolean waiting() {
        return waiting > 0;
    }

    static List<Line> history() {
        return Collections.unmodifiableList(history);
    }

    /**
     * Підпис мовця (TECH_SPEC 5.2, 7.3): з грамотою або зі знаті «ЗЛАТА · донька графа», без грамоти лише роль: «ПРАЧКА».
     * Ролі й імена в lang/uk_ua.json за ключами npc.<id>.role і npc.<id>.name (М4).
     */
    static Component speakerLabel(DialogueView view) {
        if (view.speaker().isEmpty()) {
            return Component.empty();
        }
        String role = I18n.get("npc." + view.speaker() + ".role");
        if (!view.speakerNamed()) {
            return Component.literal(role.toUpperCase(Locale.ROOT));
        }
        String name = I18n.get("npc." + view.speaker() + ".name").toUpperCase(Locale.ROOT);
        String lowerRole = role.isEmpty() ? role : role.substring(0, 1).toLowerCase(Locale.ROOT) + role.substring(1);
        return Component.literal(name + " · " + lowerRole);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            current = null;
            history.clear();
            waiting = 0;
            return;
        }
        if (waiting > 0) {
            waiting--;
        }
        // Вікно закрили (Esc → меню паузи → «Повернутися до гри»), а розмова ще йде: відкриваємо знову.
        if (current != null && minecraft.screen == null) {
            minecraft.setScreen(new DialogueScreen(current));
        }
    }

    static DialogueView current() {
        return current;
    }
}
