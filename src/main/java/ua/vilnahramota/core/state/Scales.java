package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ua.vilnahramota.core.content.Balance;

/** Чотири шкали від 0 до 100 (TECH_SPEC 3.2). Межі тримає ScaleRules. */
public record Scales(int trustZlata, int respectCity, int patienceHanna, int angerBaron) {
    /** patienceHanna = -1, поки герой не живе в родині Тимоша (TECH_SPEC 3.2). */
    public static final int NO_PATIENCE = -1;

    public static final Codec<Scales> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.lazyField(Codec.INT, "trust_zlata", () -> initial().trustZlata).forGetter(Scales::trustZlata),
            StateCodecs.lazyField(Codec.INT, "respect_city", () -> initial().respectCity).forGetter(Scales::respectCity),
            StateCodecs.field(Codec.INT, "patience_hanna", NO_PATIENCE).forGetter(Scales::patienceHanna),
            StateCodecs.lazyField(Codec.INT, "anger_baron", () -> initial().angerBaron).forGetter(Scales::angerBaron)
    ).apply(i, Scales::new));

    /** Стартові значення зі сценарію, з balance.json (розділ "start"). */
    public static Scales initial() {
        Balance.Start start = Balance.current().start();
        return new Scales(start.trustZlata(), start.respectCity(), NO_PATIENCE, start.angerBaron());
    }

    public int get(Scale scale) {
        return switch (scale) {
            case TRUST_ZLATA -> trustZlata;
            case RESPECT_CITY -> respectCity;
            case PATIENCE_HANNA -> patienceHanna;
            case ANGER_BARON -> angerBaron;
        };
    }

    /** Нове значення без перевірок. Через StoryEvent шкали змінюються лише з ScaleRules. */
    public Scales with(Scale scale, int value) {
        return switch (scale) {
            case TRUST_ZLATA -> new Scales(value, respectCity, patienceHanna, angerBaron);
            case RESPECT_CITY -> new Scales(trustZlata, value, patienceHanna, angerBaron);
            case PATIENCE_HANNA -> new Scales(trustZlata, respectCity, value, angerBaron);
            case ANGER_BARON -> new Scales(trustZlata, respectCity, patienceHanna, value);
        };
    }
}
