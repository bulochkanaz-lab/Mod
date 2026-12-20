package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Map;

/**
 * Торгівля (TECH_SPEC 3.2, 6.6). soldToday: партії за сьогодні за ключем товару.
 * priceDay: день розділу 5 від нуля, або -1, поки розділ 5 не почався.
 */
public record Trade(Map<String, Integer> soldToday, int priceDay) {
    public static final Trade INITIAL = new Trade(Map.of(), -1);

    public static final Codec<Trade> CODEC = RecordCodecBuilder.create(i -> i.group(
            StateCodecs.field(StateCodecs.stringMap(Codec.INT), "sold_today", Map.of()).forGetter(Trade::soldToday),
            StateCodecs.field(Codec.INT, "price_day", INITIAL.priceDay).forGetter(Trade::priceDay)
    ).apply(i, Trade::new));

    public Trade {
        soldToday = StateCodecs.sortedMap(soldToday);
    }
}
