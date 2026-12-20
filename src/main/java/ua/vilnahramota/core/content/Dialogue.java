package ua.vilnahramota.core.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Діалог із data/vilna_hramota/story/dialogues/ (TECH_SPEC 4.2). Назва файлу збігається з id.
 * Структуру (куди веде next, чи є вихід) перевіряє ContentChecker, щоб показати всі помилки разом.
 *
 * @param start перший вузол
 * @param nodes вузли за назвою
 */
public record Dialogue(String id, String start, Map<String, Node> nodes) {
    public Dialogue {
        nodes = Collections.unmodifiableMap(new LinkedHashMap<>(nodes));
    }

    /**
     * Репліка або вибір. Вихід із вузла рівно один: next, choices або end.
     *
     * @param speaker NPC, який говорить
     * @param text    ключ репліки в lang/uk_ua.json
     * @param lookAt  NPC, на якого дивиться мовець (розмови через осла, TECH_SPEC 5.6)
     * @param effects ефекти, коли вузол показано
     * @param major   головний вибір: рамка «Це не можна буде змінити» (TECH_SPEC 7.3); лише у вузлі з choices
     */
    public record Node(Optional<String> speaker, Optional<String> text, Optional<String> lookAt, List<Effect> effects,
                       Optional<String> next, List<Choice> choices, boolean end, boolean major) {
        public Node {
            effects = List.copyOf(effects);
            choices = List.copyOf(choices);
        }

        public static final Codec<Node> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.ID.optionalFieldOf("speaker").forGetter(Node::speaker),
                ContentCodecs.ID.optionalFieldOf("text").forGetter(Node::text),
                ContentCodecs.ID.optionalFieldOf("look_at").forGetter(Node::lookAt),
                Effect.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(Node::effects),
                ContentCodecs.ID.optionalFieldOf("next").forGetter(Node::next),
                Choice.CODEC.listOf().optionalFieldOf("choices", List.of()).forGetter(Node::choices),
                Codec.BOOL.optionalFieldOf("end", false).forGetter(Node::end),
                Codec.BOOL.optionalFieldOf("major", false).forGetter(Node::major)
        ).apply(i, Node::new)));
    }

    /**
     * Варіант відповіді гравця. Веде в next або закінчує розмову (end).
     *
     * @param text      ключ тексту варіанта в lang/uk_ua.json
     * @param condition варіант видно лише тоді, коли умова виконується (поле "if")
     */
    public record Choice(String text, Optional<Condition> condition, List<Effect> effects,
                         Optional<String> next, boolean end) {
        public Choice {
            effects = List.copyOf(effects);
        }

        public static final Codec<Choice> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("text").forGetter(Choice::text),
                Condition.CODEC.optionalFieldOf("if").forGetter(Choice::condition),
                Effect.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(Choice::effects),
                ContentCodecs.ID.optionalFieldOf("next").forGetter(Choice::next),
                Codec.BOOL.optionalFieldOf("end", false).forGetter(Choice::end)
        ).apply(i, Choice::new)));
    }

    public static final Codec<Dialogue> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
            ContentCodecs.ID.fieldOf("id").forGetter(Dialogue::id),
            ContentCodecs.ID.fieldOf("start").forGetter(Dialogue::start),
            Codec.unboundedMap(ContentCodecs.ID, Node.CODEC).fieldOf("nodes").forGetter(Dialogue::nodes)
    ).apply(i, Dialogue::new)));
}
