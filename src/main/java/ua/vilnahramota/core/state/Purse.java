package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Гроші й борг героя (TECH_SPEC 3.2, 6.2). */
public record Purse(int coins, int debt) {
    public static final Purse INITIAL = new Purse(0, 0);

    public static final Codec<Purse> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(Codec.INT, "coins", INITIAL.coins).forGetter(Purse::coins),
            StateCodecs.field(Codec.INT, "debt", INITIAL.debt).forGetter(Purse::debt)
    ).apply(i, Purse::new));

    public Purse withCoins(int value) {
        return new Purse(value, debt);
    }

    public Purse withDebt(int value) {
        return new Purse(coins, value);
    }
}
