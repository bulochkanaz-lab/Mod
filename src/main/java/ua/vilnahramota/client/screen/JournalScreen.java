package ua.vilnahramota.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;
import ua.vilnahramota.client.hud.QuestHints;
import ua.vilnahramota.client.hud.QuestHud;
import ua.vilnahramota.client.render.ClientScene;
import ua.vilnahramota.client.world.ClientCheckpoints;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.QuestState;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.network.JournalPage;
import ua.vilnahramota.network.JournalPage.QuestEntry;
import ua.vilnahramota.server.story.Checkpoints;

import java.util.List;
import java.util.Locale;

import static net.minecraft.network.chat.Component.translatable;

/**
 * Записник М7. Кожна зміна завдань чекає підтвердження від сервера.
 * М8: вкладка «Точки» (TECH_SPEC 7.4): повернення до сну чи початку розділу й «Зачекати».
 */
public final class JournalScreen extends Screen {
    private static final int INK = 0xff29221f, GOLD = 0xfff6cb80, PAPER = 0xfff1e2bf, MUTED = 0xff725e49;
    private static final List<String> GROUPS = List.of(QuestState.ACTIVE, QuestState.DONE, QuestState.DECLINED);
    private static final ItemStack BOOK = new ItemStack(Items.WRITABLE_BOOK);
    /** Висота рядка точки повернення у вкладці «Точки». */
    private static final int POINT_ROW = 28;
    private int left, top, w, h, scroll, maxScroll, index, version;
    private String group = QuestState.ACTIVE;
    private boolean people, points, confirm;
    private List<Checkpoints.Info> pointList = List.of();
    /** Точка, повернення до якої гравець натиснув і ще не підтвердив. */
    private Checkpoints.Kind confirmPoint;
    private List<QuestEntry> entries = List.of();
    private QuestEntry selected;

    public JournalScreen() {
        super(translatable("vg.journal"));
        version = ClientStory.journalVersion();
        ClientStory.openJournal();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (ClientScene.active()) {
            onClose();
        } else if (version != ClientStory.journalVersion()) {
            version = ClientStory.journalVersion();
            entries = ClientStory.journal().map(JournalPage::quests).orElse(List.of());
            refresh();
        }
    }

    private List<QuestEntry> group(String name) {
        return entries.stream().filter(q -> q.status().equals(name)).toList();
    }

    private void refresh() {
        scroll = 0;
        confirm = false;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        w = Math.min(width - 16, 414);
        h = Math.min(height - 16, 252);
        left = (width - w) / 2;
        top = (height - h) / 2;
        button(w - 270, 8, 80, translatable("vg.journal.tasks"), !people && !points, () -> { people = false; points = false; refresh(); });
        button(w - 187, 8, 72, translatable("vg.journal.people"), people, () -> { people = true; points = false; refresh(); });
        button(w - 112, 8, 76, translatable("vg.journal.points"), points, () -> {
            points = true;
            people = false;
            pointList = ClientCheckpoints.list();
            confirmPoint = null;
            refresh();
        });
        button(w - 31, 8, 22, translatable("vg.journal.close"), false, this::onClose);
        if (people) return;
        if (points) {
            pointWidgets();
            return;
        }

        int tab = (w - 20) / 3;
        for (int i = 0; i < GROUPS.size(); i++) {
            String name = GROUPS.get(i);
            button(10 + i * tab, 39, tab - 2, translatable("vg.journal." + name, group(name).size()),
                    name.equals(group), () -> { group = name; index = 0; refresh(); });
        }
        var quests = group(group);
        index = Math.min(index, Math.max(0, quests.size() - 1));
        selected = quests.isEmpty() ? null : quests.get(index);
        if (quests.size() > 1) {
            button(w - 76, 66, 18, Component.literal("‹"), false, () -> { index = Math.floorMod(index - 1, quests.size()); refresh(); });
            button(w - 30, 66, 18, Component.literal("›"), false, () -> { index = (index + 1) % quests.size(); refresh(); });
        }
        var hints = translatable("vg.hints." + QuestHints.MODE.get().name().toLowerCase(Locale.ROOT));
        button(10, h - 29, w - 20, translatable("vg.hints", hints), false, () -> {
            QuestHints.cycle();
            QuestHud.requestPathOff();
            refresh();
        });
        if (selected == null || !QuestState.ACTIVE.equals(group)) return;
        int half = (w - 24) / 2;
        button(10, h - 58, half, translatable(confirm ? "vg.journal.cancel" : "vg.journal.path"), true, () -> {
            if (confirm) { refresh(); return; }
            QuestHud.requestPath(selected.id());
            onClose();
        });
        if (selected.canDecline()) {
            button(14 + half, h - 58, half, translatable(confirm ? "vg.journal.confirm" : "vg.journal.decline"), false, () -> {
                if (confirm) {
                    ClientStory.decline(selected.id());
                    group = QuestState.DECLINED;
                    index = 0;
                    refresh();
                } else {
                    confirm = true;
                    rebuildWidgets();
                }
            });
        }
    }

