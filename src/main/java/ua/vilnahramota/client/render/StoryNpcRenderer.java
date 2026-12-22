package ua.vilnahramota.client.render;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ChestedHorseRenderer;
import net.minecraft.client.renderer.entity.ChickenRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.GoatRenderer;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.client.screen.ClientDialogue;
import ua.vilnahramota.client.screen.ClientStory;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.npc.StoryNpc;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = VilnaHramota.MOD_ID, value = Dist.CLIENT)
public final class StoryNpcRenderer extends HumanoidMobRenderer<StoryNpc, PlayerModel<StoryNpc>> {
    private static final ResourceLocation DONKEY_SKIN = ResourceLocation.withDefaultNamespace("textures/entity/horse/donkey.png");
    private final WeakHashMap<StoryNpc, Integer> revealed = new WeakHashMap<>();

    private StoryNpcRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(BoarRenderer.LAYER, BoarRenderer::layer);
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(NpcDirector.BOAR.get(), BoarRenderer::new);
        event.registerEntityRenderer(NpcDirector.HUMAN.get(), StoryNpcRenderer::new);
        // Ванільний рендерер шукає текстуру за EntityType і не знає типу vilna_hramota:podatok.
        event.registerEntityRenderer(NpcDirector.DONKEY.get(), ctx ->
                new ChestedHorseRenderer<StoryNpc.StoryDonkey>(ctx, 0.87f, ModelLayers.DONKEY) {
                    @Override
                    public ResourceLocation getTextureLocation(StoryNpc.StoryDonkey donkey) {
                        return DONKEY_SKIN;
                    }
                });
        event.registerEntityRenderer(NpcDirector.CHICKEN.get(), ChickenRenderer::new);
        event.registerEntityRenderer(NpcDirector.GOAT.get(), GoatRenderer::new);
        NeoForge.EVENT_BUS.addListener(StoryNpcRenderer::animalLabel);
        NeoForge.EVENT_BUS.addListener(StoryNpcRenderer::heroLabel);
    }

    @Override
    public ResourceLocation getTextureLocation(StoryNpc entity) {
        return skin(entity.id());
    }

    private static ResourceLocation skin(String id) {
        switch (id) {
            case "orest", "knight_1", "knight_2", "knight_3", "clerk", "count" -> {
                return ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "textures/entity/" + id + ".png");
            }
        }
        return DefaultPlayerSkin.get(UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8))).texture();
    }

    @SubscribeEvent
    public static void portrait(EntityRenderersEvent.AddLayers event) {
        // Окрема копія моделі після кожного оновлення ресурсів. Поза NPC у світі не змінюється.
        var model = new PlayerModel<StoryNpc>(event.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        model.young = false;
        ClientDialogue.setPortrait((graphics, npc, x, y, size, partialTick) -> {
            graphics.enableScissor(x, y, x + size, y + size);
            var pose = graphics.pose();
            pose.pushPose();
            try {
                pose.translate(x + size * 0.5f, y + size * 0.66f, 50);
                float scale = size * 1.1f;
                pose.scale(scale, scale, -scale);
                pose.mulPose(Axis.YP.rotationDegrees(-14));
                Lighting.setupForEntityInInventory();
                var buffer = graphics.bufferSource().getBuffer(model.renderType(skin(npc)));
                model.renderToBuffer(pose, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                graphics.flush();
            } finally {
                Lighting.setupFor3DItems();
                pose.popPose();
                graphics.disableScissor();
            }
        });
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

    private static void heroLabel(RenderNameTagEvent event) {
        var mc = Minecraft.getInstance();
        var hero = mc.player;
        if (hero == null || event.getEntity() != hero || ClientStory.snapshot().isEmpty()) return;
        var camera = mc.gameRenderer.getMainCamera();
        var from = camera.getPosition();
        var to = hero.getEyePosition();
        boolean visible = (camera.isDetached() || camera.getEntity() != hero)
                && Minecraft.renderNames() && !hero.isInvisible() && from.distanceToSqr(to) <= 12 * 12
                && hero.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL,
                        ClipContext.Fluid.NONE, hero)).getType() == HitResult.Type.MISS;
        event.setContent(Component.translatable("dialogue.hero"));
        event.setCanRender(visible ? TriState.TRUE : TriState.FALSE);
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
        pose.translate(0, npc.getBbHeight() + 0.5, 0);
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
        float x = -getFont().width(text) / 2f;
        // Як у ванільних написах, тло і текст відмальовуються окремо.
        getFont().drawInBatch(text, x, y, 0x20ffffff, false, pose.last().pose(),
                buffer, Font.DisplayMode.SEE_THROUGH, 0x66000000, light);
        getFont().drawInBatch(text, x, y, color, false, pose.last().pose(),
                buffer, Font.DisplayMode.NORMAL, 0, light);
    }
}
