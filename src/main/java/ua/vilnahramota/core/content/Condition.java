package ua.vilnahramota.core.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.Evidence;
import ua.vilnahramota.core.state.Life;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.StoryState;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Умова з контенту (TECH_SPEC 4.2): flag, not, all, any, scale_min, scale_max, coins_min, has_item,
 * phase, day_min, npc_is, evidence, alley. Нові типи додаємо лише разом зі списком у TECH_SPEC.
 * Умова лише читає стан і нічого не змінює.
 */
public sealed interface Condition {
    /** Тип у JSON, поле "type". */
    String type();

    boolean test(Context context);

    /** Що бачить умова: стан історії й речі гравця. */
    interface Context {
        StoryState state();

        /** Скільки предметів із цим ідентифікатором ("minecraft:bread") має гравець. */
        int itemCount(String item);
    }

    Codec<Condition> CODEC = Codec.recursive("Condition", Condition::codec);

    /** Прапорець стоїть. */
    record Flag(String flag) implements Condition {
        public String type() {
            return "flag";
        }

        public boolean test(Context context) {
            return context.state().hasFlag(flag);
        }
    }

    /** Вкладена умова не виконується. */
    record Not(Condition condition) implements Condition {
        public String type() {
            return "not";
        }

        public boolean test(Context context) {
            return !condition.test(context);
        }
    }

    /** Виконуються всі вкладені умови. */
    record All(List<Condition> conditions) implements Condition {
        public All {
            conditions = List.copyOf(conditions);
        }

        public String type() {
            return "all";
        }

        public boolean test(Context context) {
            return conditions.stream().allMatch(condition -> condition.test(context));
        }
    }

    /** Виконується хоч одна вкладена умова. */
    record Any(List<Condition> conditions) implements Condition {
        public Any {
            conditions = List.copyOf(conditions);
        }

        public String type() {
            return "any";
        }

        public boolean test(Context context) {
            return conditions.stream().anyMatch(condition -> condition.test(context));
        }
    }

    /** Шкала не менша за value. Терпіння Ганни поза родиною (-1) не задовольняє жодної межі. */
    record ScaleMin(Scale scale, int value) implements Condition {
        public String type() {
            return "scale_min";
        }

        public boolean test(Context context) {
            int current = context.state().scales().get(scale);
            return counts(scale, current) && current >= value;
        }
    }

    /** Шкала не більша за value. Терпіння Ганни поза родиною (-1) не задовольняє жодної межі. */
    record ScaleMax(Scale scale, int value) implements Condition {
        public String type() {
            return "scale_max";
        }

        public boolean test(Context context) {
            int current = context.state().scales().get(scale);
            return counts(scale, current) && current <= value;
        }
    }

    /** Монет не менше за value. */
    record CoinsMin(int value) implements Condition {
        public String type() {
            return "coins_min";
        }

        public boolean test(Context context) {
            return context.state().purse().coins() >= value;
        }
    }

    /** Гравець має щонайменше count предметів item. */
    record HasItem(String item, int count) implements Condition {
        public String type() {
            return "has_item";
        }

        public boolean test(Context context) {
            return context.itemCount(item) >= count;
        }
    }

    /** Зараз ця фаза сюжетного дня (TECH_SPEC 3.5). */
    record PhaseIs(Phase phase) implements Condition {
        public String type() {
            return "phase";
        }

        public boolean test(Context context) {
            return context.state().clock().phase() == phase;
        }
    }

    /** Сюжетний день не раніший за value. */
    record DayMin(int value) implements Condition {
        public String type() {
            return "day_min";
        }

        public boolean test(Context context) {
            return context.state().clock().day() >= value;
        }
    }

    /** NPC у цьому стані історії (Life із TECH_SPEC 3.2). */
    record NpcIs(String npc, Life life) implements Condition {
        public String type() {
            return "npc_is";
        }

        public boolean test(Context context) {
            return context.state().npc(npc).life() == life;
        }
    }

    /** Доказ уже знайдено (TECH_SPEC 6.4). */
    record HasEvidence(Evidence evidence) implements Condition {
        public String type() {
            return "evidence";
        }

        public boolean test(Context context) {
            return context.state().caseFile().evidence().contains(evidence);
        }
    }

    /** Вибір у провулку (TECH_SPEC 3.4, c3.alley). */
    record AlleyIs(Alley alley) implements Condition {
        public String type() {
            return "alley";
        }

        public boolean test(Context context) {
            return context.state().caseFile().alley() == alley;
        }
    }

    private static boolean counts(Scale scale, int value) {
        return !(scale == Scale.PATIENCE_HANNA && value == Scales.NO_PATIENCE);
    }

    private static Codec<Condition> codec(Codec<Condition> self) {
        Map<String, MapCodec<? extends Condition>> types = new LinkedHashMap<>();
        types.put("flag", ContentCodecs.ID.fieldOf("flag").<Flag>xmap(Flag::new, Flag::flag));
        types.put("not", self.fieldOf("condition").<Not>xmap(Not::new, Not::condition));
        types.put("all", ContentCodecs.nonEmptyList(self).fieldOf("conditions").<All>xmap(All::new, All::conditions));
        types.put("any", ContentCodecs.nonEmptyList(self).fieldOf("conditions").<Any>xmap(Any::new, Any::conditions));
        types.put("scale_min", RecordCodecBuilder.<ScaleMin>mapCodec(i -> i.group(
                ContentCodecs.SCALE.fieldOf("scale").forGetter(ScaleMin::scale),
                Codec.INT.fieldOf("value").forGetter(ScaleMin::value)
        ).apply(i, ScaleMin::new)));
        types.put("scale_max", RecordCodecBuilder.<ScaleMax>mapCodec(i -> i.group(
                ContentCodecs.SCALE.fieldOf("scale").forGetter(ScaleMax::scale),
                Codec.INT.fieldOf("value").forGetter(ScaleMax::value)
        ).apply(i, ScaleMax::new)));
        types.put("coins_min", Codec.INT.fieldOf("value").<CoinsMin>xmap(CoinsMin::new, CoinsMin::value));
        types.put("has_item", RecordCodecBuilder.<HasItem>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("item").forGetter(HasItem::item),
                ContentCodecs.POSITIVE.optionalFieldOf("count", 1).forGetter(HasItem::count)
        ).apply(i, HasItem::new)));
        types.put("phase", ContentCodecs.lowerEnum(Phase.class).fieldOf("phase").<PhaseIs>xmap(PhaseIs::new, PhaseIs::phase));
        types.put("day_min", Codec.INT.fieldOf("value").<DayMin>xmap(DayMin::new, DayMin::value));
        types.put("npc_is", RecordCodecBuilder.<NpcIs>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("npc").forGetter(NpcIs::npc),
                ContentCodecs.lowerEnum(Life.class).fieldOf("life").forGetter(NpcIs::life)
        ).apply(i, NpcIs::new)));
        types.put("evidence", ContentCodecs.lowerEnum(Evidence.class).fieldOf("evidence")
                .<HasEvidence>xmap(HasEvidence::new, HasEvidence::evidence));
        types.put("alley", ContentCodecs.lowerEnum(Alley.class).fieldOf("alley").<AlleyIs>xmap(AlleyIs::new, AlleyIs::alley));
        return ContentCodecs.dispatch("type", types, Condition::type);
    }
}
