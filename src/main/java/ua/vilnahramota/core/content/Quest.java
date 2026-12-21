package ua.vilnahramota.core.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Optional;

/**
 * Завдання з data/vilna_hramota/story/quests/ (TECH_SPEC 4.3). Назва файлу збігається з id.
 *
 * @param title            ключ назви в lang/uk_ua.json
 * @param chapter          розділ сценарію, 1–6
 * @param hintAfterSeconds коли гра пропонує показати мітку (TECH_SPEC 7.2)
 * @param canDecline       чи можна відмовитися (3.4: від прогулянкових справ можна)
 * @param onComplete       ефекти, коли всі цілі виконано
 */
public record Quest(String id, String title, int chapter, List<Objective> objectives,
                    int hintAfterSeconds, boolean canDecline, List<Effect> onComplete) {
    public Quest {
        objectives = List.copyOf(objectives);
        onComplete = List.copyOf(onComplete);
    }

    /** Типи цілей із TECH_SPEC 4.3. */
    public enum ObjectiveType { TALK, REACH, COLLECT, DELIVER, CARRY, BLUEPRINT, INSPECT, DEFEAT, WAIT }

    /**
     * Одна ціль. Які з полів npc, anchor, item, blueprint, entity, count, dialogue потрібні, залежить від типу:
     * це перевіряє ContentChecker.
     *
     * @param text     ключ тексту цілі в lang/uk_ua.json
     * @param after    цілі, які треба виконати раніше
     * @param dialogue для talk і deliver: розмова, яку запускає клік по NPC; її кінець зараховує ціль
     *                 (рішення автора 2026-12-21). Без неї клік зараховує ціль одразу.
     */
    public record Objective(String id, ObjectiveType type, String text, List<String> after,
                            Optional<String> npc, Optional<String> anchor, Optional<String> item,
                            Optional<String> blueprint, Optional<String> entity, Optional<Integer> count,
                            Optional<String> dialogue) {
        public Objective {
            after = List.copyOf(after);
        }

        /** Скільки разів виконати ціль: count або 1. */
        public int needed() {
            return count.orElse(1);
        }

        public static final Codec<Objective> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("id").forGetter(Objective::id),
                ContentCodecs.lowerEnum(ObjectiveType.class).fieldOf("type").forGetter(Objective::type),
                ContentCodecs.ID.fieldOf("text").forGetter(Objective::text),
                ContentCodecs.ID.listOf().optionalFieldOf("after", List.of()).forGetter(Objective::after),
                ContentCodecs.ID.optionalFieldOf("npc").forGetter(Objective::npc),
                ContentCodecs.ID.optionalFieldOf("anchor").forGetter(Objective::anchor),
                ContentCodecs.ID.optionalFieldOf("item").forGetter(Objective::item),
                ContentCodecs.ID.optionalFieldOf("blueprint").forGetter(Objective::blueprint),
                ContentCodecs.ID.optionalFieldOf("entity").forGetter(Objective::entity),
                ContentCodecs.POSITIVE.optionalFieldOf("count").forGetter(Objective::count),
                ContentCodecs.ID.optionalFieldOf("dialogue").forGetter(Objective::dialogue)
        ).apply(i, Objective::new)));
    }

    public static final Codec<Quest> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
            ContentCodecs.ID.fieldOf("id").forGetter(Quest::id),
            ContentCodecs.ID.fieldOf("title").forGetter(Quest::title),
            Codec.intRange(1, 6).fieldOf("chapter").forGetter(Quest::chapter),
            ContentCodecs.nonEmptyList(Objective.CODEC).fieldOf("objectives").forGetter(Quest::objectives),
            ContentCodecs.NON_NEGATIVE.fieldOf("hint_after_seconds").forGetter(Quest::hintAfterSeconds),
            Codec.BOOL.fieldOf("can_decline").forGetter(Quest::canDecline),
            Effect.CODEC.listOf().optionalFieldOf("on_complete", List.of()).forGetter(Quest::onComplete)
    ).apply(i, Quest::new)));
}
