package ua.vilnahramota.server.world;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Б15: за сюжетну ніч пшениця в лісі росте на 3 стадії, а в захищеному місті — ні. */
@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NightGrowthGameTests {
    private NightGrowthGameTests() {
    }

    @GameTest(template = "test/empty", batch = "night_growth")
    public static void cropsGrowOnlyWhereThePlayerMayBuild(GameTestHelper test) throws Exception {
        ServerLevel level = test.getLevel();
        if (!ZoneService.isStoryWorld(level)) {
            ZoneService.generate(level);
        }
        BlockPos wild = BlockPos.containing(ZoneService.anchor("meadow.wake").pos()).offset(3, 0, 0);
        BlockPos city = BlockPos.containing(ZoneService.anchor("market.walk_start").pos()).offset(0, 0, 3);
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (BlockPos pos : List.of(wild, wild.below(), city, city.below())) {
            before.put(pos, level.getBlockState(pos));
        }
        try {
            for (BlockPos pos : List.of(wild, city)) {
                level.setBlock(pos.below(), Blocks.FARMLAND.defaultBlockState(), 2);
                level.setBlock(pos, Blocks.WHEAT.defaultBlockState(), 2);
            }
            test.assertTrue(ZoneProtection.buildable(level, wild), "the meadow is wild");
            test.assertFalse(ZoneProtection.buildable(level, city), "the market is protected");

            night(level, wild, city);
            test.assertTrue(age(level, wild) == 3, "one night: 3 stages, got " + age(level, wild));
            test.assertTrue(age(level, city) == 0, "nothing grows in the protected city");

            night(level, wild, city);
            night(level, wild, city);
            test.assertTrue(age(level, wild) == 7, "ripe wheat stays ripe, got " + age(level, wild));
        } finally {
            before.forEach((pos, state) -> level.setBlock(pos, state, 2));
        }
        test.succeed();
    }

    private static void night(ServerLevel level, BlockPos... positions) {
        for (BlockPos pos : positions) {
            NightGrowth.grow(level, level.getChunkAt(pos));
        }
    }

    private static int age(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof CropBlock crop ? crop.getAge(state) : -1;
    }
}