    /** «Зачекати» (3.5) і кнопки повернення. Повернення просить підтвердження, бо після нього цей день минає. */
    private void pointWidgets() {
        var state = ClientStory.snapshot().orElse(null);
        if (state != null && CalendarRules.storyTime(state.chapter()) && CalendarRules.canWait(state.phase())) {
            String wait = state.phase() == Phase.MORNING ? "vg.sleep.wait.evening" : "vg.sleep.wait.night";
            button(w - 150, 40, 140, translatable(wait), false, () -> {
                ClientStory.waitPhase();
                onClose();
            });
        }
        int y = 70;
        for (var info : pointList) {
            Checkpoints.Kind kind = info.kind();
            if (kind == confirmPoint) {
                button(w - 172, y + 3, 104, translatable("vg.points.confirm"), true, () -> ClientCheckpoints.restore(kind));
                button(w - 64, y + 3, 54, translatable("vg.points.cancel"), false, () -> { confirmPoint = null; rebuildWidgets(); });
            } else {
                button(w - 110, y + 3, 100, translatable("vg.points.back"), false, () -> { confirmPoint = kind; rebuildWidgets(); });
            }
            y += POINT_ROW;
        }
    }

    private void button(int x, int y, int width, Component text, boolean marked, Runnable action) {
        addRenderableWidget(new AbstractButton(left + x, top + y, width, 19, text) {
            @Override public void onPress() { action.run(); }
            @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }

            @Override
            protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                int x = getX(), y = getY();
                boolean hover = isHoveredOrFocused();
                g.fill(x, y, x + getWidth(), y + getHeight(), hover ? 0xff805331 : marked ? 0xff36584b : 0xff473933);
                if (marked || hover) g.fill(x, y + 17, x + getWidth(), y + 19, GOLD);
                g.drawString(font, getMessage(), x + (getWidth() - font.width(getMessage())) / 2, y + 5,
                        hover || marked ? 0xffffffff : PAPER, false);
            }
        });
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0x850d0e13);
        g.fill(left - 2, top - 2, left + w + 2, top + h + 2, INK);
        g.fill(left, top, left + w, top + h, PAPER);
        g.fill(left, top, left + w, top + 34, INK);
        g.fill(left, top + 33, left + w, top + 34, GOLD);
        g.renderItem(BOOK, left + 10, top + 9);
        g.drawString(font, title, left + 32, top + 13, GOLD, false);
        if (people) {
            people(g);
        } else if (points) {
            points(g);
        } else if (selected == null) {
            g.drawCenteredString(font, translatable("vg.journal.empty"), left + w / 2, top + h / 2, MUTED);
        } else {
            task(g);
        }
    }

    private void task(GuiGraphics g) {
        int x = left + 17;
        int count = group(group).size();
        if (count > 1) {
            g.drawString(font, (index + 1) + "/" + count, left + w - 52, top + 71, MUTED, false);
        }
        var chapter = translatable("vg.journal.chapter", selected.chapter());
        g.drawString(font, chapter, x, top + 68, MUTED, false);
        if (selected.halfDay()) {
            // Дія на пів дня має пісочний годинник ще до початку (3.5).
            g.drawString(font, translatable("vg.halfday"), x + font.width(chapter) + 10, top + 68, MUTED, false);
        }
        g.drawString(font, translatable(selected.title()), x, top + 82, INK, false);
        g.fill(x, top + 95, left + w - 17, top + 96, 0xffbda886);
        int start = top + 100;
        int end = top + h - (QuestState.ACTIVE.equals(group) ? 62 : 34);
        g.enableScissor(x, start, left + w - 13, end);
        int y = start + 3 - scroll;
        for (var obj : selected.objectives()) {
            boolean done = obj.done() >= obj.needed();
            int color = done ? 0xff286148 : obj.available() ? INK : MUTED;
            g.drawString(font, done ? "✓" : obj.available() ? "◆" : "·", x, y, color, false);
            var text = QuestHud.objective(obj.text(), obj.done(), obj.needed());
            for (var line : font.split(text, w - 54)) {
                g.drawString(font, line, x + 14, y, color, false);
                y += 12;
            }
            y += 4;
        }
        endScroll(g, start, end, y);
    }

    /** Сьогодні, «Зачекати» й точки повернення: вид, день, фаза, розділ і розмір. */
    private void points(GuiGraphics g) {
        int x = left + 16;
        var state = ClientStory.snapshot().orElse(null);
        if (state != null) {
            var now = translatable("vg.hud.day", state.day()).append(" · ")
                    .append(translatable("vg.hud.phase." + state.phase().name().toLowerCase(Locale.ROOT)));
            g.drawString(font, translatable("vg.points.now", now), x, top + 46, INK, false);
            if (CalendarRules.storyTime(state.chapter()) && !CalendarRules.canWait(state.phase())) {
                var night = translatable("vg.points.night");
                g.drawString(font, night, left + w - 10 - font.width(night), top + 46, MUTED, false);
            }
        }
        g.fill(x, top + 62, left + w - 16, top + 63, 0xffbda886);
        int y = top + 70;
        if (pointList.isEmpty()) {
            g.drawString(font, translatable("vg.points.empty"), x, y + 6, MUTED, false);
            y += POINT_ROW;
        }
        for (var info : pointList) {
            g.drawString(font, translatable("vg.points.kind." + info.kind().id), x, y + 3, INK, false);
            var phase = translatable("vg.hud.phase." + info.phase().name().toLowerCase(Locale.ROOT));
            String size = String.format(Locale.ROOT, "%.1f", info.bytes() / 1048576.0);
            g.drawString(font, translatable("vg.points.info", info.day(), phase, info.chapter(), size), x, y + 14, MUTED, false);
            y += POINT_ROW;
        }
        for (var line : font.split(translatable("vg.points.note"), w - 32)) {
            g.drawString(font, line, x, y + 4, MUTED, false);
            y += 11;
        }
    }

    private void people(GuiGraphics g) {
        var state = ClientStory.snapshot().orElse(null);
        if (state == null) return;
        int start = top + 39, end = top + h - 6;
        g.enableScissor(left + 8, start, left + w - 8, end);
        int y = start + 5 - scroll;
        y = scale(g, y, "trust_zlata", state.trustZlata(), 0xff397359);
        y = scale(g, y, "respect_city", state.respectCity(), 0xff3e627c);
        y = scale(g, y, "patience_hanna", state.patienceHanna(), 0xffa06a38);
        y = scale(g, y, "anger_baron", state.angerBaron(), 0xffa33f31);
        endScroll(g, start, end, y - 7);
    }

    private int scale(GuiGraphics g, int y, String id, int value, int color) {
        int x = left + 16, barWidth = w - 32;
        var amount = value == Scales.NO_PATIENCE ? translatable("vg.journal.away") : translatable("vg.journal.score", value);
        g.drawString(font, translatable("vg.scale." + id), x, y, INK, false);
        g.drawString(font, amount, x + barWidth - font.width(amount), y, color, false);
        g.fill(x, y + 12, x + barWidth, y + 15, 0xffcfbb96);
        if (value > 0) g.fill(x, y + 12, x + barWidth * value / 100, y + 15, color);
        y += 20;
        for (var line : font.split(translatable("vg.journal." + id), barWidth)) {
            g.drawString(font, line, x, y, MUTED, false);
            y += 11;
        }
        return y + 9;
    }

    private void endScroll(GuiGraphics g, int start, int end, int y) {
        g.disableScissor();
        maxScroll = Math.max(0, y + scroll - end);
        scroll = Math.min(maxScroll, scroll);
        if (maxScroll > 0) {
            int thumb = start + (end - start - 12) * scroll / maxScroll;
            g.fill(left + w - 8, start, left + w - 6, end, 0xffd3bf9a);
            g.fill(left + w - 8, thumb, left + w - 6, thumb + 12, MUTED);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Math.clamp(scroll - (int) Math.signum(dy) * 20, 0, maxScroll);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (QuestHud.JOURNAL.matches(key, scan)) { onClose(); return true; }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) {
            return mouseScrolled(0, 0, 0, key == GLFW.GLFW_KEY_PAGE_DOWN ? -1 : 1);
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
