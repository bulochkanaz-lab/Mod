package ua.vilnahramota.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import ua.vilnahramota.network.DialogueChoice;
import ua.vilnahramota.network.DialogueView;

import java.util.ArrayList;
import java.util.List;

/**
 * Вікно розмови (TECH_SPEC 7.3): портрет, мовець, репліка, до чотирьох варіантів, підказка клавіш.
 * Пробіл: далі; 1–4: відповідь; H: що вже сказали (7.7). Світ за вікном видно й він не стоїть на паузі.
 * Esc відкриває меню паузи, а після нього розмова повертається (ClientDialogue).
 */
public final class DialogueScreen extends Screen {
    /** Друк літер: стільки символів за тік (налаштування швидкості з TECH_SPEC 7.7 з'явиться разом із конфігом клієнта). */
    private static final int CHARS_PER_TICK = 2;
    private static final int PANEL_WIDTH = 400;
    private static final int PAD = 8;
    private static final int PORTRAIT = 48;
    private static final int BOTTOM_MARGIN = 34;

    private static final int BACKGROUND = 0xD0101010;
    private static final int BORDER = 0xFF6B5A44;
    private static final int MAJOR_BORDER = 0xFFE0B040;
    private static final int SPEAKER = 0xFFFFD27F;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int CHOICE = 0xFFE0E0E0;
    private static final int CHOICE_HOVER = 0xFFFFFF55;
    private static final int HINT = 0xFFA0A0A0;

    private DialogueView view;
    private int typedTicks;
    private boolean showHistory;
    /** Рядки варіантів на екрані: номер варіанта у вузлі та межі по вертикалі, щоб клік влучав. */
    private final List<ChoiceArea> choiceAreas = new ArrayList<>();
    private int panelLeft, panelTop, panelRight, panelBottom;

    private record ChoiceArea(int index, int top, int bottom) {
    }

    DialogueScreen(DialogueView view) {
        super(Component.translatable("dialogue.title"));
        show(view);
    }

    /** Новий вузол тієї самої розмови. */
    void show(DialogueView next) {
        view = next;
        typedTicks = 0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void tick() {
        typedTicks++;
    }

    /** Без розмиття й затемнення: світ і NPC за вікном видно. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    // ---- Що показати ----

    /** Текст репліки. Якщо у вузлі лише варіанти, лишається остання сказана репліка, щоб було видно, на що відповідаєш. */
    private ClientDialogue.Line shownLine() {
        List<ClientDialogue.Line> history = ClientDialogue.history();
        for (int i = history.size() - 1; i >= 0; i--) {
            if (!history.get(i).answer()) {
                return history.get(i);
            }
        }
        return new ClientDialogue.Line("", Component.empty(), Component.empty(), false);
    }

    private String fullText() {
        ClientDialogue.Line line = shownLine();
        String text = line.text().getString();
        return text.isEmpty() || narration(line) ? text : "«" + text + "»";
    }

    /** М9: рядок без мовця — це оповідь («Писар питає ім'я»), а не чиїсь слова, тож лапок у нього немає. */
    private static boolean narration(ClientDialogue.Line line) {
        return line.speakerId().isEmpty() && !line.answer();
    }

    private boolean typed() {
        return view.text().isEmpty() || typedTicks * CHARS_PER_TICK >= fullText().length();
    }

    private String typedText() {
        String text = fullText();
        if (view.text().isEmpty()) {
            return text;
        }
        return text.substring(0, Math.min(text.length(), typedTicks * CHARS_PER_TICK));
    }

    // ---- Малювання ----

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        var shown = shownLine();
        boolean hasPortrait = !shown.speakerId().isEmpty();
        int panelWidth = Math.min(width - 20, PANEL_WIDTH);
        int textLeft = (width - panelWidth) / 2 + PAD + (hasPortrait ? PORTRAIT + PAD : 0);
        int textWidth = (width + panelWidth) / 2 - PAD - textLeft;

        Component speaker = shown.speaker();
        List<FormattedCharSequence> text = font.split(Component.literal(typedText()), textWidth);
        List<List<FormattedCharSequence>> choices = new ArrayList<>();
        if (typed()) {
            int number = 1;
            for (DialogueView.Option option : view.options()) {
                // Дія на пів дня має пісочний годинник ще до вибору (TECH_SPEC 3.5), не лише колір.
                String halfDay = option.halfDay() ? "  " + I18n.get("vg.halfday") : "";
                choices.add(font.split(Component.literal(number++ + "  " + I18n.get(option.text()) + halfDay), textWidth - 8));
            }
        }

        int lineHeight = font.lineHeight + 1;
        int height = PAD + (speaker.getString().isEmpty() ? 0 : lineHeight + 3) + text.size() * lineHeight;
        for (List<FormattedCharSequence> choice : choices) {
            height += 3 + choice.size() * lineHeight;
        }
        height += (choices.isEmpty() ? 4 : 6) + lineHeight + PAD;
        if (view.major()) {
            height += lineHeight + 2;
        }
        height = Math.max(height, hasPortrait ? PORTRAIT + 2 * PAD : 0);

        panelLeft = (width - panelWidth) / 2;
        panelRight = panelLeft + panelWidth;
        panelBottom = this.height - BOTTOM_MARGIN;
        panelTop = panelBottom - height;
        graphics.fill(panelLeft, panelTop, panelRight, panelBottom, BACKGROUND);
        graphics.renderOutline(panelLeft, panelTop, panelWidth, height, view.major() ? MAJOR_BORDER : BORDER);
        if (view.major()) {
            graphics.renderOutline(panelLeft + 1, panelTop + 1, panelWidth - 2, height - 2, MAJOR_BORDER);
        }

        if (hasPortrait) {
            int x = panelLeft + PAD;
            int y = panelTop + PAD;
            graphics.renderOutline(x - 1, y - 1, PORTRAIT + 2, PORTRAIT + 2, BORDER);
            ClientDialogue.portrait().render(graphics, shown.speakerId(), x, y, PORTRAIT, partialTick);
        }

        int y = panelTop + PAD;
        if (!speaker.getString().isEmpty()) {
            graphics.drawString(font, speaker, textLeft, y, SPEAKER);
            y += lineHeight + 3;
        }
        for (FormattedCharSequence line : text) {
            graphics.drawString(font, line, textLeft, y, TEXT);
            y += lineHeight;
        }

        choiceAreas.clear();
        if (view.major() && !choices.isEmpty()) {
            y += 2;
            graphics.drawString(font, Component.translatable("dialogue.major"), textLeft, y, MAJOR_BORDER);
            y += lineHeight;
        }
        for (int i = 0; i < choices.size(); i++) {
            List<FormattedCharSequence> lines = choices.get(i);
            int top = y + 3;
            int bottom = top + lines.size() * lineHeight;
            boolean hover = !ClientDialogue.waiting() && mouseX >= textLeft && mouseX < panelRight - PAD && mouseY >= top && mouseY < bottom;
            // Наведення видно не лише кольором, а й позначкою › (TECH_SPEC 7.7).
            if (hover) {
                graphics.drawString(font, "›", textLeft, top, CHOICE_HOVER);
            }
            int lineY = top;
            for (FormattedCharSequence line : lines) {
                graphics.drawString(font, line, textLeft + 8, lineY, hover ? CHOICE_HOVER : CHOICE);
                lineY += lineHeight;
            }
            choiceAreas.add(new ChoiceArea(view.options().get(i).index(), top, bottom));
            y = bottom;
        }

        Component hint = view.options().isEmpty()
                ? Component.translatable("dialogue.continue").append("    ").append(Component.translatable("dialogue.history"))
                : Component.translatable("dialogue.history");
        graphics.drawString(font, hint, textLeft, panelBottom - PAD - font.lineHeight, HINT);

        if (showHistory) {
            renderHistory(graphics, panelWidth);
        }
    }

