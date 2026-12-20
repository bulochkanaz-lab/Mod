package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Set;

/** Сорок імен, осел, скриня й прохання до короля (TECH_SPEC 3.2, 6.11–6.13). */
public record Election(Set<String> charters, Set<String> seized, int carrotsGiven,
                       boolean donkeyOnBallot, Chest chest, int chaseAttempts, Wish wish) {
    public static final Election INITIAL = new Election(Set.of(), Set.of(), 0, false, Chest.IDLE, 0, Wish.NONE);

    public static final Codec<Election> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(StateCodecs.STRING_SET, "charters", Set.of()).forGetter(Election::charters),
            StateCodecs.field(StateCodecs.STRING_SET, "seized", Set.of()).forGetter(Election::seized),
            StateCodecs.field(Codec.INT, "carrots_given", INITIAL.carrotsGiven).forGetter(Election::carrotsGiven),
            StateCodecs.field(Codec.BOOL, "donkey_on_ballot", INITIAL.donkeyOnBallot).forGetter(Election::donkeyOnBallot),
            StateCodecs.field(StateCodecs.enumCodec(Chest.class), "chest", INITIAL.chest).forGetter(Election::chest),
            StateCodecs.field(Codec.INT, "chase_attempts", INITIAL.chaseAttempts).forGetter(Election::chaseAttempts),
            StateCodecs.field(StateCodecs.enumCodec(Wish.class), "wish", INITIAL.wish).forGetter(Election::wish)
    ).apply(i, Election::new));

    public Election {
        charters = StateCodecs.stringSet(charters);
        seized = StateCodecs.stringSet(seized);
    }
}
