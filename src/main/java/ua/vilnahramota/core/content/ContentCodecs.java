package ua.vilnahramota.core.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import ua.vilnahramota.core.state.Scale;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Спільні кодеки контенту (TECH_SPEC 4). На відміну від збереження стану, контент читається суворо:
 * невідоме поле чи тип є помилкою, бо так видно вигадані назви (4.5).
 */
public final class ContentCodecs {
    private ContentCodecs() {
    }

    /** Назва з JSON: непорожня й без пробілів. */
    public static final Codec<String> ID = Codec.STRING.validate(id -> id.isBlank() || id.chars().anyMatch(Character::isWhitespace)
            ? DataResult.error(() -> "Некоректна назва «" + id + "»: потрібна непорожня назва без пробілів")
            : DataResult.success(id));

    /** Шкала за ідентифікатором з ефекту add_scale (TECH_SPEC 4.2): trust_zlata, respect_city... */
    public static final Codec<Scale> SCALE = Codec.STRING.comapFlatMap(id -> Scale.byId(id)
                    .map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Невідома шкала «" + id + "», можна "
                            + Arrays.stream(Scale.values()).map(Scale::id).toList())),
            Scale::id);

    /** Невід'ємне ціле. */
    public static final Codec<Integer> NON_NEGATIVE = Codec.intRange(0, Integer.MAX_VALUE);

    /** Додатне ціле. */
    public static final Codec<Integer> POSITIVE = Codec.intRange(1, Integer.MAX_VALUE);

    /** Невід'ємне дробове число: секунди, гучність, висота звуку. */
    public static final Codec<Float> NON_NEGATIVE_FLOAT = Codec.floatRange(0, Float.MAX_VALUE);

    /** Значення enum у контенті пишемо малими літерами, як інші назви: "helped", "evening". */
    public static <E extends Enum<E>> Codec<E> lowerEnum(Class<E> type) {
        E[] values = type.getEnumConstants();
        return Codec.STRING.comapFlatMap(name -> {
            for (E value : values) {
                if (lower(value).equals(name)) {
                    return DataResult.success(value);
                }
            }
            return DataResult.error(() -> "Невідоме значення «" + name + "», можна "
                    + Arrays.stream(values).map(ContentCodecs::lower).toList());
        }, ContentCodecs::lower);
    }

    public static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** Непорожній список. */
    public static <A> Codec<List<A>> nonEmptyList(Codec<A> codec) {
        return codec.listOf().validate(list -> list.isEmpty()
                ? DataResult.error(() -> "Список не може бути порожнім")
                : DataResult.success(List.copyOf(list)));
    }

    /**
     * Об'єкт, у якому дозволено лише поля цього кодека та extraKeys.
     * Без цього DFU мовчки пропускає зайве поле, і помилка в назві («nxt» замість «next») губиться.
     */
    public static <A> MapCodec<A> strict(MapCodec<A> codec, String... extraKeys) {
        Set<String> extra = Set.of(extraKeys);
        return new MapCodec<>() {
            @Override
            public <T> Stream<T> keys(DynamicOps<T> ops) {
                return codec.keys(ops);
            }

            @Override
            public <T> DataResult<A> decode(DynamicOps<T> ops, MapLike<T> input) {
                Set<String> known = new TreeSet<>(extra);
                codec.keys(ops).forEach(key -> ops.getStringValue(key).result().ifPresent(known::add));
                List<String> unknown = input.entries()
                        .map(entry -> ops.getStringValue(entry.getFirst()).result().orElse("?"))
                        .filter(key -> !known.contains(key))
                        .sorted()
                        .toList();
                if (!unknown.isEmpty()) {
                    return DataResult.error(() -> "Невідомі поля " + unknown + ", можна " + known);
                }
                return codec.decode(ops, input);
            }

            @Override
            public <T> RecordBuilder<T> encode(A input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
                return codec.encode(input, ops, prefix);
            }

            @Override
            public String toString() {
                return "Strict[" + codec + "]";
            }
        };
    }

    /** Суворий JSON-об'єкт: лише поля цього кодека. */
    public static <A> Codec<A> object(MapCodec<A> codec) {
        return strict(codec).codec();
    }

    /**
     * Об'єкт, вид якого задає поле key ("type" в умовах і ефектах, "do" у кроках сцени).
     * Кожен вид читається суворо: дозволені його поля, key та extraKeys.
     */
    public static <E> MapCodec<E> dispatchMap(String key, Map<String, MapCodec<? extends E>> kinds,
                                              Function<? super E, String> kindOf, String... extraKeys) {
        String[] allowed = Stream.concat(Stream.of(key), Arrays.stream(extraKeys)).toArray(String[]::new);
        Map<String, MapCodec<? extends E>> strictKinds = new LinkedHashMap<>();
        kinds.forEach((kind, codec) -> strictKinds.put(kind, strictKind(codec, allowed)));
        Codec<String> kindCodec = Codec.STRING.validate(kind -> strictKinds.containsKey(kind)
                ? DataResult.success(kind)
                : DataResult.error(() -> "Невідомий " + key + " «" + kind + "», можна " + strictKinds.keySet()));
        return kindCodec.dispatchMap(key, kindOf, strictKinds::get);
    }

    public static <E> Codec<E> dispatch(String key, Map<String, MapCodec<? extends E>> kinds,
                                        Function<? super E, String> kindOf) {
        return dispatchMap(key, kinds, kindOf).codec();
    }

    private static <A> MapCodec<A> strictKind(MapCodec<A> codec, String[] allowed) {
        return strict(codec, allowed);
    }
}
