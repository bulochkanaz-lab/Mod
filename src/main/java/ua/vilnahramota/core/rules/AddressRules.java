package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Balance;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.CaseFile;
import ua.vilnahramota.core.state.Housing;
import ua.vilnahramota.core.state.StoryState;

/** Прописка: адреса — це запис у книзі, а не місце, де герой ночує (TECH_SPEC 6.2). */
public final class AddressRules {
    public enum Outcome { OK, WARNING, FINE, ARREST }

    /** Прапорець купленої хати, той самий, що owner_flag ділянки в zones (TECH_SPEC 4.1). */
    public static final String HOUSE_BOUGHT_FLAG = "house.bought";

    /**
     * Герой з'їхав від родини Тимоша: сам чи Ганна виселила. Назад його не приймуть, бо «в нас одна кімната»
     * (сценарій, розділ 4). Ставить StoryEvent.SetAddress. Рішення автора, DECISIONS.md 2026-12-21.
     */
    public static final String FAMILY_LEFT_FLAG = "family.left";

    private AddressRules() {
    }

    /**
     * Третій ранок без адреси: героя забирають, починається кінцівка «Назавжди нічий» (TECH_SPEC 6.2).
     * Прапорець ставить ранок (CalendarRules); сцену кінцівки запускає М17/М24.
     */
    public static final String ARRESTED_FLAG = "address.arrested";

    /** Штраф другого ранку без адреси, з balance.json (розділ "address"). */
    public static int fine() {
        return Balance.current().address().fine();
    }

    /** Податок містянина за день (TECH_SPEC 6.2), з balance.json. */
    public static int tax() {
        return Balance.current().address().tax();
    }

    /** Внесок родині Тимоша за дах і їжу за день (TECH_SPEC 6.2), з balance.json. */
    public static int familyFee() {
        return Balance.current().address().familyFee();
    }

    /** Щоранку, коли герой уже вільний. daysWithout рахує й сьогоднішній ранок. */
    public static Outcome morning(Address address, int daysWithout) {
        if (address != Address.NONE) return Outcome.OK;
        return switch (daysWithout) {
            case 0, 1 -> Outcome.WARNING;
            case 2 -> Outcome.FINE;
            default -> Outcome.ARREST;
        };
    }

    /** Новий ранок: без адреси лічильник росте, з адресою обнуляється. */
    public static int daysWithoutAfterMorning(Address address, int daysWithout) {
        return address == Address.NONE ? daysWithout + 1 : 0;
    }

    /**
     * Чи можна записати героя за цією адресою.
     * До грамоти він спить у бараку графа (TECH_SPEC 3.4, c4.charter). Вільний містянин із грамотою живе
     * в родині Тимоша, якщо в провулку герой допоміг Лесеві й ще не з'їжджав від неї, у монастирі,
     * який приймає завжди (Б5), або у власній хаті, якщо її куплено.
     */
    public static boolean canMoveTo(StoryState state, Address target) {
        Housing housing = state.housing();
        return switch (target) {
            case NONE -> true;
            case BARRACKS -> !housing.charter();
            case FAMILY -> housing.charter() && state.caseFile().alley() == Alley.HELPED
                    && !state.hasFlag(FAMILY_LEFT_FLAG);
            case MONASTERY -> housing.charter();
            case OWN_HOUSE -> housing.charter() && state.hasFlag(HOUSE_BOUGHT_FLAG);
        };
    }

    /** Терпіння Ганни, з яким герой оселяється в родині: залежить від вироку (TECH_SPEC 6.5). */
    public static int familyStartPatience(CaseFile caseFile) {
        return Verdict.of(caseFile.score()).hannaPatience();
    }
}
