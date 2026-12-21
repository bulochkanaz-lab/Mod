package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Map;

/** Стан одного завдання (TECH_SPEC 3.2, приклад 3.3). */
public record QuestState(String status, int stage, Map<String, Integer> done) {
    /** Статус завдання, яке гравець виконує зараз (приклад 3.3). */
    public static final String ACTIVE = "active";

    /** Усі цілі виконано, нагороди видано (журнал 7.4: «виконані»). */
    public static final String DONE = "done";

    /** Гравець відмовився (3.4: від справи на прогулянці можна відмовитися; журнал 7.4: «відкладені»). */
    public static final String DECLINED = "declined";

    /** Щойно розпочате завдання (ефект start_quest, TECH_SPEC 4.2). */
    public static final QuestState STARTED = new QuestState(ACTIVE, 0, Map.of());

    public static final Codec<QuestState> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(Codec.STRING, "status", "").forGetter(QuestState::status),
            StateCodecs.field(Codec.INT, "stage", 0).forGetter(QuestState::stage),
            StateCodecs.field(StateCodecs.stringMap(Codec.INT), "done", Map.of()).forGetter(QuestState::done)
    ).apply(i, QuestState::new));

    public QuestState {
        done = StateCodecs.sortedMap(done);
    }
}
