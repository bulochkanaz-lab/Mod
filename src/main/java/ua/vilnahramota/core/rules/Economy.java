package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.state.Purse;

import java.util.Locale;
import java.util.Map;

/** Торгівля й борг (TECH_SPEC 6.6, 6.2). Баланс: пізніше винести в balance.json (М2). */
public final class Economy {
    public enum Good {
        IRON(8, 24, 8), BREAD(16, 16, 5), WOOL(8, 12, 4), DYE(8, 8, 3);

        public final int batch, start, floor;

        Good(int batch, int start, int floor) {
            this.batch = batch;
            this.start = start;
            this.floor = floor;
        }

        /** Ключ товару в Trade.soldToday. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final int BATCHES_PER_DAY = 2;
    public static final int FALL_DAYS = 6;
    public static final int DEBT_LIMIT = 50;

    /** Герой торгує з розділу 4 (сценарій, розділ 4: «Заробіток»; ціни є лише для розділів 4 і 5). */
    public static final int TRADE_FROM_CHAPTER = 4;

    private Economy() {
    }

    /** day: день розділу 5 від нуля, або -1, якщо розділ 5 ще не почався. */
    public static int price(Good good, int day, int debt) {
        int price = good.start;
        if (day >= 0) {
            int fall = (good.start - good.floor) * Math.min(day, FALL_DAYS);
            price -= Math.ceilDiv(fall, FALL_DAYS);
        }
        if (debt >= DEBT_LIMIT) price = Math.ceilDiv(price, 2);
        return price;
    }

    public static boolean tradeOpen(int chapter) {
        return chapter >= TRADE_FROM_CHAPTER;
    }

    /** Кожен товар купують не більше ніж двома партіями за день. */
    public static int batchesLeft(Good good, Map<String, Integer> soldToday) {
        return Math.max(0, BATCHES_PER_DAY - soldToday.getOrDefault(good.id(), 0));
    }

    /** Податок або штраф: що не покривають монети, іде в борг (TECH_SPEC 6.2). */
    public static Purse charge(Purse purse, int amount) {
        int paid = Math.min(purse.coins(), amount);
        return new Purse(purse.coins() - paid, purse.debt() + amount - paid);
    }
}
