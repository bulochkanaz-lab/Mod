package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Set;

/** Провулок і справа Тимоша (TECH_SPEC 3.2, 6.4, 6.5). */
public record CaseFile(Alley alley, Set<Evidence> evidence, int slotsUsed, Costume costume,
                       int mistakes, int score, Treasurer treasurer) {
    public static final CaseFile INITIAL = new CaseFile(Alley.UNDECIDED, Set.of(), 0, Costume.NONE, 0, 0, Treasurer.FREE);

    public static final Codec<CaseFile> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(StateCodecs.enumCodec(Alley.class), "alley", INITIAL.alley).forGetter(CaseFile::alley),
            StateCodecs.field(StateCodecs.enumSet(Evidence.class), "evidence", INITIAL.evidence).forGetter(CaseFile::evidence),
            StateCodecs.field(Codec.INT, "slots_used", INITIAL.slotsUsed).forGetter(CaseFile::slotsUsed),
            StateCodecs.field(StateCodecs.enumCodec(Costume.class), "costume", INITIAL.costume).forGetter(CaseFile::costume),
            StateCodecs.field(Codec.INT, "mistakes", INITIAL.mistakes).forGetter(CaseFile::mistakes),
            StateCodecs.field(Codec.INT, "score", INITIAL.score).forGetter(CaseFile::score),
            StateCodecs.field(StateCodecs.enumCodec(Treasurer.class), "treasurer", INITIAL.treasurer).forGetter(CaseFile::treasurer)
    ).apply(i, CaseFile::new));

    public CaseFile {
        evidence = StateCodecs.enumSetOf(Evidence.class, evidence);
    }

    public CaseFile withAlley(Alley value) {
        return new CaseFile(value, evidence, slotsUsed, costume, mistakes, score, treasurer);
    }

    public CaseFile withEvidence(Set<Evidence> value) {
        return new CaseFile(alley, value, slotsUsed, costume, mistakes, score, treasurer);
    }
}
