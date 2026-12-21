package ua.vilnahramota.core.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Хід однієї розмови (TECH_SPEC 4.2, 7.3) без Minecraft: на якому вузлі гравець, які варіанти він бачить,
 * куди веде «далі» чи вибір і які ефекти треба виконати. Ефекти виконує й вигляд шле сервер (DialogueService).
 *
 * Порядок ефектів: спершу ефекти вибраного варіанта, потім ефекти вузла, у який він веде.
 * Так умови варіантів наступного вузла вже бачать зміни.
 */
public final class DialogueSession {
    private final Dialogue dialogue;
    private String node;
    private boolean closed;

    public DialogueSession(Dialogue dialogue) {
        this(dialogue, dialogue.start());
    }

    /** Відновлення сцени не повинно повторно виконувати ефекти показаної репліки. */
    public DialogueSession(Dialogue dialogue, String node) {
        this.dialogue = dialogue;
        this.node = node;
    }

    /** Що сталося після дії гравця. */
    public record Step(boolean accepted, boolean closed, List<Effect> effects, String problem) {
        public Step {
            effects = List.copyOf(effects);
        }

        static Step moved(List<Effect> effects) {
            return new Step(true, false, effects, "");
        }

        static Step close(List<Effect> effects) {
            return new Step(true, true, effects, "");
        }

        static Step rejected(String problem) {
            return new Step(false, false, List.of(), problem);
        }
    }

    public Dialogue dialogue() {
        return dialogue;
    }

    /** Назва поточного вузла. */
    public String nodeId() {
        return node;
    }

    /** Поточний вузол; порожньо, якщо його немає в діалозі (checkContent цього не пропускає). */
    public Optional<Dialogue.Node> node() {
        return Optional.ofNullable(dialogue.nodes().get(node));
    }

    public boolean closed() {
        return closed;
    }

    /** Ефекти першого вузла. Їх виконують, перш ніж його показати. */
    public List<Effect> start() {
        return node().map(Dialogue.Node::effects).orElse(List.of());
    }

    /** Номери варіантів поточного вузла (від 0), які гравець зараз бачить: без "if" або з умовою, що виконується. */
    public List<Integer> visibleChoices(Condition.Context context) {
        List<Integer> visible = new ArrayList<>();
        List<Dialogue.Choice> choices = node().map(Dialogue.Node::choices).orElse(List.of());
        for (int index = 0; index < choices.size(); index++) {
            if (visible(choices.get(index), context)) {
                visible.add(index);
            }
        }
        return visible;
    }

    /** «Далі» на репліці: перехід у next, а на останній репліці (end) кінець розмови. */
    public Step next() {
        if (closed) {
            return Step.rejected("розмову вже закінчено");
        }
        Optional<Dialogue.Node> current = node();
        if (current.isEmpty()) {
            closed = true;
            return Step.close(List.of());
        }
        if (!current.get().choices().isEmpty()) {
            return Step.rejected("у вузлі " + node + " треба вибрати варіант");
        }
        Optional<String> next = current.get().next();
        if (current.get().end() || next.isEmpty()) {
            closed = true;
            return Step.close(List.of());
        }
        return moveTo(next.get(), List.of());
    }

    /** Вибір варіанта з номером index (від 0) у поточному вузлі. Прихований варіант вибрати не можна. */
    public Step choose(int index, Condition.Context context) {
        if (closed) {
            return Step.rejected("розмову вже закінчено");
        }
        List<Dialogue.Choice> choices = node().map(Dialogue.Node::choices).orElse(List.of());
        if (choices.isEmpty()) {
            return Step.rejected("у вузлі " + node + " немає варіантів");
        }
        if (index < 0 || index >= choices.size()) {
            return Step.rejected("у вузлі " + node + " немає варіанта " + index);
        }
        Dialogue.Choice choice = choices.get(index);
        if (!visible(choice, context)) {
            return Step.rejected("варіант " + index + " у вузлі " + node + " зараз прихований");
        }
        if (choice.end() || choice.next().isEmpty()) {
            closed = true;
            return Step.close(choice.effects());
        }
        return moveTo(choice.next().get(), choice.effects());
    }

    private Step moveTo(String next, List<Effect> before) {
        Dialogue.Node target = dialogue.nodes().get(next);
        if (target == null) {
            closed = true;
            return Step.close(before);
        }
        node = next;
        List<Effect> effects = new ArrayList<>(before);
        effects.addAll(target.effects());
        return Step.moved(effects);
    }

    private static boolean visible(Dialogue.Choice choice, Condition.Context context) {
        return choice.condition().map(condition -> condition.test(context)).orElse(true);
    }
}
