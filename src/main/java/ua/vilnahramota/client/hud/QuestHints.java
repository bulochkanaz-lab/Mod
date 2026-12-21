package ua.vilnahramota.client.hud;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Вподобання клієнта, спільне для його світів. */
public final class QuestHints {
    public enum Mode { DIRECTION, PATH, OFF }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<Mode> MODE;

    static {
        var builder = new ModConfigSpec.Builder();
        MODE = builder.defineEnum("questHints", Mode.DIRECTION);
        SPEC = builder.build();
    }

    private QuestHints() {}

    public static void cycle() {
        var modes = Mode.values();
        MODE.set(modes[(MODE.get().ordinal() + 1) % modes.length]);
        MODE.save();
    }
}
