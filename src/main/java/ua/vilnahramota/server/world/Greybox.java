package ua.vilnahramota.server.world;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Платформи й стежки мають спільну висоту. Стіни відкриті з усіх чотирьох боків. */
record Greybox(int floorY, Zone bounds, List<Zone> platforms, List<List<String>> routes,
               Map<String, List<BlockPos>> posts) {
    static Greybox read(JsonObject data, List<Zone> zones, Map<String, Anchor> anchors) {
        var platforms = Codec.STRING.listOf().parse(JsonOps.INSTANCE, data.get("platforms")).getOrThrow();
        var routes = Codec.STRING.listOf().listOf().parse(JsonOps.INSTANCE, data.get("routes")).getOrThrow();
        var byId = zones.stream().collect(Collectors.toMap(Zone::id, Function.identity()));
        var bounds = byId.get("forest");
        if (bounds == null || bounds.type() != Zone.Type.WILD ||
                bounds.to().getX() - (long) bounds.from().getX() + 1 > 1024 ||
                bounds.to().getZ() - (long) bounds.from().getZ() + 1 > 1024) {
            throw new IllegalArgumentException("Invalid map bounds (TECH_SPEC 2.7)");
        }
        if (!byId.keySet().containsAll(platforms)) throw new IllegalArgumentException("Unknown greybox platform");
        int floorY = GsonHelper.getAsInt(data, "floor_y");
        for (Zone zone : zones) {
            if (!bounds.contains(zone.from()) || !bounds.contains(zone.to())
                    || floorY < zone.from().getY() || floorY >= zone.to().getY()) {
                throw new IllegalArgumentException("Invalid greybox bounds for " + zone.id());
            }
        }
        for (var route : routes) {
            for (var name : route) {
                if (!platforms.contains(name) && !anchors.containsKey(name)) {
                    throw new IllegalArgumentException("Unknown waypoint " + name);
                }
            }
        }
        var posts = Codec.unboundedMap(Codec.STRING, BlockPos.CODEC.listOf()).parse(JsonOps.INSTANCE,
                GsonHelper.getAsJsonObject(data, "posts", new JsonObject())).getOrThrow();
        if (!anchors.keySet().containsAll(posts.keySet())) throw new IllegalArgumentException("Unknown post anchor");
        return new Greybox(floorY, bounds, platforms.stream().map(byId::get).toList(), routes, posts);
    }

    /** Спочатку перевіряємо весь план, щоб не пошкодити вже забудований світ. */
    void generate(ServerLevel level, Map<String, Anchor> anchors) {
        var plan = plan(anchors);
        for (var entry : plan.blocks.entrySet()) {
            var pos = entry.getKey();
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
                throw new IllegalArgumentException(pos.toShortString());
            }
            var existing = level.getBlockState(pos);
            // На старій сірій карті новий якір може потрапити на кам'яну підлогу.
            // Лишаємо блок на місці й так само перевіряємо вільне місце над ним.
            boolean oldFloor = pos.getY() == floorY && entry.getValue() == Blocks.POLISHED_ANDESITE
                    && existing.is(Blocks.STONE) && ZoneService.isStoryWorld(level);
            if (!oldFloor && !existing.isAir() && (!existing.is(entry.getValue()) ||
                    (plan.labels.containsKey(pos) && !hasLabel(level, pos, plan.labels.get(pos))))) {
                throw new IllegalArgumentException(pos.toShortString());
            }
            if (pos.getY() == floorY) {
                for (int dy = 1; dy <= 2; dy++) {
                    var above = pos.above(dy);
                    if (!plan.blocks.containsKey(above) && !level.isEmptyBlock(above)) {
                        throw new IllegalArgumentException(above.toShortString());
                    }
                }
            }
        }
        plan.blocks.forEach((pos, block) -> {
            if (level.isEmptyBlock(pos)) {
                level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        });
        plan.labels.forEach((pos, name) -> {
            if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign) || sign.isWaxed()) return;
            SignText text = new SignText();
            // Технічні ідентифікатори з карти розбиваємо на короткі рядки.
            for (int i = 0; i < 4 && i * 12 < name.length(); i++) {
                text = text.setMessage(i, Component.literal(name.substring(i * 12, Math.min(name.length(), (i + 1) * 12))));
            }
            sign.setText(text, true);
            sign.setText(text, false);
            sign.setWaxed(true);
        });
    }

    static boolean hasLabel(ServerLevel level, BlockPos pos, String name) {
        if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign) || !sign.isWaxed()) return false;
        var label = new StringBuilder();
        for (var line : sign.getFrontText().getMessages(false)) label.append(line.getString());
        return name.contentEquals(label);
    }

    private Plan plan(Map<String, Anchor> anchors) {
        var plan = new Plan();
        var points = new LinkedHashMap<String, BlockPos>();
        for (Zone zone : platforms) {
            int x0 = zone.from().getX(), x1 = zone.to().getX();
            int z0 = zone.from().getZ(), z1 = zone.to().getZ();
            points.put(zone.id(), new BlockPos(Math.floorDiv(x0 + x1 + 1, 2), floorY, Math.floorDiv(z0 + z1 + 1, 2)));
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    boolean edgeX = x == x0 || x == x1;
                    boolean edgeZ = z == z0 || z == z1;
                    var floor = new BlockPos(x, floorY, z);
                    plan.blocks.put(floor, edgeX || edgeZ ? Blocks.GRAY_CONCRETE : Blocks.STONE);
                    if (edgeX && edgeZ) {
                        for (int height = 1; height <= 3; height++) plan.blocks.put(floor.above(height), Blocks.GRAY_CONCRETE);
                    }
                }
            }
        }
        anchors.forEach((name, anchor) -> {
            if (!bounds.contains(anchor.blockPos()) || points.containsKey(name) || name.length() > 48) {
                throw new IllegalArgumentException(anchor.blockPos().toShortString());
            }
            points.put(name, anchor.blockPos().below());
        });
        for (var route : routes) {
            for (int i = 1; i < route.size(); i++) plan.path(points.get(route.get(i - 1)), points.get(route.get(i)));
        }
        points.forEach((name, floor) -> {
            plan.blocks.put(floor, Blocks.POLISHED_ANDESITE);
            plan.blocks.remove(floor.above());
            plan.blocks.remove(floor.above(2));
        });
        points.forEach((name, floor) -> {
            for (var direction : Direction.Plane.HORIZONTAL) {
                var base = floor.relative(direction);
                if (points.containsValue(base) || plan.blocks.containsKey(base.above())) continue;
                plan.blocks.putIfAbsent(base, Blocks.STONE);
                plan.blocks.put(base.above(), Blocks.OAK_SIGN);
                plan.labels.put(base.above(), name);
                return;
            }
            throw new IllegalArgumentException(floor.toShortString());
        });
        // Опори під дахом на тестовій карті. Позиції відносно якоря з map.json.
        posts.forEach((name, offsets) -> {
            var origin = anchors.get(name).blockPos();
            for (var offset : offsets) {
                var pos = origin.offset(offset);
                if (!bounds.contains(pos) || points.containsValue(pos.below()) || plan.blocks.containsKey(pos)) {
                    throw new IllegalArgumentException(pos.toShortString());
                }
                plan.blocks.put(pos, Blocks.OAK_FENCE);
            }
        });
        return plan;
    }

    private static final class Plan {
        final Map<BlockPos, Block> blocks = new LinkedHashMap<>();
        final Map<BlockPos, String> labels = new LinkedHashMap<>();

        void path(BlockPos a, BlockPos b) {
            int dx = b.getX() - a.getX(), dz = b.getZ() - a.getZ(), dy = b.getY() - a.getY();
            int length = Math.max(Math.abs(dx), Math.abs(dz));
            if (Math.abs(dy) > length) throw new IllegalArgumentException(b.toShortString());
            for (int i = 0; i <= length; i++) {
                double t = (double) i / Math.max(1, length);
                BlockPos center = a.offset((int) Math.round(dx * t), (int) Math.round(dy * t), (int) Math.round(dz * t));
                for (int w = -1; w <= 1; w++) {
                    var pos = Math.abs(dx) >= Math.abs(dz) ? center.south(w) : center.east(w);
                    blocks.put(pos, Blocks.LIGHT_GRAY_CONCRETE);
                }
            }
        }
    }
}
