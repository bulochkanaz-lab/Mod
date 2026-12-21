package ua.vilnahramota.server.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.rules.ScaleRules;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Progress;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.scene.SceneRunner;
import ua.vilnahramota.server.world.ZoneService;
import ua.vilnahramota.server.story.Checkpoints;
import ua.vilnahramota.server.story.DialogueService;
import ua.vilnahramota.server.story.QuestService;
import ua.vilnahramota.server.story.StoryClock;
import ua.vilnahramota.server.story.StoryService;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Команди розробника /vg (TECH_SPEC 9.4). Доступні операторам і гравцеві в креативі.
 * Стан змінюють лише через StoryService.
 */
public final class VgCommand {
    private VgCommand() {
    }

    public static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("vg")
                .requires(VgCommand::allowed)
                .then(Commands.literal("state").executes(VgCommand::showState))
                .then(Commands.literal("set")
                        .then(scaleShortcut("trust", Scale.TRUST_ZLATA))
                        .then(scaleShortcut("respect", Scale.RESPECT_CITY))
                        .then(scaleShortcut("patience", Scale.PATIENCE_HANNA))
                        .then(scaleShortcut("anger", Scale.ANGER_BARON)))
                .then(Commands.literal("scale")
                        .then(Commands.argument("scale", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(Scale.values()).map(Scale::id), builder))
                                .then(Commands.argument("value", IntegerArgumentType.integer(ScaleRules.MIN, ScaleRules.MAX))
                                        .executes(VgCommand::setScaleById))))
                .then(Commands.literal("flag")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        StoryService.getState(ctx.getSource().getServer()).flags(), builder))
                                .then(Commands.argument("value", BoolArgumentType.bool())
                                        .executes(VgCommand::setFlag))))
                .then(Commands.literal("coins")
                        .then(Commands.argument("value", IntegerArgumentType.integer(0))
                                .executes(VgCommand::setCoins)))
                .then(Commands.literal("goto")
                        .then(Commands.argument("node", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Progress.NODES, builder))
                                .executes(VgCommand::goTo)))
                .then(Commands.literal("reset").executes(VgCommand::reset))
                .then(Commands.literal("scene")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        ContentLoader.current().scenes().keySet(), builder))
                                .executes(VgCommand::startScene)))
                .then(Commands.literal("dialogue")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        ContentLoader.current().dialogues().keySet(), builder))
                                .executes(VgCommand::startDialogue)))
                .then(Commands.literal("quest")
                        .then(Commands.literal("start")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                ContentLoader.current().quests().keySet(), builder))
                                        .executes(VgCommand::startQuest)))
                        .then(Commands.literal("progress")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                ContentLoader.current().quests().keySet(), builder))
                                        .then(Commands.argument("objective", StringArgumentType.word())
                                                .executes(ctx -> questProgress(ctx, 1))
                                                .then(Commands.argument("amount", IntegerArgumentType.integer(1))
                                                        .executes(ctx -> questProgress(ctx, IntegerArgumentType.getInteger(ctx, "amount")))))))
                        .then(Commands.literal("talk")
                                .then(Commands.argument("npc", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                ContentLoader.current().npcs(), builder))
                                        .executes(VgCommand::questTalk)))
                        .then(Commands.literal("decline")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(VgCommand::questDecline))))
                // М8: календар і точки повернення.
                .then(Commands.literal("day")
                        .then(Commands.literal("next").executes(VgCommand::nextDay)))
                .then(Commands.literal("wait").executes(VgCommand::waitPhase))
                .then(Commands.literal("charter").executes(VgCommand::charter))
                .then(Commands.literal("address")
                        .then(Commands.argument("address", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(Address.values())
                                        .map(address -> address.name().toLowerCase(java.util.Locale.ROOT)), builder))
                                .executes(VgCommand::setAddress)))
                .then(Commands.literal("point")
                        .then(Commands.literal("list").executes(VgCommand::listPoints))
                        .then(Commands.literal("save")
                                .then(Commands.argument("kind", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(Checkpoints.Kind.values()).map(kind -> kind.id), builder))
                                        .executes(VgCommand::savePoint)))));
    }

    /** /vg day next (TECH_SPEC 9.4): ніч минає одразу, без прогнозу. Точки повернення — як після сну. */
    private static int nextDay(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        if (!ZoneService.isStoryWorld(server.overworld())) {
            ctx.getSource().sendFailure(Component.translatable("vg.clock.world"));
            return 0;
        }
        StoryState state = StoryClock.nextDay(server);
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.day.next", state.clock().day()), true);
        return 1;
    }

    /** Грамота «Ніхто, вільний» для перевірки ранку з пропискою. Як /vg goto, умов сюжету не питає. */
    private static int charter(CommandContext<CommandSourceStack> ctx) {
        StoryService.grantCharter(ctx.getSource().getServer());
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.charter.done"), true);
        return 1;
    }

    /**
     * Адреса в книзі для перевірки прогнозу (Ганна, прописка). Як /vg goto, правил AddressRules не питає:
     * у родині терпіння Ганни стартує за вироком, а виїзд із родини ставить family.left.
     */
    private static int setAddress(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "address");
        Optional<Address> address = Arrays.stream(Address.values())
                .filter(value -> value.name().equalsIgnoreCase(id)).findFirst();
        if (address.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("vg.address.unknown", id));
            return 0;
        }
        StoryService.apply(ctx.getSource().getServer(), new StoryEvent.SetAddress(address.get()));
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.address.set", id), true);
        return 1;
    }

    /** «Зачекати» для гравця, що набрав команду: як кнопка в прогнозі. */
    private static int waitPhase(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!StoryClock.waitPhase(player)) {
            ctx.getSource().sendFailure(Component.translatable("vg.wait.no"));
            return 0;
        }
        return 1;
    }

    private static int listPoints(CommandContext<CommandSourceStack> ctx) {
        List<Checkpoints.Info> points = Checkpoints.list(Checkpoints.worldDir(ctx.getSource().getServer()));
        if (points.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("vg.point.none"), false);
            return 0;
        }
        for (Checkpoints.Info info : points) {
            ctx.getSource().sendSuccess(() -> Component.translatable("vg.point.line", info.kind().id, info.day(),
                    Component.translatable("vg.hud.phase." + info.phase().name().toLowerCase(java.util.Locale.ROOT)),
                    info.chapter(), info.bytes() / 1024), false);
        }
        return points.size();
    }

    private static int savePoint(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        String id = StringArgumentType.getString(ctx, "kind");
        Optional<Checkpoints.Kind> kind = Checkpoints.Kind.byId(id);
        if (kind.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("vg.point.unknown", id));
            return 0;
        }
        if (!ZoneService.isStoryWorld(server.overworld())) {
            ctx.getSource().sendFailure(Component.translatable("vg.clock.world"));
            return 0;
        }
        List<Checkpoints.Info> made = Checkpoints.create(server, List.of(kind.get()));
        if (made.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("vg.point.failed", id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.point.saved", id, made.getFirst().bytes() / 1024), true);
        return 1;
    }

    /** М7: завдання для перевірки, поки їх не запускають прогулянки (М10). */
    private static int startQuest(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        if (!ContentLoader.current().quests().containsKey(id)) {
            ctx.getSource().sendFailure(Component.translatable("vg.quest.unknown", id));
            return 0;
        }
        StoryService.apply(ctx.getSource().getServer(), new StoryEvent.StartQuest(id));
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.quest.started", id), false);
        return 1;
    }

    /** М7: прогрес цілі вручну (замість креслення чи іншої дії, яких ще немає). */
    private static int questProgress(CommandContext<CommandSourceStack> ctx, int amount) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String id = StringArgumentType.getString(ctx, "id");
        String objective = StringArgumentType.getString(ctx, "objective");
        if (!QuestService.progress(player, id, objective, amount)) {
            ctx.getSource().sendFailure(Component.translatable("vg.quest.nothing", id, objective));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.quest.progress", id, objective), false);
        return 1;
    }

    /** М7: те саме, що клік по NPC (QuestService.talkTo). */
    private static int questTalk(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String npc = StringArgumentType.getString(ctx, "npc");
        if (!QuestService.talkTo(player, npc)) {
            ctx.getSource().sendFailure(Component.translatable("vg.quest.no_talk", npc));
            return 0;
        }
        return 1;
    }

    private static int questDecline(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String id = StringArgumentType.getString(ctx, "id");
        if (!QuestService.decline(player, id)) {
            ctx.getSource().sendFailure(Component.translatable("vg.quest.no_decline", id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.quest.declined", id), false);
        return 1;
    }

    private static int startScene(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String id = StringArgumentType.getString(ctx, "id");
        if (!ZoneService.isStoryWorld(player.level())) {
            ctx.getSource().sendFailure(Component.translatable("vg.scene.world"));
        } else if (!ContentLoader.current().scenes().containsKey(id)) {
            ctx.getSource().sendFailure(Component.translatable("vg.scene.unknown", id));
        } else if (SceneRunner.start(player, id)) {
            return 1;
        } else {
            ctx.getSource().sendFailure(Component.translatable("vg.scene.busy"));
        }
        return 0;
    }

    /** Запуск окремої розмови з dialogues/ для перевірки. */
    private static int startDialogue(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!StoryService.getState(player).progress().scene().isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("vg.scene.busy"));
            return 0;
        }
        String id = StringArgumentType.getString(ctx, "id");
        if (!DialogueService.start(player, id)) {
            ctx.getSource().sendFailure(Component.translatable("vg.dialogue.unknown", id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.dialogue.started", id), false);
        return 1;
    }

    private static boolean allowed(CommandSourceStack source) {
        if (source.hasPermission(Commands.LEVEL_GAMEMASTERS)) {
            return true;
        }
        ServerPlayer player = source.getPlayer();
        return player != null && player.isCreative();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> scaleShortcut(String name, Scale scale) {
        return Commands.literal(name)
                .then(Commands.argument("value", IntegerArgumentType.integer(ScaleRules.MIN, ScaleRules.MAX))
                        .executes(ctx -> setScale(ctx, scale)));
    }

    private static int setScale(CommandContext<CommandSourceStack> ctx, Scale scale) {
        int value = IntegerArgumentType.getInteger(ctx, "value");
        StoryState state = StoryService.setScale(ctx.getSource().getServer(), scale, value);
        int now = state.scales().get(scale);
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.scale.set", scaleName(scale), now), true);
        return now;
    }

    private static int setScaleById(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "scale");
        Optional<Scale> scale = Scale.byId(id);
        if (scale.isEmpty()) {
            String known = Arrays.stream(Scale.values()).map(Scale::id).collect(Collectors.joining(", "));
            ctx.getSource().sendFailure(Component.translatable("vg.error.unknown_scale", id, known));
            return 0;
        }
        return setScale(ctx, scale.get());
    }

    private static int setFlag(CommandContext<CommandSourceStack> ctx) {
        String flag = StringArgumentType.getString(ctx, "name");
        boolean value = BoolArgumentType.getBool(ctx, "value");
        StoryService.setFlag(ctx.getSource().getServer(), flag, value);
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.flag.set", flag, yesNo(value)), true);
        return 1;
    }

    private static int setCoins(CommandContext<CommandSourceStack> ctx) {
        StoryState state = StoryService.setCoins(ctx.getSource().getServer(), IntegerArgumentType.getInteger(ctx, "value"));
        int coins = state.purse().coins();
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.coins.set", coins), true);
        return coins;
    }

    private static int goTo(CommandContext<CommandSourceStack> ctx) {
        String node = StringArgumentType.getString(ctx, "node");
        if (!Progress.isKnownNode(node)) {
            ctx.getSource().sendFailure(Component.translatable("vg.goto.unknown", node));
            return 0;
        }
        StoryState state = StoryService.goTo(ctx.getSource().getServer(), node);
        int chapter = state.progress().chapter();
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.goto.done", node, chapter), true);
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> ctx) {
        StoryService.reset(ctx.getSource().getServer());
        ctx.getSource().sendSuccess(() -> Component.translatable("vg.reset.done"), true);
        return 1;
    }

    private static int showState(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        StoryState state = StoryService.getState(server);
        Scales scales = state.scales();
        Object patience = scales.patienceHanna() == Scales.NO_PATIENCE
                ? Component.translatable("vg.state.no_patience")
                : scales.patienceHanna();

        List<Component> lines = new ArrayList<>();
        if (StoryService.isUnreadable(server)) {
            lines.add(Component.translatable("vg.state.unreadable").withStyle(ChatFormatting.RED));
        }
        lines.add(Component.translatable("vg.state.progress",
                state.progress().node(), state.progress().chapter(), state.schema()));
        if (!state.progress().scene().isEmpty()) {
            lines.add(Component.translatable("vg.state.scene", state.progress().scene(), state.progress().sceneStep()));
        }
        lines.add(Component.translatable("vg.state.clock", state.clock().day(), state.clock().phase().name()));
        lines.add(Component.translatable("vg.state.scales",
                scales.trustZlata(), scales.respectCity(), patience, scales.angerBaron()));
        lines.add(Component.translatable("vg.state.purse", state.purse().coins(), state.purse().debt()));
        lines.add(Component.translatable("vg.state.housing", state.housing().address().name(),
                yesNo(state.housing().free()), yesNo(state.housing().charter()), state.housing().daysWithout()));
        lines.add(Component.translatable("vg.state.case", state.caseFile().alley().name(),
                listOrNone(state.caseFile().evidence().stream().map(Enum::name).toList()), state.caseFile().score()));
        lines.add(Component.translatable("vg.state.workshop", state.workshop().stage()));
        lines.add(Component.translatable("vg.state.flags", state.flags().size(), listOrNone(state.flags())));
        lines.forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
        return 1;
    }

    private static Component scaleName(Scale scale) {
        return Component.translatable("vg.scale." + scale.id());
    }

    private static Component yesNo(boolean value) {
        return Component.translatable(value ? "vg.yes" : "vg.no");
    }

    private static Object listOrNone(Collection<String> values) {
        return values.isEmpty() ? Component.translatable("vg.none") : String.join(", ", values);
    }
}
