package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Balance;
import ua.vilnahramota.core.state.Purse;

import java.util.Locale;
import java.util.Map;

/** Торгівля й борг (TECH_SPEC 6.6, 6.2). Числа з balance.json, розділ "trade". */
public final class Economy {
    /** Товари, які купують купці. Партія й ціни кожного з них лежать у balance.json. */
    public enum Good {
        IRON, BREAD, WOOL, DYE;

        /** Ключ товару в Trade.soldToday і в balance.json. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Скільки штук у партії. */
        public int batch() {
            return pricesOf(this).batch();
        }

        /** Ціна партії в розділі 4. */
        public int start() {
            return pricesOf(this).start();
        }

        /** Найнижча ціна партії наприкінці падіння в розділі 5. */
        public int floor() {
            return pricesOf(this).floor();
        }
    }

    /** Герой торгує з розділу 4 (сценарій, розділ 4: «Заробіток»; ціни є лише для розділів 4 і 5). Це будова сюжету, а не баланс. */
    public static final int TRADE_FROM_CHAPTER = 4;

    private Economy() {
    }

    /** Скільки партій кожного товару купують за день. */
    public static int batchesPerDay() {
        return market().batchesPerDay();
    }

    /** day: день розділу 5 від нуля, або -1, якщо розділ 5 ще не почався. */
    public static int price(Good good, int day, int debt) {
        Balance.Market market = market();
        int price = good.start();
        if (day >= 0) {
            int fall = (good.start() - good.floor()) * Math.min(day, market.fallDays());
            price -= Math.ceilDiv(fall, market.fallDays());
        }
        // Від межі боргу купці платять половину (TECH_SPEC 6.2).
        if (debt >= market.debtLimit()) price = Math.ceilDiv(price, 2);
        return price;
    }

    public static boolean tradeOpen(int chapter) {
        return chapter >= TRADE_FROM_CHAPTER;
    }

    /** Кожен товар купують не більше ніж batchesPerDay партіями за день. */
    public static int batchesLeft(Good good, Map<String, Integer> soldToday) {
        return Math.max(0, batchesPerDay() - soldToday.getOrDefault(good.id(), 0));
    }

    /** Податок або штраф: що не покривають монети, іде в борг (TECH_SPEC 6.2). */
    public static Purse charge(Purse purse, int amount) {
        int paid = Math.min(purse.coins(), amount);
        return new Purse(purse.coins() - paid, purse.debt() + amount - paid);
    }

    private static Balance.Market market() {
        return Balance.current().trade();
    }

    private static Balance.GoodValues pricesOf(Good good) {
        Balance.Goods goods = market().goods();
        return switch (good) {
            case IRON -> goods.iron();
            case BREAD -> goods.bread();
            case WOOL -> goods.wool();
            case DYE -> goods.dye();
        };
    }
}
