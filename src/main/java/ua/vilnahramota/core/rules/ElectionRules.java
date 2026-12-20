package ua.vilnahramota.core.rules;

/** Голоси й вага скрині (TECH_SPEC 6.12, Б9). Баланс: пізніше винести в balance.json (М2). */
public final class ElectionRules {
    static final int OLD_VOTERS_PER_SIDE = 30;
    static final int EMPTY_CHEST = 60;
    static final double PAPER = 0.05, PARCHMENT = 0.2;

    private ElectionRules() {
    }

    public record Votes(int yavir, int kruk) {}

    /** За рівності вирішує король: після історії зі скринею він обирає Явора. */
    public static Votes count(int charters) {
        return new Votes(OLD_VOTERS_PER_SIDE + charters, OLD_VOTERS_PER_SIDE);
    }

    public static int voters(int charters) { return 2 * OLD_VOTERS_PER_SIDE + charters; }

    public static int realChestWeight(int charters) {
        return EMPTY_CHEST + (int) Math.round(voters(charters) * PAPER);
    }

    public static int fakeChestWeight(int charters) {
        return EMPTY_CHEST + (int) Math.round(voters(charters) * PARCHMENT);
    }
}
