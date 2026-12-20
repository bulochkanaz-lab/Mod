package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Balance;

/** Голоси й вага скрині (TECH_SPEC 6.12, Б9). Числа з balance.json, розділ "election". */
public final class ElectionRules {
    private ElectionRules() {
    }

    public record Votes(int yavir, int kruk) {}

    /** За рівності вирішує король: після історії зі скринею він обирає Явора. */
    public static Votes count(int charters) {
        int oldVoters = ballot().oldVotersPerSide();
        return new Votes(oldVoters + charters, oldVoters);
    }

    public static int voters(int charters) {
        return 2 * ballot().oldVotersPerSide() + charters;
    }

    public static int realChestWeight(int charters) {
        return ballot().emptyChest() + (int) Math.round(voters(charters) * ballot().paper());
    }

    public static int fakeChestWeight(int charters) {
        return ballot().emptyChest() + (int) Math.round(voters(charters) * ballot().parchment());
    }

    private static Balance.Ballot ballot() {
        return Balance.current().election();
    }
}
