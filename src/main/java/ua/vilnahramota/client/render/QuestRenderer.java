package ua.vilnahramota.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.client.hud.QuestHud;
import ua.vilnahramota.client.screen.ClientStory;
import ua.vilnahramota.network.QuestTarget;
import ua.vilnahramota.network.StorySnapshot;

import java.util.Optional;

@EventBusSubscriber(modid = VilnaHramota.MOD_ID, value = Dist.CLIENT)
public final class QuestRenderer {
    private static QuestTarget target = QuestTarget.EMPTY;

    private QuestRenderer() {}

    public static void receive(QuestTarget view) {
        target = view;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        target = QuestTarget.EMPTY;
    }

    public static Optional<Vec3> destination(StorySnapshot.Goal goal) {
        return goal.target().or(() -> target.matches(goal) ? target.scheduled() : Optional.empty());
    }

    public static Optional<Component> action(StorySnapshot.Goal goal, Vec3 destination) {
        var mc = Minecraft.getInstance();
        if (!target.matches(goal) || !visible(mc)) return Optional.empty();
        var key = mc.options.keyUse.getTranslatedKeyMessage();
        double distance = mc.player.position().distanceTo(destination);
        if (target.scheduled().isPresent() && distance <= mc.player.entityInteractionRange()) {
            return Optional.of(Component.translatable("vg.hud.talk", key));
        }
        if (target.material().isPresent() && distance <= mc.player.blockInteractionRange()) {
            var item = target.state().getBlock().asItem();
            if (!mc.player.isHolding(item)) return Optional.of(Component.translatable("vg.blueprint.hold", item.getDescription()));
            return Optional.of(Component.translatable("vg.hud.place", key));
        }
        return Optional.empty();
    }

    private static boolean visible(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.level.dimension() == Level.OVERWORLD
                && !mc.player.isSpectator() && !ClientScene.active();
    }

    @SubscribeEvent
    public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || !visible(mc)
                || target.blocks().isEmpty() || ClientStory.snapshot().flatMap(StorySnapshot::goal).filter(target::matches).isEmpty()) return;
        target.pick(mc.player).ifPresent(pos -> {
            event.setCanceled(true);
            var required = target.state().getBlock().asItem();
            if (mc.player.isHolding(required)) {
                PacketDistributor.sendToServer(new QuestTarget.Place(pos));
            } else {
                event.setSwingHand(false);
                mc.player.displayClientMessage(Component.translatable("vg.blueprint.hold", required.getDescription()), true);
            }
        });
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (!visible(mc) || mc.options.hideGui) return;
        var goal = ClientStory.snapshot().flatMap(StorySnapshot::goal).orElse(null);
        if (goal == null) return;
        boolean blueprint = target.matches(goal) && !target.blocks().isEmpty();
        var path = destination(goal).filter(pos -> QuestHud.showPath(goal));
        if (!blueprint && path.isEmpty()) return;

        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        var buffers = mc.renderBuffers().bufferSource();
        var fill = buffers.getBuffer(RenderType.debugFilledBox());
        if (path.isPresent()) {
            var end = path.get();
            var start = mc.player.position().add(0, 0.15, 0);
            var route = end.subtract(start);
            var direction = route.normalize();
            for (double d = 1; d < Math.min(48, route.length()); d += 0.75) {
                var p = start.add(direction.scale(d));
                LevelRenderer.addChainedFilledBoxVertices(pose, fill, p.x - .06, p.y, p.z - .06,
                        p.x + .06, p.y + .07, p.z + .06, 1, .79f, .28f, .95f);
            }
            double y = end.y + (blueprint ? 0.3 : 2.25);
            LevelRenderer.addChainedFilledBoxVertices(pose, fill, end.x - .12, y, end.z - .12,
                    end.x + .12, y + .62, end.z + .12, 1, .79f, .28f, .9f);
        }
        if (blueprint) {
            var selected = target.pick(mc.player).orElse(null);
            for (var pos : target.blocks()) {
                if (!mc.level.hasChunkAt(pos) || !mc.level.isEmptyBlock(pos)) continue;
                var box = target.state().getShape(mc.level, pos).bounds().move(pos).deflate(0.012);
                boolean hover = pos.equals(selected);
                LevelRenderer.addChainedFilledBoxVertices(pose, fill, box.minX, box.minY, box.minZ,
                        box.maxX, box.maxY, box.maxZ, hover ? 1 : .2f, hover ? .78f : .85f, hover ? .28f : 1, hover ? .56f : .32f);
            }
            buffers.endBatch(RenderType.debugFilledBox());
            var lines = buffers.getBuffer(RenderType.lines());
            for (var pos : target.blocks()) {
                if (!mc.level.hasChunkAt(pos) || !mc.level.isEmptyBlock(pos)) continue;
                AABB box = target.state().getShape(mc.level, pos).bounds().move(pos).deflate(0.012);
                boolean hover = pos.equals(selected);
                LevelRenderer.renderLineBox(pose, lines, box, hover ? 1 : .6f, 1, hover ? .48f : 1, 1);
            }
            buffers.endBatch(RenderType.lines());
        } else {
            buffers.endBatch(RenderType.debugFilledBox());
        }
        pose.popPose();
    }
}
