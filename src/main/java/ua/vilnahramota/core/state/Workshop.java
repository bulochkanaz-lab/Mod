package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Set;

/** Паперова майстерня (TECH_SPEC 3.2, 6.9). stage: 0, поки майстерні немає, далі 1–3. */
public record Workshop(int stage, int paper, int books, Set<String> workers,
                       Set<String> everHired, Building building, boolean recipeSold) {
    public static final Workshop INITIAL = new Workshop(0, 0, 0, Set.of(), Set.of(), Building.NONE, false);

    public static final Codec<Workshop> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(Codec.INT, "stage", INITIAL.stage).forGetter(Workshop::stage),
            StateCodecs.field(Codec.INT, "paper", INITIAL.paper).forGetter(Workshop::paper),
            StateCodecs.field(Codec.INT, "books", INITIAL.books).forGetter(Workshop::books),
            StateCodecs.field(StateCodecs.STRING_SET, "workers", Set.of()).forGetter(Workshop::workers),
            StateCodecs.field(StateCodecs.STRING_SET, "ever_hired", Set.of()).forGetter(Workshop::everHired),
            StateCodecs.field(StateCodecs.enumCodec(Building.class), "building", INITIAL.building).forGetter(Workshop::building),
            StateCodecs.field(Codec.BOOL, "recipe_sold", INITIAL.recipeSold).forGetter(Workshop::recipeSold)
    ).apply(i, Workshop::new));

    public Workshop {
        workers = StateCodecs.stringSet(workers);
        everHired = StateCodecs.stringSet(everHired);
    }

    public Workshop withStage(int value) {
        return new Workshop(value, paper, books, workers, everHired, building, recipeSold);
    }
}
