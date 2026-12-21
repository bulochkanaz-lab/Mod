package ua.vilnahramota.server.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.bus.api.SubscribeEvent;
import ua.vilnahramota.core.content.Balance;
import ua.vilnahramota.server.story.NightPassedEvent;

import java.util.HashSet;
import java.util.Set;

/**
 * Б15: сюжетний день короткий, тож за сюжетну ніч рослини на дозволених ділянках виростають на 3 стадії
 * (balance.json, night.crop_stages). Дозволені ділянки — ті, де гравцеві можна будувати (ZoneProtection).
 *
 * Як і ваніль, ростуть лише рослини в завантажених чанках навколо гравців. Рослини — грядки (пшениця, морква,
 * картопля, буряк) і стебла гарбуза й кавуна.
 */
public final class NightGrowth {
    private NightGrowth() {
    }

    @SubscribeEvent
    public static void night(NightPassedEvent event) {
        ServerLevel level = event.getLevel();
        int radius = level.getServer().getPlayerList().getViewDistance();
        Set<ChunkPos> seen = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            ChunkPos center = player.chunkPosition();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    ChunkPos pos = new ChunkPos(center.x + dx, center.z + dz);
                    LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                    if (chunk != null && seen.add(pos)) {
                        grow(level, chunk);
                    }
                }
            }
        }
    }

    /** Ріст за одну ніч у чанку. Повертає, скільки рослин виросло. */
    public static int grow(ServerLevel level, LevelChunk chunk) {
        int stages = Balance.current().night().cropStages();
        int grown = 0;
        LevelChunkSection[] sections = chunk.getSections();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(NightGrowth::plant)) {
                continue;
            }
            int bottom = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (!plant(state)) continue;
                        BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x, bottom + y, chunk.getPos().getMinBlockZ() + z);
                        BlockState next = older(state, stages);
                        if (next != state && ZoneProtection.buildable(level, pos)) {
                            level.setBlock(pos, next, Block.UPDATE_CLIENTS);
                            grown++;
                        }
                    }
                }
            }
        }
        return grown;
    }

    private static boolean plant(BlockState state) {
        return state.getBlock() instanceof CropBlock || state.getBlock() instanceof StemBlock;
    }

    /** Та сама рослина на stages стадій старша, але не старша за дозрілу. */
    static BlockState older(BlockState state, int stages) {
        if (state.getBlock() instanceof CropBlock crop) {
            return crop.getStateForAge(Math.min(crop.getMaxAge(), crop.getAge(state) + stages));
        }
        if (state.getBlock() instanceof StemBlock) {
            return state.setValue(StemBlock.AGE, Math.min(StemBlock.MAX_AGE, state.getValue(StemBlock.AGE) + stages));
        }
        return state;
    }
}
