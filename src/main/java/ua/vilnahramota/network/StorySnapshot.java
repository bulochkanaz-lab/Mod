package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.state.Phase;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Сервер → клієнт: що HUD і журнал показують постійно (TECH_SPEC 3.7, 7.2): день, фаза, шкали, гроші, борг,
 * дедлайни й одна мета. Надсилається під час входу й після змін, не частіше разу на тік.
 * Написи NPC сюди не входять: їх передають дані сутностей (М4).
 *
 * @param patienceHanna -1, поки герой не живе в родині Тимоша (TECH_SPEC 3.2)
 * @param deadlines     дедлайни з Clock: назва → день (для рядка «До суду 2 дні»)
 * @param goal          мета з поточного завдання, якщо воно є
 */
public record StorySnapshot(int day, Phase phase, int chapter, int trustZlata, int respectCity, int patienceHanna,
                            int angerBaron, int coins, int debt, Map<String, Integer> deadlines, Optional<Goal> goal)
        implements CustomPacketPayload {
    public static final Type<StorySnapshot> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "story_snapshot"));

    public static final StreamCodec<FriendlyByteBuf, StorySnapshot> STREAM_CODEC = StreamCodec.of(StorySnapshot::write, StorySnapshot::read);

    public StorySnapshot {
        deadlines = Map.copyOf(deadlines);
    }

    /**
     * Мета на HUD (TECH_SPEC 7.2): «◆ Постав плити на дах баби Докії (2/6)», а під нею напрям і відстань.
     *
     * @param title            ключ назви завдання
     * @param text             ключ тексту цілі
     * @param target           куди йти: якір або NPC; порожньо, якщо місця немає (зібрати речі, зачекати)
     * @param hintAfterSeconds коли запропонувати показати мітку, якщо мета не змінюється (4.3, 7.2)
     * @param halfDay          завершення завдання забирає пів дня: пісочний годинник (3.5)
     */
    public record Goal(String quest, String title, String objective, String text, int done, int needed,
                       Optional<Vec3> target, int hintAfterSeconds, boolean halfDay) {
    }

    @Override
    public Type<StorySnapshot> type() {
        return TYPE;
    }

    private static void write(FriendlyByteBuf buf, StorySnapshot snapshot) {
        buf.writeVarInt(snapshot.day);
        buf.writeEnum(snapshot.phase);
        buf.writeVarInt(snapshot.chapter);
        buf.writeVarInt(snapshot.trustZlata);
        buf.writeVarInt(snapshot.respectCity);
        buf.writeVarInt(snapshot.patienceHanna);
        buf.writeVarInt(snapshot.angerBaron);
        buf.writeVarInt(snapshot.coins);
        buf.writeVarInt(snapshot.debt);
        buf.writeMap(new TreeMap<>(snapshot.deadlines), FriendlyByteBuf::writeUtf, FriendlyByteBuf::writeVarInt);
        buf.writeOptional(snapshot.goal, (out, goal) -> {
            out.writeUtf(goal.quest());
            out.writeUtf(goal.title());
            out.writeUtf(goal.objective());
            out.writeUtf(goal.text());
            out.writeVarInt(goal.done());
            out.writeVarInt(goal.needed());
            out.writeOptional(goal.target(), FriendlyByteBuf::writeVec3);
            out.writeVarInt(goal.hintAfterSeconds());
            out.writeBoolean(goal.halfDay());
        });
    }

    private static StorySnapshot read(FriendlyByteBuf buf) {
        return new StorySnapshot(buf.readVarInt(), buf.readEnum(Phase.class), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readMap(FriendlyByteBuf::readUtf, FriendlyByteBuf::readVarInt),
                buf.readOptional(in -> new Goal(in.readUtf(), in.readUtf(), in.readUtf(), in.readUtf(), in.readVarInt(),
                        in.readVarInt(), in.readOptional(FriendlyByteBuf::readVec3), in.readVarInt(), in.readBoolean())));
    }
}
