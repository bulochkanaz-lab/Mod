package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

import java.util.List;

/**
 * Сервер → клієнт: що показати у вікні розмови (TECH_SPEC 3.7, 7.3): мовець, репліка, варіанти відповіді.
 * Тексти передаються ключами з lang/uk_ua.json, перекладає їх клієнт (2.6, правило 4).
 * Порожній node означає, що розмову закінчено і вікно треба закрити.
 *
 * @param session      номер розмови; клієнт повертає його в DialogueChoice
 * @param dialogue     id діалогу
 * @param node         поточний вузол
 * @param speaker      id NPC, що говорить, або порожньо
 * @param speakerNamed показувати ім'я мовця, а не лише роль (TECH_SPEC 5.2)
 * @param text         ключ репліки, порожньо для вузла лише з варіантами
 * @param options      видимі варіанти відповіді
 * @param end          остання репліка: «далі» закриває розмову
 * @param major        головний вибір: рамка «Це не можна буде змінити»
 */
public record DialogueView(int session, String dialogue, String node, String speaker, boolean speakerNamed,
                           String text, List<Option> options, boolean end, boolean major) implements CustomPacketPayload {
    public static final Type<DialogueView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "dialogue_view"));

    public static final StreamCodec<FriendlyByteBuf, DialogueView> STREAM_CODEC = StreamCodec.of(DialogueView::write, DialogueView::read);

    public DialogueView {
        options = List.copyOf(options);
    }

    /**
     * Варіант відповіді.
     *
     * @param index   номер варіанта у вузлі (від 0); саме його клієнт повертає в DialogueChoice
     * @param text    ключ тексту варіанта
     * @param halfDay варіант забирає пів дня: пісочний годинник ще до вибору (TECH_SPEC 3.5)
     */
    public record Option(int index, String text, boolean halfDay) {
        static final StreamCodec<FriendlyByteBuf, Option> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Option::index,
                ByteBufCodecs.STRING_UTF8, Option::text,
                ByteBufCodecs.BOOL, Option::halfDay,
                Option::new);
    }

    /** Розмову закінчено: вікно закривається. */
    public static DialogueView closed(int session) {
        return new DialogueView(session, "", "", "", false, "", List.of(), true, false);
    }

    public boolean isClosed() {
        return node.isEmpty();
    }

    @Override
    public Type<DialogueView> type() {
        return TYPE;
    }

    private static void write(FriendlyByteBuf buf, DialogueView view) {
        buf.writeVarInt(view.session);
        buf.writeUtf(view.dialogue);
        buf.writeUtf(view.node);
        buf.writeUtf(view.speaker);
        buf.writeBoolean(view.speakerNamed);
        buf.writeUtf(view.text);
        buf.writeCollection(view.options, Option.STREAM_CODEC);
        buf.writeBoolean(view.end);
        buf.writeBoolean(view.major);
    }

    private static DialogueView read(FriendlyByteBuf buf) {
        return new DialogueView(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readBoolean(),
                buf.readUtf(), buf.readList(Option.STREAM_CODEC), buf.readBoolean(), buf.readBoolean());
    }
}
