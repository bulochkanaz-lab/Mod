package ua.vilnahramota.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Variant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import ua.vilnahramota.server.npc.StoryNpc;

import java.util.ArrayDeque;
import java.util.List;

/** Поїздка від першої особи. Моделі рухаються з камерою між серверними якорями.
 * Не додаємо їх до рівня, тому коней не можна забрати і вони не потрапляють у збереження. */
final class RideView {
    static final double HEIGHT = 1.02;
    static final float PITCH = 7;
    private static final double LEAD = 8.5;
    private final ArrayDeque<Vec3> trail = new ArrayDeque<>();
    private final List<Mount> party;
    private final double eyeHeight;
    private float heading;

    RideView(ClientLevel level) {
        eyeHeight = Minecraft.getInstance().player.getEyeHeight() + HEIGHT;
        party = List.of(new Mount(level, Variant.BROWN, null, 0, 0),
                new Mount(level, Variant.WHITE, "orest", LEAD, -.85),
                new Mount(level, Variant.DARK_BROWN, "knight_1", 7.2, .95),
                new Mount(level, Variant.BLACK, "knight_2", 4, -1.35),
                new Mount(level, Variant.CHESTNUT, "knight_3", 3.3, 1.35));
    }

    /** Якорем проходить капітан. Решта рухається його слідом, не зрізаючи поворот над урвищем. */
    Vec3 advance(Vec3 eye, float yaw, boolean first) {
        first = first || trail.isEmpty();
        if (first) {
            heading = yaw;
            trail.clear();
            var direction = Vec3.directionFromRotation(0, yaw);
            for (int d = 1; d <= LEAD + 3; d++) trail.add(eye.subtract(direction.scale(d)));
        }
        var previous = trail.getFirst();
        if (!previous.equals(eye)) trail.addFirst(eye);
        update(first, first ? 0 : previous.distanceTo(eye));
        return at(LEAD);
    }

    float heading() { return heading; }
    Vec3 frontOr(Vec3 fallback) { return trail.isEmpty() ? fallback : trail.getFirst(); }

    void idle() {
        if (!trail.isEmpty()) update(false, 0);
    }

    private Vec3 at(double distance) {
        var last = trail.getFirst();
        for (var pos : trail) {
            double length = pos.distanceTo(last);
            if (length > 0 && length >= distance) return last.lerp(pos, distance / length);
            distance -= length;
            last = pos;
        }
        return last;
    }

    private void update(boolean initial, double distance) {
        while (trail.size() > 2 && trail.getLast().distanceTo(trail.getFirst()) > LEAD + 4) trail.removeLast();
        for (var mount : party) {
            double behind = LEAD - mount.ahead;
            var axis = at(Math.max(0, behind - 1.5)).subtract(at(behind + 1.5)).normalize();
            float angle = (float) Math.toDegrees(Math.atan2(-axis.x, axis.z));
            if (mount.knight == null) {
                heading = Mth.approachDegrees(heading, angle, 7);
                angle = heading;
            }
            var point = at(behind).add(-axis.z * mount.aside, -eyeHeight, axis.x * mount.aside);
            mount.move(point, angle, initial, distance);
        }
    }

    void render(RenderLevelStageEvent event) {
        if (trail.isEmpty()) return;
        for (var mount : party) {
            draw(event, mount.horse);
            if (mount.knight != null) draw(event, mount.knight);
        }
    }

    private static void draw(RenderLevelStageEvent event, LivingEntity actor) {
        var mc = Minecraft.getInstance();
        var dispatcher = mc.getEntityRenderDispatcher();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var delta = actor.getPosition(partial).subtract(event.getCamera().getPosition());
        dispatcher.render(actor, delta.x, delta.y, delta.z, actor.getYRot(), partial, event.getPoseStack(),
                mc.renderBuffers().bufferSource(), dispatcher.getPackedLightCoords(actor, partial));
    }

    private static final class Mount {
        final Horse horse;
        final StoryNpc knight;
        final double ahead, aside;

        Mount(ClientLevel level, Variant variant, String id, double ahead, double aside) {
            this.ahead = ahead;
            this.aside = aside;
            horse = new Horse(EntityType.HORSE, level) {
                @Override public boolean isSaddled() { return true; }
            };
            horse.setVariant(variant);
            knight = id == null ? null : StoryNpc.rider(level, id);
            if (knight != null) knight.startRiding(horse, true);
            horse.walkAnimation.update((float) ahead, 1);
            horse.walkAnimation.setSpeed(0);
        }

        void move(Vec3 point, float yaw, boolean initial, double distance) {
            pose(horse, point, yaw, initial);
            horse.walkAnimation.update(Math.min(1, (float) distance * 1.8f), .4f);
            if (knight != null) {
                var saddle = horse.getPassengerRidingPosition(knight).subtract(Player.DEFAULT_VEHICLE_ATTACHMENT);
                float bounce = Mth.sin(horse.walkAnimation.position() * 1.33f) * horse.walkAnimation.speed();
                pose(knight, saddle.add(0, bounce * .045, 0), yaw, initial);
            }
        }

        private static void pose(LivingEntity actor, Vec3 point, float yaw, boolean initial) {
            actor.setOldPosAndRot();
            actor.yBodyRotO = actor.yHeadRotO = initial ? yaw : actor.getYRot();
            actor.tickCount++;
            actor.setPos(point);
            actor.setYRot(yaw);
            actor.setYBodyRot(yaw);
            actor.setYHeadRot(yaw);
            if (initial) actor.setOldPosAndRot();
        }
    }
}