    /** Що вже сказали (клавіша H): останні рядки, що влазять над вікном. */
    private void renderHistory(GuiGraphics graphics, int panelWidth) {
        int lineHeight = font.lineHeight + 1;
        int top = 12;
        int bottom = panelTop - 8;
        int innerWidth = panelWidth - 2 * PAD;
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (ClientDialogue.Line line : ClientDialogue.history()) {
            Component text = Component.empty();
            if (!line.speaker().getString().isEmpty()) {
                text = text.copy().append(line.speaker()).append(": ");
            }
            text = narration(line) ? text.copy().append(line.text())
                    : text.copy().append("«").append(line.text()).append("»");
            lines.addAll(font.split(text, innerWidth));
        }
        int fit = Math.max(0, (bottom - top - 2 * PAD - lineHeight - 4) / lineHeight);
        List<FormattedCharSequence> shown = lines.subList(Math.max(0, lines.size() - fit), lines.size());
        int height = 2 * PAD + lineHeight + 4 + shown.size() * lineHeight;
        int panelTopHistory = bottom - height;
        graphics.fill(panelLeft, panelTopHistory, panelRight, bottom, BACKGROUND);
        graphics.renderOutline(panelLeft, panelTopHistory, panelWidth, height, BORDER);
        int y = panelTopHistory + PAD;
        graphics.drawString(font, Component.translatable("dialogue.history.title"), panelLeft + PAD, y, SPEAKER);
        y += lineHeight + 4;
        for (FormattedCharSequence line : shown) {
            graphics.drawString(font, line, panelLeft + PAD, y, TEXT);
            y += lineHeight;
        }
    }

    // ---- Керування ----

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            // pauseGame працює тільки без активного екрана. Сесію збереже ClientDialogue.
            minecraft.setScreen(null);
            minecraft.pauseGame(false);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_H) {
            showHistory = !showHistory;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE) {
            next();
            return true;
        }
        int number = numberKey(keyCode);
        if (number > 0) {
            choose(number - 1);
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return true;
        }
        for (ChoiceArea area : choiceAreas) {
            if (mouseY >= area.top() && mouseY < area.bottom() && mouseX >= panelLeft && mouseX < panelRight) {
                if (!ClientDialogue.waiting()) {
                    ClientDialogue.answer(area.index());
                }
                return true;
            }
        }
        if (view.options().isEmpty() && mouseX >= panelLeft && mouseX < panelRight && mouseY >= panelTop && mouseY < panelBottom) {
            next();
        }
        return true;
    }

    /** Пробіл: спершу допечатати репліку, потім далі. У вузлі з варіантами пробіл нічого не вибирає. */
    private void next() {
        if (!typed()) {
            typedTicks = fullText().length();
            return;
        }
        if (view.options().isEmpty()) {
            ClientDialogue.answer(DialogueChoice.NEXT);
        }
    }

    /** Варіант за його місцем на екрані (0 — перший видимий). */
    private void choose(int position) {
        if (!typed() || position >= view.options().size()) {
            return;
        }
        ClientDialogue.answer(view.options().get(position).index());
    }

    private static int numberKey(int keyCode) {
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_4) {
            return keyCode - GLFW.GLFW_KEY_1 + 1;
        }
        if (keyCode >= GLFW.GLFW_KEY_KP_1 && keyCode <= GLFW.GLFW_KEY_KP_4) {
            return keyCode - GLFW.GLFW_KEY_KP_1 + 1;
        }
        return 0;
    }
}
