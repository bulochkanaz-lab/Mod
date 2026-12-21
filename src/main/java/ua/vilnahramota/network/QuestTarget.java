package ua.vilnahramota.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ua.vilnahramota.VilnaHramota;

import java.util.List;
import java.util.Optional;

/** Доповнення до мети М7. Позиція за розкладом для віддаленого NPC або місця креслення. */
public record QuestTarget(String quest, String objective, Optional<Vec3> scheduled,
                          Optional<ResourceLocation> material, List<BlockPos> blocks) implements CustomPacketPayload {
    public static final QuestTarget EMPTY = new QuestTarget("", "", Optional.empty(), Optional.empty(), List.of());
    public static final Type<QuestTarget> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "quest_target"));
    public static final StreamCodec<FriendlyByteBuf, QuestTarget> CODEC = StreamCodec.of((out, target) -> {
        out.writeUtf(target.quest);
        out.writeUtf(target.objective);
        out.writeOptional(target.scheduled, FriendlyByteBuf::writeVec3);
        out.writeOptional(target.material, FriendlyByteBuf::writeResourceLocation);
        out.writeCollection(target.blocks, (buf, pos) -> buf.writeBlockPos(pos));
    }, in -> new QuestTarget(in.readUtf(), in.readUtf(), in.readOptional(FriendlyByteBuf::readVec3),
            in.readOptional(FriendlyByteBuf::readResourceLocation), in.readList(buf -> buf.readBlockPos())));

    public QuestTarget {
        blocks = List.copyOf(blocks);
    }

    @Override public Type<QuestTarget> type() { return TYPE; }

    public boolean matches(StorySnapshot.Goal goal) {
        return quest.equals(goal.quest()) && objective.equals(goal.objective());
    }

    public BlockState state() {
        return BuiltInRegistries.BLOCK.get(material.orElseThrow()).defaultBlockState();
    }

    /** Однакове трасування для підсвітки й серверної перевірки. Реальні блоки закривають креслення. */
    public Optional<BlockPos> pick(Player player) {
        if (blocks.isEmpty()) return Optional.empty();
        var level = player.level();
        var eyes = player.getEyePosition();
        var end = eyes.add(player.getLookAngle().scale(player.blockInteractionRange()));
        end = level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player)).getLocation();
        var block = state();
        BlockPos nearest = null;
        for (var pos : blocks) {
            if (!level.hasChunkAt(pos) || !level.isEmptyBlock(pos)) continue;
            var hit = block.getShape(level, pos).clip(eyes, end, pos);
            if (hit != null) {
                nearest = pos;
                end = hit.getLocation();
            }
        }
        return Optional.ofNullable(nearest);
    }

    /** Клієнт передає тільки місце кліку. Матеріал і дозвіл завжди визначає сервер. */
    public record Place(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Place> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "place_blueprint"));
        public static final StreamCodec<FriendlyByteBuf, Place> CODEC = StreamCodec.of(
                (out, request) -> out.writeBlockPos(request.pos), in -> new Place(in.readBlockPos()));

        @Override public Type<Place> type() { return TYPE; }
    }
}
