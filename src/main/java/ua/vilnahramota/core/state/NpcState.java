package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Set;

/** Що історія пам'ятає про одного NPC (TECH_SPEC 3.2). */
public record NpcState(Life life, boolean named, String anchor, Set<String> memory) {
    public static final Codec<NpcState> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(StateCodecs.enumCodec(Life.class), "life", Life.ACTIVE).forGetter(NpcState::life),
            StateCodecs.field(Codec.BOOL, "named", false).forGetter(NpcState::named),
            StateCodecs.field(Codec.STRING, "anchor", "").forGetter(NpcState::anchor),
            StateCodecs.field(StateCodecs.STRING_SET, "memory", Set.of()).forGetter(NpcState::memory)
    ).apply(i, NpcState::new));

    public NpcState {
        memory = StateCodecs.stringSet(memory);
    }
}
