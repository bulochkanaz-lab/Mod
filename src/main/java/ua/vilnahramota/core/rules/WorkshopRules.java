package ua.vilnahramota.core.rules;

/**
 * Етапи майстерні: сушарня, друкарня, паперовий двір (TECH_SPEC 6.9).
 * Кожен новий етап додає 30 гніву барона (сценарій, «Довіра й закони міста»; TECH_SPEC 6.10: 30, 60, 90).
 * Баланс: пізніше винести в balance.json (М2).
 */
public final class WorkshopRules {
    public static final int MAX_STAGE = 3;
    public static final int ANGER_PER_STAGE = 30;

    private WorkshopRules() {
    }

    public static boolean canAdvance(int stage) {
        return stage < MAX_STAGE;
    }
}
