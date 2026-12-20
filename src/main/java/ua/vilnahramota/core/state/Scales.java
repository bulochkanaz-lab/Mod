package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Чотири шкали від 0 до 100 (TECH_SPEC 3.2). Межі тримає ScaleRules. */
public record Scales(int trustZlata, int respectCity, int patienceHanna, int angerBaron) {
    /** patienceHanna = -1, поки герой не живе в родині Тимоша (TECH_SPEC 3.2). */
    public static final int NO_PATIENCE = -1;

    /** Стартові значення зі сценарію. Баланс: пізніше винести в balance.json (М2). */
    public static final Scales INITIAL = new Scales(20, 0, NO_PATIENCE, 0);

    public static final Codec<Scales> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(Codec.INT, "trust_zlata", INITIAL.trustZlata).forGetter(Scales::trustZlata),
            StateCodecs.field(Codec.INT, "respect_city", INITIAL.respectCity).forGetter(Scales::respectCity),
            StateCodecs.field(Codec.INT, "patience_hanna", INITIAL.patienceHanna).forGetter(Scales::patienceHanna),
            StateCodecs.field(Codec.INT, "anger_baron", INITIAL.angerBaron).forGetter(Scales::angerBaron)
    ).apply(i, Scales::new));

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
