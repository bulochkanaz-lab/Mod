package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Що герой дізнався й коли (TECH_SPEC 3.2, приклад 3.3). */
public record Fact(String id, int day) {
    public static final Codec<Fact> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(Fact::id),
            Codec.INT.fieldOf("day").forGetter(Fact::day)
    ).apply(i, Fact::new));
}
