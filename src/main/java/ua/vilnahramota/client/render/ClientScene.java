package ua.vilnahramota.client.render;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.SelectMusicEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.network.SceneCue;

@EventBusSubscriber(modid = VilnaHramota.MOD_ID, value = Dist.CLIENT)
public final class ClientScene {
    private static ClientScene current;

    private Marker camera;
    private CameraType previousView;
    private Vec3 origin;
    private float yaw, pitch;
    private SceneCue move;
    private int elapsed;
    private int fadeTicks, faded;
    private float opacity, from, to;
    private Component subtitle;
    private int subtitleTicks;

    private ClientScene() {}

    public static boolean active() {
        return current != null;
    }

    public static void receive(SceneCue cue) {
        var mc = Minecraft.getInstance();
        if (cue.kind() == SceneCue.Kind.END) {
            clear(mc);
        } else if (mc.level != null && mc.player != null) {
            if (cue.kind() == SceneCue.Kind.BEGIN) {
                clear(mc);
                current = new ClientScene();
            } else if (current != null) {
                current.apply(mc, cue);
            }
        }
    }

    private void apply(Minecraft mc, SceneCue cue) {
        switch (cue.kind()) {
            case BLACK, CLEAR -> {
                from = opacity;
                to = cue.kind() == SceneCue.Kind.BLACK ? 1 : 0;
                faded = 0;
                fadeTicks = cue.ticks();
                if (fadeTicks == 0) opacity = to;
            }
            case PLAYER, CAMERA -> {
                if (camera == null) {
                    if (cue.kind() == SceneCue.Kind.PLAYER) return;
                    previousView = mc.options.getCameraType();
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    camera = new Marker(EntityType.MARKER, mc.level);
                    camera.setInvisible(true);
                    camera.moveTo(mc.player.getEyePosition(), mc.player.getYRot(), mc.player.getXRot());
                    mc.setCameraEntity(camera);
                }
                origin = camera.position();
                yaw = camera.getYRot();
                pitch = camera.getXRot();
                elapsed = 0;
                move = cue;
                if (cue.ticks() == 0) moveCamera(mc, 1);
            }
            case SOUND -> {
                var id = ResourceLocation.tryParse(cue.key());
                var p = cue.position();
                if (id != null) mc.level.playLocalSound(p.x, p.y, p.z, SoundEvent.createVariableRangeEvent(id),
                        SoundSource.MASTER, 1, 1, false);
            }
            case SAY -> {
                subtitle = Component.translatable("scene.subtitle", Component.translatable(cue.speaker()),
                        Component.translatable(cue.key()));
                subtitleTicks = cue.ticks();
            }
        }
    }

    private void moveCamera(Minecraft mc, float fraction) {
        boolean returning = move.kind() == SceneCue.Kind.PLAYER;
        if (returning && fraction >= 1) {
            restore(mc);
            return;
        }
        float t = fraction * fraction * (3 - 2 * fraction);
        var point = returning ? mc.player.getEyePosition() : move.position();
        var pos = origin.lerp(point, t);
        float y = Mth.rotLerp(t, yaw, returning ? mc.player.getYRot() : move.yaw());
        float x = Mth.lerp(t, pitch, returning ? mc.player.getXRot() : move.pitch());
        if (move.ticks() == 0) camera.moveTo(pos, y, x);
        else {
            camera.setOldPosAndRot();
            camera.setPos(pos);
            camera.setYRot(y);
            camera.setXRot(x);
        }
    }

    private void restore(Minecraft mc) {
        if (camera == null) return;
        if (mc.getCameraEntity() == camera) mc.setCameraEntity(mc.player);
        mc.options.setCameraType(previousView);
        camera = null;
        move = null;
    }

    private static void clear(Minecraft mc) {
        if (current != null) current.restore(mc);
        current = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var scene = current;
        if (scene == null) return;
        if (mc.level == null || mc.player == null || scene.camera != null && scene.camera.level() != mc.level) {
            clear(mc);
            return;
        }
        if (mc.isPaused()) return;
        if (scene.subtitleTicks > 0) scene.subtitleTicks--;
        if (scene.faded < scene.fadeTicks) {
            scene.opacity = Mth.lerp((float) ++scene.faded / scene.fadeTicks, scene.from, scene.to);
        }
        if (scene.camera != null) {
            if (scene.elapsed < scene.move.ticks()) scene.moveCamera(mc, (float) ++scene.elapsed / scene.move.ticks());
            else scene.camera.setOldPosAndRot();
        }
    }

    @SubscribeEvent
    public static void angles(ViewportEvent.ComputeCameraAngles event) {
        if (current == null || current.camera == null || current.camera != event.getCamera().getEntity()) return;
        var camera = current.camera;
        float t = (float) event.getPartialTick();
        event.setYaw(Mth.rotLerp(t, camera.yRotO, camera.getYRot()));
        event.setPitch(Mth.lerp(t, camera.xRotO, camera.getXRot()));
    }

    @SubscribeEvent
    public static void crosshair(RenderGuiLayerEvent.Pre event) {
        if (current != null && current.camera != null && VanillaGuiLayers.CROSSHAIR.equals(event.getName())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        if (current != null && current.camera != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void music(SelectMusicEvent event) {
        if (current != null) event.setMusic(null);
    }

    @SubscribeEvent
    public static void registerOverlay(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "scene"),
                (graphics, delta) -> overlay(graphics));
    }

    private static void overlay(GuiGraphics gui) {
        var scene = current;
        if (scene == null) return;
        int width = gui.guiWidth(), height = gui.guiHeight();
        if (scene.opacity > 0) gui.fill(0, 0, width, height, Math.round(scene.opacity * 255) << 24);
        if (scene.subtitleTicks > 0) {
            var font = Minecraft.getInstance().font;
            var lines = font.split(scene.subtitle, width - 32);
            int y = height - 56 - lines.size() * (font.lineHeight + 2);
            for (var line : lines) {
                int x = (width - font.width(line)) / 2;
                gui.fill(x - 4, y - 1, width - x + 4, y + font.lineHeight + 1, 0xb0000000);
                gui.drawString(font, line, x, y, 0xffffffff);
                y += font.lineHeight + 2;
            }
        }
    }
}
