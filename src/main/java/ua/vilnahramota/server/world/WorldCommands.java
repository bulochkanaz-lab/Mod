package ua.vilnahramota.server.world;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import ua.vilnahramota.VilnaHramota;

import java.io.IOException;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Додаємо дочірні вузли до вже зареєстрованої команди М1. */
public final class WorldCommands {
    private WorldCommands() {}

    public static void register(RegisterCommandsEvent event) {
        var vg = event.getDispatcher().getRoot().getChild("vg");
        vg.addChild(literal("zone").requires(WorldCommands::overworld).executes(ctx -> {
            var source = ctx.getSource();
            var zone = ZoneService.at(source.getPlayerOrException().blockPosition());
            if (zone == null) return fail(source, "vg.zone.outside");
            var status = Component.translatable(ZoneService.isStoryWorld(source.getLevel())
                    ? "vg.zone.active" : "vg.zone.preview");
            source.sendSuccess(() -> Component.translatable("vg.zone.info", zone.id(), zone.type().name(), status), false);
            return 1;
        }).build());
        vg.addChild(literal("greybox").requires(s -> overworld(s) && s.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(WorldCommands::greybox).build());
        vg.addChild(literal("anchor").requires(WorldCommands::overworld)
                .then(literal("list").executes(ctx -> {
                    var names = ZoneService.names();
                    ctx.getSource().sendSuccess(() -> Component.translatable("vg.anchor.list", names.size(),
                            String.join(", ", names)), false);
                    return names.size();
                }))
                .then(literal("set").then(argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(ZoneService.names(), builder))
                        .executes(WorldCommands::set)))
                .then(literal("tp").then(argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(ZoneService.names(), builder))
                        .executes(WorldCommands::teleport)))
                .build());
    }

    private static boolean overworld(CommandSourceStack source) {
        return source.getLevel().dimension() == Level.OVERWORLD;
    }

    private static int greybox(CommandContext<CommandSourceStack> ctx) {
        var source = ctx.getSource();
        try {
            ZoneService.generate(source.getLevel());
        } catch (IllegalArgumentException e) {
            return fail(source, "vg.greybox.blocked", e.getMessage());
        } catch (IOException e) {
            VilnaHramota.LOGGER.error("Cannot mark greybox world", e);
            return fail(source, "vg.greybox.error");
        }
        source.sendSuccess(() -> Component.translatable("vg.greybox.done"), true);
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        var source = ctx.getSource();
        var player = source.getPlayerOrException();
        String name = StringArgumentType.getString(ctx, "name");
        var anchor = new Anchor(player.position(), player.getYRot());
        try {
            ZoneService.setAnchor(name, anchor);
        } catch (IOException e) {
            VilnaHramota.LOGGER.error("Cannot save anchor {}", name, e);
            return fail(source, "vg.anchor.error");
        }
        source.sendSuccess(() -> Component.translatable("vg.anchor.set", name, anchor.blockPos().toShortString()), true);
        return 1;
    }

    private static int teleport(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        var source = ctx.getSource();
        var player = source.getPlayerOrException();
        String name = StringArgumentType.getString(ctx, "name");
        var anchor = ZoneService.anchor(name);
        if (anchor == null) return fail(source, "vg.anchor.unknown", name);
        var level = source.getLevel();
        if (!level.isInWorldBounds(anchor.blockPos()) || !level.getWorldBorder().isWithinBounds(anchor.blockPos())) {
            return fail(source, "vg.zone.outside");
        }
        var pos = anchor.pos();
        player.teleportTo(level, pos.x, pos.y, pos.z, anchor.yaw(), player.getXRot());
        source.sendSuccess(() -> Component.translatable("vg.anchor.tp", name), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String key, Object... args) {
        source.sendFailure(Component.translatable(key, args));
        return 0;
    }
}
