package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Клієнт → сервер: журнал відкрито, або гравець натиснув «Показати шлях» чи «Відмовитися» (TECH_SPEC 7.4).
 * Сервер відповідає сторінкою JournalPage. У TECH_SPEC 3.7 сторінка журналу приходить «на запит», а пакета запиту
 * в таблиці немає, тому він має окрему назву.
 *
 * @param quest завдання для TRACK і DECLINE; для OPEN порожньо
 */
public record JournalAction(Action action, String quest) implements CustomPacketPayload {
    public enum Action { OPEN, TRACK, DECLINE }

    public static final Type<JournalAction> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "journal_action"));

    public static final StreamCodec<FriendlyByteBuf, JournalAction> STREAM_CODEC = StreamCodec.of((buf, action) -> {
        buf.writeEnum(action.action);
        buf.writeUtf(action.quest);
    }, buf -> new JournalAction(buf.readEnum(Action.class), buf.readUtf()));

    @Override
    public Type<JournalAction> type() {
        return TYPE;
    }
}
