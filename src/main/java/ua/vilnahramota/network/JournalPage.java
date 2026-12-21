package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

import java.util.List;

/**
 * Сервер → клієнт: сторінка журналу на запит (TECH_SPEC 3.7, 7.4). Поки це вкладка «Завдання»:
 * поточні, виконані й відкладені завдання з цілями. Шкали для вкладки «Люди» вже є в StorySnapshot.
 */
public record JournalPage(List<QuestEntry> quests) implements CustomPacketPayload {
    public static final Type<JournalPage> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "journal_page"));

    public JournalPage {
        quests = List.copyOf(quests);
    }

    /**
     * Ціль завдання в журналі.
     *
     * @param available її вже можна виконувати (усі цілі з after виконано)
     */
    public record ObjectiveEntry(String id, String text, int done, int needed, boolean available) {
        static final StreamCodec<FriendlyByteBuf, ObjectiveEntry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ObjectiveEntry::id,
                ByteBufCodecs.STRING_UTF8, ObjectiveEntry::text,
                ByteBufCodecs.VAR_INT, ObjectiveEntry::done,
                ByteBufCodecs.VAR_INT, ObjectiveEntry::needed,
                ByteBufCodecs.BOOL, ObjectiveEntry::available,
                ObjectiveEntry::new);
    }

    /**
     * Завдання в журналі.
     *
     * @param title      ключ назви
     * @param status     active, done або declined (QuestState)
     * @param tracked    його мета зараз на HUD («Показати шлях»)
     * @param canDecline можна відмовитися (can_decline)
     * @param halfDay    завершення забирає пів дня: пісочний годинник (TECH_SPEC 3.5)
     */
    public record QuestEntry(String id, String title, int chapter, String status, boolean tracked, boolean canDecline,
                             List<ObjectiveEntry> objectives, boolean halfDay) {
        public QuestEntry {
            objectives = List.copyOf(objectives);
        }

        static final StreamCodec<FriendlyByteBuf, QuestEntry> STREAM_CODEC = StreamCodec.of((buf, entry) -> {
            buf.writeUtf(entry.id);
            buf.writeUtf(entry.title);
            buf.writeVarInt(entry.chapter);
            buf.writeUtf(entry.status);
            buf.writeBoolean(entry.tracked);
            buf.writeBoolean(entry.canDecline);
            buf.writeCollection(entry.objectives, ObjectiveEntry.STREAM_CODEC);
            buf.writeBoolean(entry.halfDay);
        }, buf -> new QuestEntry(buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readUtf(), buf.readBoolean(),
                buf.readBoolean(), buf.readList(ObjectiveEntry.STREAM_CODEC), buf.readBoolean()));
    }

    public static final StreamCodec<FriendlyByteBuf, JournalPage> STREAM_CODEC = StreamCodec.of(
            (buf, page) -> buf.writeCollection(page.quests, QuestEntry.STREAM_CODEC),
            buf -> new JournalPage(buf.readList(QuestEntry.STREAM_CODEC)));

    @Override
    public Type<JournalPage> type() {
        return TYPE;
    }
}
