package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Map;

/** Сюжетний день, фаза й дедлайни (TECH_SPEC 3.2, 3.5). */
public record Clock(int day, Phase phase, Map<String, Integer> deadlines) {
    public static final Clock INITIAL = new Clock(1, Phase.MORNING, Map.of());

    public static final Codec<Clock> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(Codec.INT, "day", INITIAL.day).forGetter(Clock::day),
            StateCodecs.field(StateCodecs.enumCodec(Phase.class), "phase", INITIAL.phase).forGetter(Clock::phase),
            StateCodecs.field(StateCodecs.stringMap(Codec.INT), "deadlines", Map.of()).forGetter(Clock::deadlines)
    ).apply(i, Clock::new));

    public Clock {
        deadlines = StateCodecs.sortedMap(deadlines);
    }

    public Clock withPhase(Phase value) {
        return new Clock(day, value, deadlines);
    }

    public Clock withDeadline(String name, int deadlineDay) {
        Map<String, Integer> next = new java.util.TreeMap<>(deadlines);
        next.put(name, deadlineDay);
        return new Clock(day, phase, next);
    }
}
