package ua.vilnahramota.server.world;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.util.GsonHelper;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Межі включні з обох боків (TECH_SPEC 4.1). */
public record Zone(String id, Type type, BlockPos from, BlockPos to, int shell, String ownerFlag,
                   List<String> editable, List<String> chests) {
    public enum Type { WILD, CITY, PLOT, QUEST }

    static Zone read(String id, JsonObject data) {
        Type type = Type.valueOf(GsonHelper.getAsString(data, "type").toUpperCase(Locale.ROOT));
        BlockPos from = BlockPos.CODEC.parse(JsonOps.INSTANCE, data.get("from")).getOrThrow();
        BlockPos to = BlockPos.CODEC.parse(JsonOps.INSTANCE, data.get("to")).getOrThrow();
        int shell = GsonHelper.getAsInt(data, "shell", 0);
        if (from.getX() > to.getX() || from.getY() > to.getY() || from.getZ() > to.getZ() || shell < 0) {
            throw new IllegalArgumentException("Invalid bounds for zone " + id);
        }
        return new Zone(id, type, from, to, shell, GsonHelper.getAsString(data, "owner_flag", ""),
                names(data, "editable"), names(data, "chests"));
    }

    private static List<String> names(JsonObject data, String key) {
        return data.has(key) ? Codec.STRING.listOf().parse(JsonOps.INSTANCE, data.get(key)).getOrThrow() : List.of();
    }

    public boolean contains(BlockPos pos) {
        return inside(pos, 0);
    }

    private boolean inside(BlockPos pos, int margin) {
        return pos.getX() >= from.getX() + margin && pos.getX() <= to.getX() - margin
                && pos.getY() >= from.getY() + margin && pos.getY() <= to.getY() - margin
                && pos.getZ() >= from.getZ() + margin && pos.getZ() <= to.getZ() - margin;
    }

    long volume() {
        return (to.getX() - (long) from.getX() + 1) * (to.getY() - from.getY() + 1) * (to.getZ() - from.getZ() + 1);
    }

    boolean owned(Set<String> flags) {
        return type == Type.PLOT && !ownerFlag.isEmpty() && flags.contains(ownerFlag);
    }

    boolean canBuild(BlockPos pos, Set<String> flags, boolean marked) {
        return switch (type) {
            case WILD -> true;
            case CITY -> false;
            case PLOT -> owned(flags) && inside(pos, shell);
            case QUEST -> marked;
        };
    }
}
