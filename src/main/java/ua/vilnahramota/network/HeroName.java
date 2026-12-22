package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Клієнт → сервер: ім'я, яке гравець назвав писареві (TECH_SPEC 3.4, c1.auction). У книзі все одно «Ніхто»,
 * а це ім'я повертається у фіналі. Порожнє теж приймається: тоді береться нік.
 *
 * @param name що ввів гравець, не довше MAX_LENGTH
 */
public record HeroName(String name) implements CustomPacketPayload {
    public static final int MAX_LENGTH = 32;
    public static final Type<HeroName> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "hero_name"));

    public static final StreamCodec<FriendlyByteBuf, HeroName> STREAM_CODEC = StreamCodec.of(
            (buf, value) -> buf.writeUtf(value.name, MAX_LENGTH),
            buf -> new HeroName(buf.readUtf(MAX_LENGTH)));

    @Override
    public Type<HeroName> type() {
        return TYPE;
    }
}
