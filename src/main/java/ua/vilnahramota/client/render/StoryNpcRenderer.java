package ua.vilnahramota.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ChestedHorseRenderer;
import net.minecraft.client.renderer.entity.ChickenRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.GoatRenderer;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.npc.StoryNpc;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = VilnaHramota.MOD_ID, value = Dist.CLIENT)
public final class StoryNpcRenderer extends HumanoidMobRenderer<StoryNpc, PlayerModel<StoryNpc>> {
    private final WeakHashMap<StoryNpc, Integer> revealed = new WeakHashMap<>();

    private StoryNpcRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(NpcDirector.HUMAN.get(), StoryNpcRenderer::new);
        event.registerEntityRenderer(NpcDirector.DONKEY.get(), ctx -> new ChestedHorseRenderer<>(ctx, 0.87f, ModelLayers.DONKEY));
        event.registerEntityRenderer(NpcDirector.CHICKEN.get(), ChickenRenderer::new);
        event.registerEntityRenderer(NpcDirector.GOAT.get(), GoatRenderer::new);
        NeoForge.EVENT_BUS.addListener(StoryNpcRenderer::animalLabel);
    }

    @Override
    public ResourceLocation getTextureLocation(StoryNpc entity) {
        return DefaultPlayerSkin.get(UUID.nameUUIDFromBytes(entity.id().getBytes(StandardCharsets.UTF_8))).texture();
    }

    private static boolean animal(Entity e) {
        return e instanceof StoryNpc.StoryDonkey || e instanceof StoryNpc.StoryChicken || e instanceof StoryNpc.StoryGoat;
    }

    private static boolean visible(Entity entity) {
        var player = Minecraft.getInstance().player;
        if (player == null || !Minecraft.renderNames() || entity.isInvisibleTo(player)) return false;
        double distance = player.distanceToSqr(entity);
        if (distance > 12 * 12 || !player.hasLineOfSight(entity)) return false;
        int closer = 0;
        for (var other : player.level().getEntities(player, player.getBoundingBox().inflate(12),
                e -> e instanceof StoryNpc || animal(e))) {
            double d = player.distanceToSqr(other);
            if ((d < distance || d == distance && other.getId() < entity.getId())
                    && !other.isInvisibleTo(player) && player.hasLineOfSight(other) && ++closer >= 6) return false;
        }
        return true;
    }

    private static void animalLabel(RenderNameTagEvent event) {
        if (animal(event.getEntity())) event.setCanRender(visible(event.getEntity()) ? TriState.TRUE : TriState.FALSE);
    }

    @Override
    protected boolean shouldShowName(StoryNpc entity) {
        return entity.hasCustomName() && visible(entity);
    }

    @Override
    protected void renderNameTag(StoryNpc npc, Component display, PoseStack pose, MultiBufferSource buffer, int light, float partial) {
        pose.pushPose();
        pose.translate(0, npc.getBbHeight() + 0.4, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.scale(0.025f, -0.025f, 0.025f);
        var role = npc.getCustomName().getString();
        if (npc.named()) {
            var name = Component.translatable("npc." + npc.id() + ".name").getString();
            int start = revealed.getOrDefault(npc, -30);
            if (start == Integer.MAX_VALUE) {
                start = npc.tickCount;
                Minecraft.getInstance().player.playSound(SoundEvents.BOOK_PAGE_TURN, 1, 1);
                revealed.put(npc, start);
            }
            int letters = Math.min(name.length(), 1 + name.length() * (npc.tickCount - start) / 30);
            line(role, -getFont().lineHeight - 1, 0xffaaaaaa, pose, buffer, light);
            line(name.substring(0, letters), 0, -1, pose, buffer, light);
        } else {
            revealed.put(npc, Integer.MAX_VALUE);
            line(role, 0, -1, pose, buffer, light);
        }
        pose.popPose();
    }

    private void line(String text, int y, int color, PoseStack pose, MultiBufferSource buffer, int light) {
        getFont().drawInBatch(text, -getFont().width(text) / 2f, y, color, false, pose.last().pose(),
                buffer, Font.DisplayMode.NORMAL, 0x66000000, light);
    }
}
