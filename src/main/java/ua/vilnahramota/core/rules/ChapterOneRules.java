package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Balance;

/**
 * Розділ 1 «Ніхто» (TECH_SPEC 3.4, 3.5, Б1–Б3, сценарій): вузли, прапорці й коли приходять лицарі.
 * Числа з balance.json, розділ "chapter_one".
 */
public final class ChapterOneRules {
    /** Вузли розділу 1 і перший вузол розділу 2 (3.4). */
    public static final String SURVIVE = "c1.survive";
    public static final String KNIGHTS = "c1.knights";
    public static final String DUNGEON = "c1.dungeon";
    public static final String AUCTION = "c1.auction";
    public static final String WORK = "c2.work";

    /** Прапорці. surrendered і resisted ставить сцена лицарів (4.4), решту машина розділу. */
    public static final String SURRENDERED = "c1.surrendered";
    public static final String RESISTED = "c1.resisted";
    /** Речі вже забрали: сховане в чоботі лишилося. */
    public static final String ARRESTED = "c1.arrested";
    /** Сусід уже сказав «Спи, вранці торг». */
    public static final String SLEEP_HINT = "c1.sleep_hint";
    /** Сцена торгу дійшла до темряви ночі: час переводить машина, поки екран чорний. */
    public static final String NIGHT_PASSED = "c1.night_passed";
    /** Ніч у темниці минула: небо вже на світанку дня торгу. */
    public static final String DAWN = "c1.dawn";
    /** Писар спитав ім'я. */
    public static final String NAME_ASKED = "c1.name_asked";
    /** Граф заплатив: попереду двір графа. */
    public static final String SOLD = "c1.sold";
    /** Дедлайн страти Тимоша (3.3, 3.5: День Терезів, день 18). */
    public static final String DAY_OF_SCALES = "day_of_scales";

    /** Лічильник state.counters: час гри (у тіках світу), коли почалося виживання. */
    public static final String SURVIVE_START = "c1.survive_start";
    /** Лічильник state.counters: час гри, коли героя привели до темниці. */
    public static final String DUNGEON_START = "c1.dungeon_start";

    private static final long TICKS_PER_MINUTE = 20 * 60;

    private ChapterOneRules() {
    }

    /**
     * Чи час лицарям (3.4, c1.survive): минула друга ніч (світанок дня knights_day), минуло 40 хвилин гри (Б3)
     * або гравець дійшов до поста на дорозі чи мосту (Б1).
     */
    public static boolean knightsDue(int day, long ticksSurviving, boolean atPost) {
        Balance.ChapterOne rules = Balance.current().chapterOne();
        return day >= rules.knightsDay() || ticksSurviving >= rules.knightsAfterMinutes() * TICKS_PER_MINUTE || atPost;
    }

    /** Через скільки тіків у темниці сусід сам каже «Спи, вранці торг» (3.4). */
    public static long sleepHintTicks() {
        return Balance.current().chapterOne().sleepHintMinutes() * TICKS_PER_MINUTE;
    }

    /** На якій відстані від поста патруль зупиняє гравця (Б1). */
    public static int postRadius() {
        return Balance.current().chapterOne().postRadius();
    }

    /** Скільки предметів можна сховати в чоботі (сценарій, розділ 1: один). */
    public static int bootItems() {
        return Balance.current().chapterOne().bootItems();
    }

    /** День страти Тимоша: «стратять за 15 днів» від дня, коли герой опинився в темниці. */
    public static int executionDay(int today) {
        return today + Balance.current().chapterOne().executionInDays();
    }
}
