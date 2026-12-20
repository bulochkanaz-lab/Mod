package ua.vilnahramota.core.event;

import ua.vilnahramota.core.rules.AddressRules;
import ua.vilnahramota.core.rules.ScaleRules;
import ua.vilnahramota.core.rules.WorkshopRules;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.Housing;
import ua.vilnahramota.core.state.Progress;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.core.state.Workshop;

import java.util.Set;
import java.util.TreeSet;

/**
 * Усе, що змінює стан історії (TECH_SPEC 2.5). Застосовує подію лише StoryService.apply (2.6, правило 2).
 * Подія не перевіряє, чи дозволена дія: це робить той, хто її створює (правила в core/rules).
 */
public sealed interface StoryEvent {
    StoryState applyTo(StoryState state);

    /** Шкала отримує значення в межах 0–100. */
    record SetScale(Scale scale, int value) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withScales(ScaleRules.set(state.scales(), scale, value));
        }
    }

    /** Шкала змінюється на delta в межах 0–100. Ефект add_scale (TECH_SPEC 4.2). */
    record AddScale(Scale scale, int delta) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withScales(ScaleRules.add(state.scales(), scale, delta));
        }
    }

    /** Ставить або знімає прапорець. Ефект set_flag (TECH_SPEC 4.2). */
    record SetFlag(String flag, boolean value) implements StoryEvent {
        public SetFlag {
            if (flag == null || flag.isBlank()) throw new IllegalArgumentException("Flag name is empty");
        }

        @Override
        public StoryState applyTo(StoryState state) {
            Set<String> flags = new TreeSet<>(state.flags());
            if (value) {
                flags.add(flag);
            } else {
                flags.remove(flag);
            }
            return state.withFlags(flags);
        }
    }

    /** Кількість монет, не менша за нуль. */
    record SetCoins(int coins) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withPurse(state.purse().withCoins(Math.max(0, coins)));
        }
    }

    /**
     * Ефект add_coins (TECH_SPEC 4.2). Монет не стає менше за нуль.
     * Податки й штрафи, що переходять у борг, рахує Economy.charge.
     */
    record AddCoins(int delta) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            long coins = (long) state.purse().coins() + delta;
            return state.withPurse(state.purse().withCoins((int) Math.max(0, Math.min(Integer.MAX_VALUE, coins))));
        }
    }

    /** Вибір у провулку (TECH_SPEC 3.4, c3.alley). Наслідки для шкал дає контент, а не ця подія. */
    record ChooseAlley(Alley alley) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withCaseFile(state.caseFile().withAlley(alley));
        }
    }

    /** Вільна грамота «Ніхто, вільний» (сценарій, розділ 4). Ефект grant_charter (TECH_SPEC 4.2). */
    record GrantCharter() implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return state.withHousing(state.housing().withCharter());
        }
    }

    /**
     * Нова адреса в книзі. Із нею лічильник ранків без адреси обнуляється.
     * У родині Тимоша терпіння Ганни стартує за вироком, а після виїзду знову стає NO_PATIENCE.
     */
    record SetAddress(Address address) implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            Housing housing = state.housing();
            if (housing.address() == address) {
                return state;
            }
            Scales scales = state.scales();
            if (address == Address.FAMILY) {
                scales = scales.with(Scale.PATIENCE_HANNA, AddressRules.familyStartPatience(state.caseFile()));
            } else if (housing.address() == Address.FAMILY) {
                scales = scales.with(Scale.PATIENCE_HANNA, Scales.NO_PATIENCE);
            }
            int daysWithout = address == Address.NONE ? housing.daysWithout() : 0;
            return state.withHousing(housing.withAddress(address, daysWithout)).withScales(scales);
        }
    }

    /** Наступний етап майстерні, найбільше третій. Кожен новий етап додає гнів барона. */
    record AdvanceWorkshop() implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            Workshop workshop = state.workshop();
            if (!WorkshopRules.canAdvance(workshop.stage())) {
                return state;
            }
            Scales scales = ScaleRules.add(state.scales(), Scale.ANGER_BARON, WorkshopRules.ANGER_PER_STAGE);
            return state.withWorkshop(workshop.withStage(workshop.stage() + 1)).withScales(scales);
        }
    }

    /** Перехід до вузла без умов. Лише для /vg goto: справжні переходи робить машина станів (TECH_SPEC 3.4). */
    record GoTo(String node) implements StoryEvent {
        public GoTo {
            if (node == null || !Progress.isKnownNode(node)) throw new IllegalArgumentException("Unknown node: " + node);
        }

        @Override
        public StoryState applyTo(StoryState state) {
            int chapter = Progress.chapterOf(node);
            Progress progress = state.progress();
            return state.withProgress(progress.withNode(node, chapter < 0 ? progress.chapter() : chapter));
        }
    }

    /** Стан нової гри. */
    record Reset() implements StoryEvent {
        @Override
        public StoryState applyTo(StoryState state) {
            return StoryState.initial();
        }
    }
}
