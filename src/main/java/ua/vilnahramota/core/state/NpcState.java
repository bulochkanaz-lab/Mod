package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Set;

/** Що історія пам'ятає про одного NPC (TECH_SPEC 3.2). */
public record NpcState(Life life, boolean named, String anchor, Set<String> memory) {
    /** NPC, про якого історія ще нічого не записала. */
    public static final NpcState INITIAL = new NpcState(Life.ACTIVE, false, "", Set.of());

    public static final Codec<NpcState> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(StateCodecs.enumCodec(Life.class), "life", INITIAL.life).forGetter(NpcState::life),
            StateCodecs.field(Codec.BOOL, "named", INITIAL.named).forGetter(NpcState::named),
            StateCodecs.field(Codec.STRING, "anchor", INITIAL.anchor).forGetter(NpcState::anchor),
            StateCodecs.field(StateCodecs.STRING_SET, "memory", Set.of()).forGetter(NpcState::memory)
    ).apply(i, NpcState::new));

    public NpcState {
        memory = StateCodecs.stringSet(memory);
    }
}
