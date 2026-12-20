package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;

/** Спільні кодеки й незмінні копії колекцій для записів стану. */
final class StateCodecs {
    private StateCodecs() {
    }

    /**
     * Поле, якого може не бути у файлі: тоді береться значення за замовчуванням.
     * Записується завжди, щоб файл повторював приклад TECH_SPEC 3.3.
     * Неправильне значення дає помилку, а не мовчазну заміну.
     */
    static <A> MapCodec<A> field(Codec<A> codec, String name, A defaultValue) {
        return codec.optionalFieldOf(name).xmap(value -> value.orElse(defaultValue), Optional::of);
    }

    /** Те саме, але значення за замовчуванням береться в момент читання: так стартові числа йдуть із balance.json. */
    static <A> MapCodec<A> lazyField(Codec<A> codec, String name, Supplier<A> defaultValue) {
        return codec.optionalFieldOf(name).xmap(value -> value.orElseGet(defaultValue), Optional::of);
    }

    /** Enum записується своєю назвою, як "BARRACKS" у прикладі 3.3. */
    static <E extends Enum<E>> Codec<E> enumCodec(Class<E> type) {
        return Codec.STRING.comapFlatMap(name -> {
            for (E value : type.getEnumConstants()) {
                if (value.name().equals(name)) {
                    return DataResult.success(value);
                }
            }
            return DataResult.<E>error(() -> "Unknown " + type.getSimpleName() + ": " + name);
        }, Enum::name);
    }

    static final Codec<Set<String>> STRING_SET = Codec.STRING.listOf().xmap(StateCodecs::stringSet, List::copyOf);

    static <E extends Enum<E>> Codec<Set<E>> enumSet(Class<E> type) {
        return enumCodec(type).listOf().xmap(values -> enumSetOf(type, values), List::copyOf);
    }

    static <V> Codec<Map<String, V>> stringMap(Codec<V> values) {
        return Codec.unboundedMap(Codec.STRING, values).xmap(StateCodecs::sortedMap, map -> map);
    }

    /** Незмінна копія, відсортована, щоб збереження й вивід були стабільні. */
    static Set<String> stringSet(Collection<String> values) {
        return Collections.unmodifiableSortedSet(new TreeSet<>(values));
    }

    static <E extends Enum<E>> Set<E> enumSetOf(Class<E> type, Collection<E> values) {
        EnumSet<E> set = EnumSet.noneOf(type);
        set.addAll(values);
        return Collections.unmodifiableSet(set);
    }

    static <V> Map<String, V> sortedMap(Map<String, V> values) {
        return Collections.unmodifiableSortedMap(new TreeMap<>(values));
    }
}
