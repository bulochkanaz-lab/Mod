package ua.vilnahramota.server.world;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import ua.vilnahramota.client.render.QuestRenderer;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.rules.QuestRules;
import ua.vilnahramota.core.state.QuestState;
import ua.vilnahramota.network.QuestTarget;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.story.DialogueService;
import ua.vilnahramota.server.story.QuestService;
import ua.vilnahramota.server.story.StoryService;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Креслення карти. Поза активною ціллю звичайний захист міста діє без винятків. */
public final class Blueprints {
    private static final Map<UUID, QuestTarget> SENT = new HashMap<>();

    private Blueprints() {}

    public static void register(IEventBus bus) {
        QuestService.setBlueprintTargets(id -> Optional.ofNullable(ZoneService.blueprint(id))
                .map(Plan::anchor).map(ZoneService::anchor).map(Anchor::pos));
        bus.addListener((RegisterPayloadHandlersEvent event) -> {
            var registrar = event.registrar("1");
            registrar.playToClient(QuestTarget.TYPE, QuestTarget.CODEC, (view, ctx) -> QuestRenderer.receive(view));
            registrar.playToServer(QuestTarget.Place.TYPE, QuestTarget.Place.CODEC, (request, ctx) -> {
                if (ctx.player() instanceof ServerPlayer player) place(player, request.pos());
            });
        });
        NeoForge.EVENT_BUS.register(Blueprints.class);
    }

    record Plan(String anchor, ResourceLocation material, List<BlockPos> offsets, String suppliedBy) {
        List<BlockPos> positions() {
            var origin = ZoneService.anchor(anchor).blockPos();
            return offsets.stream().map(origin::offset).toList();
        }
    }

    static Map<String, Plan> read(JsonObject data, Map<String, Anchor> anchors) {
        var result = new HashMap<String, Plan>();
        GsonHelper.getAsJsonObject(data, "blueprints", new JsonObject()).entrySet().forEach(entry -> {
            var json = entry.getValue().getAsJsonObject();
            var anchor = GsonHelper.getAsString(json, "anchor");
            var material = ResourceLocation.parse(GsonHelper.getAsString(json, "material"));
            var offsets = BlockPos.CODEC.listOf().parse(JsonOps.INSTANCE, json.get("offsets")).getOrThrow();
            if (!anchors.containsKey(anchor) || offsets.isEmpty() || new HashSet<>(offsets).size() != offsets.size()) {
                throw new IllegalArgumentException("Invalid blueprint " + entry.getKey());
            }
            result.put(entry.getKey(), new Plan(anchor, material, List.copyOf(offsets),
                    GsonHelper.getAsString(json, "supplied_by", "")));
        });
        return Map.copyOf(result);
    }

    /** Видаємо матеріал тільки в момент, коли розмова вперше відкрила ціль. */
    public static void afterTalk(ServerPlayer player, String npc, Map<String, QuestState> before) {
        StoryService.getState(player).progress().quests().forEach((id, state) -> {
            var quest = ContentLoader.current().quests().get(id);
            if (quest == null || state.equals(before.get(id))) return;
            for (var objective : QuestRules.available(quest, state)) {
                var plan = objective.blueprint().map(ZoneService::blueprint).orElse(null);
                if (plan == null || !plan.suppliedBy().equals(npc)
                        || QuestRules.available(quest, before.get(id)).contains(objective)) continue;
                var stack = new ItemStack(BuiltInRegistries.BLOCK.get(plan.material()), objective.needed());
                var message = Component.translatable("vg.blueprint.received", stack.getHoverName(), stack.getCount());
                ItemHandlerHelper.giveItemToPlayer(player, stack);
                player.displayClientMessage(message, true);
            }
        });
    }

    private static Optional<Quest.Objective> goal(ServerPlayer player, Quest quest) {
        return QuestRules.goal(quest, StoryService.getState(player).progress().quests().get(quest.id()));
    }

    static QuestTarget view(ServerPlayer player) {
        if (!ZoneService.isStoryWorld(player.level())) return QuestTarget.EMPTY;
        var quest = QuestService.tracked(player).map(ContentLoader.current().quests()::get).orElse(null);
        if (quest == null) return QuestTarget.EMPTY;
        var objective = goal(player, quest).orElse(null);
        if (objective == null) return QuestTarget.EMPTY;
        var plan = objective.blueprint().map(ZoneService::blueprint).orElse(null);
        if (plan != null && plan.offsets().size() == objective.needed()) {
            return new QuestTarget(quest.id(), objective.id(), Optional.empty(), Optional.of(plan.material()), plan.positions());
        }
        var destination = objective.npc().map(id -> NpcDirector.scheduled(player.serverLevel(), id)).map(Anchor::pos);
        return destination.isEmpty() ? QuestTarget.EMPTY :
                new QuestTarget(quest.id(), objective.id(), destination, Optional.empty(), List.of());
    }

    static boolean place(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (!ZoneService.isStoryWorld(level) || !player.isAlive() || player.isSpectator()
                || DialogueService.isOpen(player) || !StoryService.getState(player).progress().scene().isEmpty()
                || !level.getWorldBorder().isWithinBounds(pos) || !level.isInWorldBounds(pos)) return false;
        var view = view(player);
        if (view.pick(player).filter(pos::equals).isEmpty()) return false;
        var block = view.state();
        var hand = player.getMainHandItem().is(block.getBlock().asItem()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        var held = player.getItemInHand(hand);
        if (held.isEmpty() || !held.is(block.getBlock().asItem()) || !block.canSurvive(level, pos)
                || !level.isUnobstructed(block, pos, CollisionContext.of(player))) return false;
        var name = goal(player, ContentLoader.current().quests().get(view.quest())).orElseThrow().blueprint().orElseThrow();
        if (!level.setBlockAndUpdate(pos, block)) return false;
        if (!QuestService.blueprintPlaced(player, name)) {
            level.removeBlock(pos, false);
            return false;
        }
        held.consume(1, player);
        var sound = block.getSoundType(level, pos, player);
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, sound.getVolume(), sound.getPitch());
        return true;
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 5 != 0) return;
        var view = view(player);
        if (!view.equals(SENT.getOrDefault(player.getUUID(), QuestTarget.EMPTY))
                && player.connection != null && player.connection.hasChannel(view)) {
            SENT.put(player.getUUID(), view);
            PacketDistributor.sendToPlayer(player, view);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        SENT.clear();
    }
}
