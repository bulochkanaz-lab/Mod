package ua.vilnahramota.server.scene;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.core.state.SceneResume;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.world.Anchor;
import ua.vilnahramota.server.world.ZoneService;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Тільки на час сцени. Після release керування знову належить розкладу. */
final class SceneActors {
    private final ServerPlayer player;
    private final ServerLevel level;
    private final Map<String, Mob> actors = new LinkedHashMap<>();
    private final Map<String, String> looks = new HashMap<>();
    private Vec3 lastPosition;
    private int still;

    SceneActors(ServerPlayer player) {
        this.player = player;
        this.level = player.serverLevel();
    }

    void restore(SceneResume saved) {
        saved.actors().forEach((id, pose) -> {
            var anchor = new Anchor(new Vec3(pose.x(), pose.y(), pose.z()), pose.yaw());
            place(id, anchor).setXRot(pose.pitch());
        });
        looks.putAll(saved.looks());
        faceTargets();
    }

    SceneResume snapshot(String camera, boolean black) {
        var positions = new HashMap<String, SceneResume.Pose>();
        actors.forEach((id, mob) -> positions.put(id, new SceneResume.Pose(
                mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), mob.getXRot())));
        return new SceneResume(positions, looks, camera, black, java.util.List.of(), "");
    }

    void release() {
        actors.keySet().forEach(id -> NpcDirector.release(level, id));
        actors.clear();
    }

    Mob actor(String id) {
        var mob = actors.get(id);
        if (mob == null || mob.isRemoved()) mob = own(id, NpcDirector.claim(level, id));
        return mob;
    }

    private Mob own(String id, Mob mob) {
        if (mob == null) throw new IllegalStateException("Missing actor " + id);
        actors.put(id, mob);
        return mob;
    }

    private Mob place(String id, Anchor at) {
        if (!level.isInWorldBounds(at.blockPos()) || !level.getWorldBorder().isWithinBounds(at.blockPos()))
            throw new IllegalArgumentException("Invalid destination for " + id);
        var mob = own(id, NpcDirector.claimAt(level, id, at));
        mob.getNavigation().stop();
        mob.moveTo(at.pos(), at.yaw(), 0);
        mob.setYBodyRot(at.yaw());
        mob.setYHeadRot(at.yaw());
        return mob;
    }

    Anchor target(String id, boolean eyes) {
        var anchor = ZoneService.anchor(id);
        if (anchor != null) return anchor;
        var entity = Scene.PLAYER.equals(id) ? player : actor(id);
        return new Anchor(eyes ? entity.getEyePosition() : entity.position(), entity.getYRot());
    }

    void spawn(Scene.Spawn spawn) {
        var at = target(spawn.near(), false);
        if (spawn.distance() > 0) {
            Vec3 pos = at.pos().add(Vec3.directionFromRotation(0, at.yaw()).scale(spawn.distance()));
            var block = BlockPos.containing(pos);
            if (!level.isInWorldBounds(block) || !level.getWorldBorder().isWithinBounds(block))
                throw new IllegalArgumentException("Spawn outside world");
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, block.getX(), block.getZ());
            at = new Anchor(new Vec3(pos.x, y, pos.z), at.yaw() + 180);
        }
        place(spawn.npc(), at);
    }

    void teleport(Scene.Teleport teleport) {
        var at = ZoneService.anchor(teleport.anchor());
        if (at == null || !level.isInWorldBounds(at.blockPos()) || !level.getWorldBorder().isWithinBounds(at.blockPos()))
            throw new IllegalArgumentException("Invalid anchor " + teleport.anchor());
        if (Scene.PLAYER.equals(teleport.target())) {
            player.teleportTo(level, at.pos().x, at.pos().y, at.pos().z, at.yaw(), 0);
            player.fallDistance = 0;
        } else place(teleport.target(), at);
    }

    void look(Scene.Look look) {
        looks.put(look.npc(), look.at());
        faceTargets();
    }

    void faceTargets() {
        looks.forEach((id, at) -> {
            var mob = actor(id);
            var goal = target(at, true).pos();
            mob.lookAt(EntityAnchorArgument.Anchor.EYES, goal);
            mob.setYBodyRot(mob.getYRot());
            mob.getLookControl().setLookAt(goal.x, goal.y, goal.z, 30, 30);
        });
    }

    /** Короткі відрізки, обхід застрягання через 5/10 секунд (5.5). */
    boolean walk(Scene.Walk walk, int elapsed) {
        var mob = actor(walk.npc());
        var nav = mob.getNavigation();
        var point = target(walk.to(), false).pos();
        var delta = point.subtract(mob.position());
        double distance = delta.length() - walk.stopAt();
        if (distance <= 0 || walk.stopAt() == 0 && distance < 0.8) {
            nav.stop();
            return true;
        }
        if (elapsed == 0 || lastPosition == null || lastPosition.distanceToSqr(mob.position()) > 0.25) {
            lastPosition = mob.position();
            still = 0;
        }
        still++;
        var direction = delta.normalize();
        var goal = point.subtract(direction.scale(walk.stopAt()));
        boolean hidden = still >= 100 && (!player.hasLineOfSight(mob)
                || player.getLookAngle().dot(mob.position().subtract(player.position())) <= 0);
        if (hidden || still >= 200) {
            nav.stop();
            mob.teleportTo(goal.x, goal.y, goal.z);
            return true;
        }
        if (nav.isDone() || elapsed % 10 == 0) {
            var step = mob.position().add(direction.scale(Math.min(24, distance + Math.min(0.5, walk.stopAt()))));
            nav.moveTo(step.x, step.y, step.z, 1);
        }
        return false;
    }
}
