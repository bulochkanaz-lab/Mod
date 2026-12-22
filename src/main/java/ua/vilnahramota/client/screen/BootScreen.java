package ua.vilnahramota.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Чобіт (сценарій, розділ 1): герой здався й по дорозі до міста може сховати в чоботі один предмет.
 * Гравець натискає на предмет зі свого інвентарю або «Нічого не ховати». Решту речей заберуть.
 * Без миші: стрілки вибирають предмет, Enter чи пробіл ховають його (TECH_SPEC 7.7).
 * Esc вікно не закриває: вибір треба зробити явно.
 */
public final class BootScreen extends Screen {
    private static final int COLUMNS = 9;
    private static final int CELL = 20;
    private static final int PAD = 10;
    private static final int BACKGROUND = 0xD0101010;
    private static final int BORDER = 0xFF6B5A44;
    private static final int TITLE = 0xFFFFD27F;
    private static final int TEXT = 0xFFE0E0E0;
    private static final int SLOT = 0xFF2A2420;
    private static final int SLOT_HOVER = 0xFF805331;

    /** Непорожні слоти інвентарю: гаряча панель, решта кишень, броня, друга рука. */
    private final List<Integer> slots = new ArrayList<>();
    private int left, top, panelWidth, panelHeight, gridTop;
    /** Предмет, вибраний стрілками, або -1. */
    private int selected = -1;
    private boolean sent;

    BootScreen() {
        super(Component.translatable("vg.boot.title"));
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
        slots.clear();
        Inventory inventory = minecraft.player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (!inventory.getItem(slot).isEmpty()) {
                slots.add(slot);
            }
        }
        int rows = Math.max(1, (slots.size() + COLUMNS - 1) / COLUMNS);
        int lineHeight = font.lineHeight + 2;
        int text = Math.max(font.width(title), Math.max(font.width(Component.translatable("vg.boot.hint")),
                font.width(Component.translatable("vg.boot.keys"))));
        panelWidth = Math.min(width - 16, Math.max(COLUMNS * CELL, text) + 2 * PAD);
        panelHeight = PAD + 3 * lineHeight + 4 + rows * CELL + 8 + 20 + PAD;
        left = (width - panelWidth) / 2;
        top = Math.max(8, (height - panelHeight) / 2);
        gridTop = top + PAD + 3 * lineHeight + 4;
        selected = Math.min(selected, slots.size() - 1);
        addRenderableWidget(Button.builder(Component.translatable("vg.boot.none"), button -> choose(-1))
                .bounds(left + PAD, top + panelHeight - PAD - 20, panelWidth - 2 * PAD, 20).build());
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
        graphics.drawString(font, Component.translatable("vg.boot.hint"), left + PAD, top + PAD + lineHeight, TEXT);
        graphics.drawString(font, Component.translatable("vg.boot.keys"), left + PAD, top + PAD + 2 * lineHeight, TEXT);
        Inventory inventory = minecraft.player.getInventory();
        if (slots.isEmpty()) {
            graphics.drawString(font, Component.translatable("vg.boot.empty"), left + PAD, gridTop + 6, TEXT);
            return;
        }
        ItemStack hovered = ItemStack.EMPTY;
        for (int i = 0; i < slots.size(); i++) {
            int x = cellX(i), y = cellY(i);
            ItemStack stack = inventory.getItem(slots.get(i));
            boolean hover = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
            graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, hover || i == selected ? SLOT_HOVER : SLOT);
            if (i == selected) {
                graphics.renderOutline(x, y, CELL, CELL, TITLE);
            }
            graphics.renderItem(stack, x + 2, y + 2);
            graphics.renderItemDecorations(font, stack, x + 2, y + 2);
            if (hover) {
                hovered = stack;
            }
        }
        if (!hovered.isEmpty()) {
            graphics.renderTooltip(font, hovered, mouseX, mouseY);
        } else if (selected >= 0) {
            // Назва вибраного предмета видна не лише рамкою (7.7).
            graphics.renderTooltip(font, inventory.getItem(slots.get(selected)), cellX(selected) + CELL, cellY(selected) + CELL);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (int i = 0; i < slots.size(); i++) {
            int x = cellX(i), y = cellY(i);
            if (mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL) {
                choose(slots.get(i));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (!slots.isEmpty()) {
            int move = switch (key) {
                case GLFW.GLFW_KEY_LEFT -> -1;
                case GLFW.GLFW_KEY_RIGHT -> 1;
                case GLFW.GLFW_KEY_UP -> -COLUMNS;
                case GLFW.GLFW_KEY_DOWN -> COLUMNS;
                default -> 0;
            };
            if (move != 0) {
                selected = selected < 0 ? 0 : Math.clamp(selected + move, 0, slots.size() - 1);
                return true;
            }
            if (selected >= 0 && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE)) {
                choose(slots.get(selected));
                return true;
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private int cellX(int index) {
        return left + PAD + (index % COLUMNS) * CELL;
    }

    private int cellY(int index) {
        return gridTop + (index / COLUMNS) * CELL;
    }

    private void choose(int slot) {
        if (!sent) {
            sent = true;
            ClientStory.boot(slot);
        }
        onClose();
    }
}
