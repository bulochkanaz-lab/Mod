package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Свобода, грамота й адреса (TECH_SPEC 3.2, 6.2).
 * daysWithout рахує ранки без адреси, включно із сьогоднішнім.
 */
public record Housing(Address address, boolean free, boolean charter,
                      int daysWithout, int fines, boolean jokeUsed) {
    public static final Housing INITIAL = new Housing(Address.NONE, false, false, 0, 0, false);

    public static final Codec<Housing> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(StateCodecs.enumCodec(Address.class), "address", INITIAL.address).forGetter(Housing::address),
            StateCodecs.field(Codec.BOOL, "free", INITIAL.free).forGetter(Housing::free),
            StateCodecs.field(Codec.BOOL, "charter", INITIAL.charter).forGetter(Housing::charter),
            StateCodecs.field(Codec.INT, "days_without", INITIAL.daysWithout).forGetter(Housing::daysWithout),
            StateCodecs.field(Codec.INT, "fines", INITIAL.fines).forGetter(Housing::fines),
            StateCodecs.field(Codec.BOOL, "joke_used", INITIAL.jokeUsed).forGetter(Housing::jokeUsed)
    ).apply(i, Housing::new));

    public Housing withAddress(Address value, int newDaysWithout) {
        return new Housing(value, free, charter, newDaysWithout, fines, jokeUsed);
    }

    public Housing withDaysWithout(int value) {
        return new Housing(address, free, charter, value, fines, jokeUsed);
    }

    public Housing withFines(int value) {
        return new Housing(address, free, charter, daysWithout, value, jokeUsed);
    }

    /** Грамота «Ніхто, вільний» робить героя вільним (сценарій, розділ 4). */
    public Housing withCharter() {
        return new Housing(address, true, true, daysWithout, fines, jokeUsed);
    }
}
