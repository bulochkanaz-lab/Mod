package ua.vilnahramota.server.world;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.properties.BedPart;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Платформи й стежки мають спільну висоту. Стіни відкриті з усіх чотирьох боків. */
record Greybox(int floorY, Zone bounds, List<Zone> platforms, List<List<String>> routes,
               Map<String, List<BlockPos>> posts, List<String> beds) {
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
        var beds = data.has("beds") ? Codec.STRING.listOf().parse(JsonOps.INSTANCE, data.get("beds")).getOrThrow() : List.<String>of();
        if (!anchors.keySet().containsAll(beds)) throw new IllegalArgumentException("Unknown bed anchor");
        return new Greybox(floorY, bounds, platforms.stream().map(byId::get).toList(), routes, posts, beds);
    }

    /** Спочатку перевіряємо весь план, щоб не пошкодити вже забудований світ. */
    void generate(ServerLevel level, Map<String, Anchor> anchors) {
        var plan = plan(anchors);
        var placedBeds = placedBeds(level, anchors);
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
                    if (!plan.blocks.containsKey(above) && !level.isEmptyBlock(above) && !placedBeds.contains(above)) {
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
        placeBeds(level, anchors);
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

    /**
     * М9: ліжка біля якорів (солома в темниці, барак графа), щоб розділ 1 можна було пройти й на сірій карті.
     * Не входять у план, тож старі сірі карти будуються повторно як раніше. На самому якорі можна стояти, а ліжко
     * поруч: туди, куди дивиться якір, або в інший бік, якщо там уже табличка. Лише на вільне місце над підлогою.
     */
    private void placeBeds(ServerLevel level, Map<String, Anchor> anchors) {
        for (String name : beds) {
            var anchor = anchors.get(name).blockPos();
            if (!placedBeds(level, Map.of(name, anchors.get(name))).isEmpty()) continue;
            var facing = Direction.fromYRot(anchors.get(name).yaw());
            var directions = new java.util.ArrayList<Direction>(List.of(facing));
            Direction.Plane.HORIZONTAL.forEach(direction -> { if (direction != facing) directions.add(direction); });
            for (var direction : directions) {
                var foot = anchor.relative(direction);
                var head = foot.relative(direction);
                if (!level.isEmptyBlock(foot) || !level.isEmptyBlock(head) || level.isEmptyBlock(head.below())
                        || level.isEmptyBlock(foot.below())) continue;
                var bed = Blocks.YELLOW_BED.defaultBlockState().setValue(BedBlock.FACING, direction);
                level.setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                level.setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                break;
            }
        }
    }

    /** Обидві половини ліжок, які вже стоять біля якорів ліжок: повторна сіра карта їх не вважає перешкодою. */
    private java.util.Set<BlockPos> placedBeds(ServerLevel level, Map<String, Anchor> anchors) {
        var placed = new java.util.HashSet<BlockPos>();
        for (String name : beds) {
            var anchor = anchors.get(name);
            if (anchor == null) continue;
            for (var direction : Direction.Plane.HORIZONTAL) {
                var foot = anchor.blockPos().relative(direction);
                var state = level.getBlockState(foot);
                if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.FOOT) {
                    placed.add(foot);
                    placed.add(foot.relative(BedBlock.getConnectedDirection(state)));
                }
            }
        }
        return placed;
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
            for (int i = 1; i < route.size(); i++) {
                plan.path(points.get(route.get(i - 1)), points.get(route.get(i)), route.get(i).startsWith("road.ride_"));
            }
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

        void path(BlockPos a, BlockPos b, boolean riding) {
            int dx = b.getX() - a.getX(), dz = b.getZ() - a.getZ(), dy = b.getY() - a.getY();
            int length = Math.max(Math.abs(dx), Math.abs(dz));
            if (Math.abs(dy) > length) throw new IllegalArgumentException(b.toShortString());
            for (int i = 0; i <= length; i++) {
                double t = (double) i / Math.max(1, length);
                BlockPos center = a.offset((int) Math.round(dx * t), (int) Math.round(dy * t), (int) Math.round(dz * t));
                if (riding) {
                    // Узбіччя для пари коней на поворотах без заміни наявних платформ.
                    for (int w = -3; w <= 3; w++) {
                        blocks.putIfAbsent(Math.abs(dx) >= Math.abs(dz) ? center.south(w) : center.east(w), Blocks.STONE);
                    }
                }
                for (int w = -1; w <= 1; w++) {
                    var pos = Math.abs(dx) >= Math.abs(dz) ? center.south(w) : center.east(w);
                    blocks.put(pos, Blocks.LIGHT_GRAY_CONCRETE);
                }
            }
        }
    }
}
