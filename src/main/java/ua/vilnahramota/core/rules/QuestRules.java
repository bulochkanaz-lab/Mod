package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.content.Quest.Objective;
import ua.vilnahramota.core.state.QuestState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Завдання (TECH_SPEC 4.3): які цілі вже можна виконувати, яка з них мета на HUD (7.2),
 * як рахується прогрес і коли завдання виконано.
 *
 * Стан завдання — QuestState з 3.2: status (active, done, declined), stage (скільки цілей уже виконано)
 * і done (прогрес за назвою цілі, наприклад "slabs": 2 з 6).
 */
public final class QuestRules {
    private QuestRules() {
    }

    public static boolean active(QuestState state) {
        return state != null && QuestState.ACTIVE.equals(state.status());
    }

    public static int progress(QuestState state, Objective objective) {
        return state.done().getOrDefault(objective.id(), 0);
    }

    public static boolean finished(QuestState state, Objective objective) {
        return progress(state, objective) >= objective.needed();
    }

    /** Цілі, які можна виконувати зараз: ще не виконані, а всі цілі з after уже виконані. */
    public static List<Objective> available(Quest quest, QuestState state) {
        List<Objective> available = new ArrayList<>();
        if (!active(state)) {
            return available;
        }
        for (Objective objective : quest.objectives()) {
            if (!finished(state, objective) && objective.after().stream().allMatch(after -> finished(quest, state, after))) {
                available.add(objective);
            }
        }
        return available;
    }

    /** Мета для HUD (TECH_SPEC 7.2: «одна мета зліва»): перша доступна ціль. */
    public static Optional<Objective> goal(Quest quest, QuestState state) {
        return available(quest, state).stream().findFirst();
    }

    /** Усі цілі виконано. */
    public static boolean complete(Quest quest, QuestState state) {
        return quest.objectives().stream().allMatch(objective -> finished(state, objective));
    }

    /** Додає прогрес цілі, не більше потрібного. Неактивне завдання й недоступна ціль не змінюються. */
    public static QuestState advance(Quest quest, QuestState state, String objectiveId, int amount) {
        Optional<Objective> objective = availableObjective(quest, state, objectiveId);
        if (objective.isEmpty() || amount <= 0) {
            return state;
        }
        return withProgress(quest, state, objective.get(), progress(state, objective.get()) + amount);
    }

    /**
     * Ставить прогрес цілі. Так рахується collect: скільки речей зараз у гравця. Виконану ціль не чіпає,
     * тож викинута потім річ не скасовує зробленого.
     */
    public static QuestState setProgress(Quest quest, QuestState state, String objectiveId, int value) {
        Optional<Objective> objective = availableObjective(quest, state, objectiveId);
        if (objective.isEmpty()) {
            return state;
        }
        return withProgress(quest, state, objective.get(), Math.max(0, value));
    }

    /** Завдання виконано: статус done. Нагороди on_complete видає сервер. */
    public static QuestState finish(QuestState state) {
        return new QuestState(QuestState.DONE, state.stage(), state.done());
    }

    /** Відмова від завдання, якщо can_decline (TECH_SPEC 3.4). Інакше стан не змінюється. */
    public static QuestState decline(Quest quest, QuestState state) {
        if (!quest.canDecline() || !active(state)) {
            return state;
        }
        return new QuestState(QuestState.DECLINED, state.stage(), state.done());
    }

    private static Optional<Objective> availableObjective(Quest quest, QuestState state, String objectiveId) {
        return available(quest, state).stream().filter(objective -> objective.id().equals(objectiveId)).findFirst();
    }

    private static QuestState withProgress(Quest quest, QuestState state, Objective objective, int value) {
        int capped = Math.min(value, objective.needed());
        if (capped == progress(state, objective)) {
            return state;
        }
        Map<String, Integer> done = new TreeMap<>(state.done());
        done.put(objective.id(), capped);
        QuestState next = new QuestState(state.status(), 0, done);
        int stage = (int) quest.objectives().stream().filter(o -> finished(next, o)).count();
        return new QuestState(state.status(), stage, done);
    }

    /** Ціль з after виконана. Невідома ціль блокує: такі посилання не пропускає checkContent. */
    private static boolean finished(Quest quest, QuestState state, String id) {
        return quest.objectives().stream().anyMatch(objective -> objective.id().equals(id) && finished(state, objective));
    }
}
