package ua.vilnahramota.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.network.SleepForecast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Прогноз перед сном (TECH_SPEC 3.5): що станеться вранці, і кнопки «Спати», «Зачекати», «Скасувати».
 * Уранці ліжко питає «Завершити день раніше?». Небезпечний рядок червоний і має позначку «!»,
 * тож його видно не лише кольором (7.7), а сон тоді треба підтвердити другим натисканням.
 */
public final class SleepScreen extends Screen {
    private static final int PANEL_WIDTH = 300;
    private static final int PAD = 10;
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 4;

    private static final int BACKGROUND = 0xD0101010;
    private static final int BORDER = 0xFF6B5A44;
    private static final int TITLE = 0xFFFFD27F;
    private static final int SUBTITLE = 0xFFA0A0A0;
    private static final int TEXT = 0xFFE0E0E0;
    private static final int DANGER = 0xFFFF5555;

    private final SleepForecast forecast;
    /** Прогноз небезпечний, і гравець уже раз натиснув «Спати попри все». */
    private boolean armed;
    private Button sleep;
    private final List<Row> rows = new ArrayList<>();
    private int panelLeft, panelTop, panelWidth, panelHeight;

    /** Рядок на екрані: перший рядок кожного пункту має позначку. */
    private record Row(FormattedCharSequence text, boolean danger, boolean first) {
    }

    SleepScreen(SleepForecast forecast) {
        super(Component.translatable(forecast.phase() == Phase.MORNING ? "vg.sleep.title.early" : "vg.sleep.title"));
        this.forecast = forecast;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(PANEL_WIDTH, width - 20);
        int inner = panelWidth - 2 * PAD;
        rows.clear();
        forecast.lines().stream().sorted(CalendarRules.DANGER_FIRST).forEach(line -> {
            List<FormattedCharSequence> parts = font.split(text(line), inner - 10);
            for (int i = 0; i < parts.size(); i++) {
                rows.add(new Row(parts.get(i), line.danger(), i == 0));
            }
        });
        int lineHeight = font.lineHeight + 2;
        panelHeight = PAD + 2 * lineHeight + GAP + rows.size() * lineHeight + 2 * GAP + 2 * BUTTON_HEIGHT + GAP + PAD;
        panelLeft = (width - panelWidth) / 2;
        panelTop = Math.max(8, (height - panelHeight) / 2);

        int buttonsTop = panelTop + panelHeight - PAD - 2 * BUTTON_HEIGHT - GAP;
        int left = panelLeft + PAD;
        sleep = addRenderableWidget(Button.builder(sleepLabel(), button -> confirm())
                .bounds(left, buttonsTop, inner, BUTTON_HEIGHT).build());
        int secondRow = buttonsTop + BUTTON_HEIGHT + GAP;
        if (CalendarRules.canWait(forecast.phase())) {
            int half = (inner - GAP) / 2;
            String wait = forecast.phase() == Phase.MORNING ? "vg.sleep.wait.evening" : "vg.sleep.wait.night";
            addRenderableWidget(Button.builder(Component.translatable(wait), button -> {
                ClientStory.waitPhase();
                onClose();
            }).bounds(left, secondRow, half, BUTTON_HEIGHT).build());
            addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                    .bounds(left + half + GAP, secondRow, inner - half - GAP, BUTTON_HEIGHT).build());
        } else {
            addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                    .bounds(left, secondRow, inner, BUTTON_HEIGHT).build());
        }
    }

    private Component sleepLabel() {
        if (forecast.danger()) {
            return Component.translatable(armed ? "vg.sleep.confirm" : "vg.sleep.anyway");
        }
        return Component.translatable(forecast.phase() == Phase.MORNING ? "vg.sleep.early" : "vg.sleep.sleep");
    }

    /** Небезпечний прогноз просить друге натискання: перше лише змінює напис кнопки. */
    private void confirm() {
        if (forecast.danger() && !armed) {
            armed = true;
            sleep.setMessage(sleepLabel());
            return;
        }
        ClientStory.sleep(forecast.danger());
        onClose();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, BACKGROUND);
        graphics.renderOutline(panelLeft, panelTop, panelWidth, panelHeight, BORDER);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int lineHeight = font.lineHeight + 2;
        int left = panelLeft + PAD;
        int y = panelTop + PAD;
        graphics.drawString(font, title, left, y, TITLE);
        y += lineHeight;
        Component now = Component.translatable("vg.hud.day", forecast.day()).append(" · ")
                .append(Component.translatable("vg.hud.phase." + forecast.phase().name().toLowerCase(Locale.ROOT)));
        graphics.drawString(font, Component.translatable("vg.sleep.now", now), left, y, SUBTITLE);
        y += lineHeight + GAP;
        for (Row row : rows) {
            int color = row.danger() ? DANGER : TEXT;
            if (row.first()) {
                graphics.drawString(font, row.danger() ? "!" : "·", left, y, color);
            }
            graphics.drawString(font, row.text(), left + 10, y, color);
            y += lineHeight;
        }
    }

    /** Текст рядка прогнозу. Аргумент — ключ назви (дедлайн), якщо такий ключ є, інакше число. */
    static Component text(CalendarRules.Line line) {
        Object[] args = line.args().stream().map(SleepScreen::argument).toArray();
        return Component.translatable(line.key(), args);
    }

    private static Object argument(String arg) {
        if (I18n.exists(arg)) {
            return Component.translatable(arg);
        }
        if (arg.startsWith("vg.deadline.")) {
            return Component.translatable("vg.deadline.generic");
        }
        return arg;
    }
}
