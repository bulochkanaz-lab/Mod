package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Balance;

/**
 * Етапи майстерні: сушарня, друкарня, паперовий двір (TECH_SPEC 6.9).
 * Кожен новий етап додає гнів барона (сценарій, «Довіра й закони міста»; TECH_SPEC 6.10: 30, 60, 90).
 * Гнів за етап з balance.json, розділ "workshop".
 */
public final class WorkshopRules {
    /** Етапів три: сушарня, друкарня, паперовий двір (сценарій). Це будова сюжету, а не баланс. */
    public static final int MAX_STAGE = 3;

    private WorkshopRules() {
    }

    public static boolean canAdvance(int stage) {
        return stage < MAX_STAGE;
    }

    /** На скільки росте гнів барона з кожним новим етапом. */
    public static int angerPerStage() {
        return Balance.current().workshop().angerPerStage();
    }
}
