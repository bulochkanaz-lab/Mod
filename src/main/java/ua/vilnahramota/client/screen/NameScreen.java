package ua.vilnahramota.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ua.vilnahramota.network.HeroName;

/**
 * Писар питає ім'я (TECH_SPEC 3.4, c1.auction). Що б гравець не ввів, у книзі буде «Ніхто», а введене ім'я
 * повернеться у фіналі. Порожнє теж приймається: тоді герой назветься ніком гравця. Esc вікно не закриває.
 */
public final class NameScreen extends Screen {
    private static final int PANEL_WIDTH = 240;
    private static final int PAD = 10;
    private static final int BACKGROUND = 0xD0101010;
    private static final int BORDER = 0xFF6B5A44;
    private static final int TITLE = 0xFFFFD27F;
    private static final int TEXT = 0xFFA0A0A0;

    private EditBox field;
    private int left, top, panelWidth, panelHeight;
    private boolean sent;

    NameScreen() {
        super(Component.translatable("vg.name.title"));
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
    protected void init() {
        panelWidth = Math.min(PANEL_WIDTH, width - 20);
        int lineHeight = font.lineHeight + 2;
        panelHeight = PAD + 2 * lineHeight + 4 + 20 + 6 + 20 + PAD;
        left = (width - panelWidth) / 2;
        top = Math.max(8, (height - panelHeight) / 2);
        String typed = field == null ? "" : field.getValue();
        field = new EditBox(font, left + PAD, top + PAD + 2 * lineHeight + 4, panelWidth - 2 * PAD, 20, title);
        field.setMaxLength(HeroName.MAX_LENGTH);
        field.setValue(typed);
        addRenderableWidget(field);
        setInitialFocus(field);
        addRenderableWidget(Button.builder(Component.translatable("vg.name.done"), button -> submit())
                .bounds(left + PAD, top + panelHeight - PAD - 20, panelWidth - 2 * PAD, 20).build());
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            submit();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, BACKGROUND);
        graphics.renderOutline(left, top, panelWidth, panelHeight, BORDER);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int lineHeight = font.lineHeight + 2;
        graphics.drawString(font, title, left + PAD, top + PAD, TITLE);
        graphics.drawString(font, Component.translatable("vg.name.hint"), left + PAD, top + PAD + lineHeight, TEXT);
    }

    private void submit() {
        if (!sent) {
            sent = true;
            ClientStory.heroName(field.getValue());
        }
        onClose();
    }
}
