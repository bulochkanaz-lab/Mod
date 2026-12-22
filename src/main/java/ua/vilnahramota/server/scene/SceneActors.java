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
    /** Звідки до цілі вже прийшов перший актор сцени: решта з'являється з того самого боку. */
    private final Map<String, Float> approaches = new HashMap<>();
    private final Map<String, Integer> runners = new HashMap<>();
    private Vec3 lastPosition;
    private int still;

    /** Скільки бракує до stop_at, а NPC уже вважається на місці (пів блока). */
    private static final double ARRIVAL_TOLERANCE = 0.5;
    /** NPC ближче за це до місця, на тому ж рівні й стоїть NEAR_STILL_TICKS: він на місці. */
    private static final double NEAR_DISTANCE = 2;
    private static final int NEAR_STILL_TICKS = 40;

    /** Пошук місця для spawn з distance: крок по колу в градусах, місця в шерензі, скільки шляхів рахувати. */
    private static final int TURN = 15;
    private static final int[] RANK = {0, 2, -2, 4, -4};
    private static final double ELBOW = 1.5;
    private static final int PATH_CHECKS = 8;
    /** Шлях, що закінчується так близько до цілі (блоків по сітці), годиться: далі walk рахує його заново. */
    private static final int REACH = 8;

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
        actors.forEach((id, mob) -> {
            if (!runners.containsKey(id)) positions.put(id, new SceneResume.Pose(
                    mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), mob.getXRot()));
        });
        return new SceneResume(positions, looks, camera, black, java.util.List.of(), "");
    }

    void release() {
        runners.clear();
        actors.keySet().forEach(id -> NpcDirector.release(level, id));
        actors.clear();
    }

    boolean plays(String id) {
        return actors.containsKey(id);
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
        if (spawn.distance() == 0) place(spawn.npc(), at);
        else approach(spawn, at);
    }

    /**
     * М9: ставить NPC за distance блоків від цілі там, звідки він дійде. Спершу напрямок погляду (або той, звідки
     * вже прийшов перший актор), далі по колу. Інакше на мосту чи над урвищем лицарі з'являлися внизу, не доходили,
     * і варіант «здатися» зникав. Якщо шляху немає ні звідки (печера, стовп), стоїть найближче місце, а далі
     * вирішує таймаут кроку walk (Б2).
     */
    private void approach(Scene.Spawn spawn, Anchor center) {
        loadAround(center.blockPos(), spawn.distance());
        float front = approaches.getOrDefault(spawn.near(), center.yaw());
        Anchor best = null;
        float bestYaw = front;
        float bestLeft = Float.MAX_VALUE;
        int checks = 0;
        for (int turn = 0; turn <= 180 && checks < PATH_CHECKS && bestLeft > REACH; turn += TURN) {
            for (int side = turn % 180 == 0 ? 1 : -1; side <= 1 && bestLeft > REACH; side += 2) {
                float yaw = front + side * turn;
                var at = standing(spawn, center, yaw);
                if (at == null) continue;
                float left = pathLeft(place(spawn.npc(), at), center);
                checks++;
                if (best == null || left < bestLeft) {
                    best = at;
                    bestYaw = yaw;
                    bestLeft = left;
                }
            }
        }
        if (best == null) best = surface(center, front, spawn.distance(), 0);
        if (best == null) throw new IllegalArgumentException("Spawn outside world");
        place(spawn.npc(), best);
        approaches.put(spawn.near(), bestYaw);
    }

    /** Після входу в гру чанки навколо гравця ще вантажаться, а без них висота землі невідома. */
    private void loadAround(BlockPos center, int distance) {
        int radius = distance + 16;
        for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++) {
            for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
                level.getChunk(x, z);
            }
        }
    }

    /** Суха земля на висоті цілі (не вище й не нижче, ніж distance), де не стоїть інший актор, або null. */
    private Anchor standing(Scene.Spawn spawn, Anchor center, float yaw) {
        for (int aside : RANK) {
            var at = surface(center, yaw, spawn.distance(), aside);
            if (at == null) continue;
            boolean dry = level.getFluidState(at.blockPos().below()).isEmpty();
            boolean taken = actors.entrySet().stream().anyMatch(other -> !other.getKey().equals(spawn.npc())
                    && other.getValue().position().closerThan(at.pos(), ELBOW));
            if (dry && !taken && Math.abs(at.pos().y - center.pos().y) <= spawn.distance()) return at;
        }
        return null;
    }

    /** Поверхня в центрі блока на заданому напрямку й відстані, обличчям до цілі. За межею світу — null. */
    private Anchor surface(Anchor center, float yaw, int distance, int aside) {
        var pos = center.pos().add(Vec3.directionFromRotation(0, yaw).scale(distance))
                .add(Vec3.directionFromRotation(0, yaw + 90).scale(aside));
        var block = BlockPos.containing(pos);
        if (!level.isInWorldBounds(block) || !level.getWorldBorder().isWithinBounds(block)) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, block.getX(), block.getZ());
        return new Anchor(new Vec3(block.getX() + 0.5, y, block.getZ() + 0.5), yaw + 180);
    }

    /** Скільки блоків по сітці бракує шляху від NPC до цілі. */
    private float pathLeft(Mob mob, Anchor center) {
        mob.setOnGround(true); // щойно поставлений NPC ще не торкався землі, а без цього навігація шляху не шукає
        var path = mob.getNavigation().createPath(center.blockPos(), 1);
        return path == null ? Float.MAX_VALUE : path.getDistToTarget();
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

    void tickRunners() {
        runners.replaceAll((id, left) -> left - 1);
        runners.entrySet().removeIf(entry -> {
            var id = entry.getKey();
            var mob = actors.get(id);
            if (entry.getValue() > 0 && !mob.isRemoved() && !mob.getNavigation().isDone()) return false;
            actors.remove(id);
            NpcDirector.release(level, id);
            return true;
        });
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

    /** Ціль фіксуємо на початку пробігу. Кабан не повертає за героєм і не затримує загін. */
    private void passBy(Scene.Walk walk, Mob mob) {
        var center = target(walk.to(), false);
        float yaw = approaches.getOrDefault(walk.to(), center.yaw()) + 180;
        // moveTo скидає onGround. До першого тіка фізики навігація інакше не будує шлях.
        if (!level.isEmptyBlock(mob.blockPosition().below())) mob.setOnGround(true);
        for (int aside : new int[]{2, -2, 0}) {
            var end = surface(center, yaw, walk.passBy(), aside);
            if (end == null || Math.abs(end.pos().y - mob.getY()) > walk.passBy()) continue;
            var path = mob.getNavigation().createPath(end.blockPos(), 0);
            if (path != null && mob.getNavigation().moveTo(path, 1)) break;
        }
        runners.put(walk.npc(), walk.timeout().orElseThrow(() -> new IllegalArgumentException("pass_by needs timeout")) * 20);
    }

    /** Інші лицарі тримаються на крок позаду й розступаються з обох боків капітана. */
    private void follow(Scene.Walk walk, Mob leader, Vec3 direction) {
        var right = new Vec3(-direction.z, 0, direction.x);
        for (int i = 0; i < walk.followers().size(); i++) {
            var follower = actor(walk.followers().get(i));
            int flank = (i / 2 + 1) * (i % 2 == 0 ? -1 : 1);
            var position = leader.position().subtract(direction.scale(1.5 * Math.abs(flank))).add(right.scale(2 * flank));
            var path = follower.getNavigation().createPath(BlockPos.containing(position), 0);
            if (path != null) follower.getNavigation().moveTo(path, 1.1);
        }
    }

    /** Короткі відрізки, обхід застрягання через 5/10 секунд (5.5). */
    boolean walk(Scene.Walk walk, int elapsed) {
        var mob = actor(walk.npc());
        if (walk.passBy() > 0) {
            passBy(walk, mob);
            return true;
        }
        var nav = mob.getNavigation();
        var point = target(walk.to(), false).pos();
        var delta = point.subtract(mob.position());
        double distance = delta.length() - walk.stopAt();
        if (elapsed % 10 == 0 && !walk.followers().isEmpty()) follow(walk, mob, delta.normalize());
        // М9: NPC зупиняється в центрі блока, тож пів блока понад stop_at — це ще «дійшов».
        if (distance <= ARRIVAL_TOLERANCE || walk.stopAt() == 0 && distance < 0.8) {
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
        // М9: NPC стоїть на тому ж рівні менш ніж за 2 блоки від місця й 2 секунди не рухається: він дійшов.
        // Герой на стовпі чи в печері (Б2) сюди не потрапляє, бо там NPC нижче чи вище за мету.
        if (still >= NEAR_STILL_TICKS && distance < NEAR_DISTANCE && Math.abs(delta.y) <= 1) {
            nav.stop();
            return true;
        }
        // М9: крок з on_timeout сам каже, що робити, якщо NPC не дійшов (Б2: лицарі не дістануть героя в печері
        // чи на стовпі, і через 60 секунд «Хтось ударив ззаду»). Тоді телепорт із 5.5 не підміняє цей вихід.
        if ((hidden || still >= 200) && walk.onTimeout().isEmpty()) {
            nav.stop();
            mob.teleportTo(goal.x, goal.y, goal.z);
            return true;
        }
        if (nav.isDone() || elapsed % 10 == 0) {
            var step = mob.position().add(direction.scale(Math.min(24, distance + Math.min(0.5, walk.stopAt()))));
            // М9: точність 0 веде саме в блок кроку. Зі звичайною точністю 1 шлях закінчувався за блок до нього,
            // і NPC зупинявся, не дійшовши до stop_at.
            var path = nav.createPath(BlockPos.containing(step), 0);
            if (path != null) nav.moveTo(path, 1);
        }
        return false;
    }
}
