package ua.vilnahramota.server.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.server.story.StoryService;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Перевірка абсолютних позицій карти лише у світі runGameTestServer. */
@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldGameTests {
    @GameTest(template = "test/empty")
    public static void greyboxAndProtection(GameTestHelper test) throws Exception {
        test.assertTrue(GameTestHooks.isGametestServer(), "Use runGameTestServer");
        var level = test.getLevel();
        var server = level.getServer();
        var dispatcher = server.getCommands().getDispatcher();
        var source = server.createCommandSourceStack();
        var city = ZoneService.anchor("count.gate").blockPos();
        var wild = ZoneService.anchor("meadow.wake").blockPos();
        var player = FakePlayerFactory.getMinecraft(level);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        // Gradle повторно відкриває run/world при наступному прогоні.
        if (!ZoneService.isStoryWorld(level)) {
            level.setBlockAndUpdate(city, Blocks.DIRT.defaultBlockState());
            test.assertTrue(dispatcher.execute("vg greybox", source) == 0, "refuse occupied area");
            test.assertFalse(ZoneService.isStoryWorld(level), "failed generation must not enable protection");
            test.assertTrue(player.gameMode.destroyBlock(city), "ordinary world must allow building");
        }

        test.assertTrue(dispatcher.execute("vg greybox", source) == 1, "generate map");
        test.assertTrue(dispatcher.execute("vg greybox", source) == 1, "repeat generation");
        test.assertTrue(ZoneService.isStoryWorld(level), "greybox marker");
        var reachable = walkableFrom(level, wild);
        for (String name : ZoneService.names()) {
            var pos = ZoneService.anchor(name).blockPos();
            test.assertTrue(reachable.contains(pos), "unreachable anchor " + name);
            boolean sign = false;
            for (var direction : Direction.Plane.HORIZONTAL) {
                sign |= Greybox.hasLabel(level, pos.relative(direction), name);
            }
            test.assertTrue(sign, "missing label " + name);
        }
        test.assertFalse(player.gameMode.destroyBlock(city.below()), "survival city break");
        placeDirt(player, city);
        test.assertTrue(level.isEmptyBlock(city), "survival city place");
        placeDirt(player, wild);
        test.assertTrue(level.getBlockState(wild).is(Blocks.DIRT), "wild place");
        test.assertTrue(player.gameMode.destroyBlock(wild), "wild break");
        test.assertFalse(player.gameMode.destroyBlock(ZoneService.anchor("bridge.scale").blockPos().below()), "quest break");

        test.assertTrue(ZoneService.at(city).id().equals("count"), "count subzone");
        checkProtection(test, player, city, wild);
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        placeDirt(player, city);
        test.assertTrue(level.getBlockState(city).is(Blocks.DIRT), "creative place");
        test.assertTrue(player.gameMode.destroyBlock(city), "creative break");
        var author = player.createCommandSourceStack().withPermission(2);
        test.assertTrue(dispatcher.execute("vg zone", author) == 1, "zone command");
        test.assertTrue(dispatcher.execute("vg anchor list", author) == ZoneService.names().size(), "list command");
        player.moveTo(Vec3.atBottomCenterOf(city));
        test.assertTrue(dispatcher.execute("vg anchor set count.gate", author) == 1, "set command");
        test.assertTrue(ZoneService.anchor("count.gate").pos().equals(player.position()), "stored anchor");
        test.assertTrue(dispatcher.execute("vg anchor tp meadow.wake", author) == 1, "tp command");
        test.succeed();
    }

    /** У стартовій карті кожен якір має бути досяжним пішки, навіть без стрибків. */
    private static Set<BlockPos> walkableFrom(Level level, BlockPos start) {
        var bounds = ZoneService.byId("forest");
        var open = new ArrayDeque<BlockPos>();
        var seen = new HashSet<BlockPos>();
        open.add(start);
        while (!open.isEmpty()) {
            var pos = open.removeFirst();
            if (!bounds.contains(pos) || seen.contains(pos) || level.isEmptyBlock(pos.below())
                    || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())) continue;
            seen.add(pos);
            for (var direction : Direction.Plane.HORIZONTAL) open.add(pos.relative(direction));
        }
        return seen;
    }

    private static void checkProtection(GameTestHelper test, FakePlayer player, BlockPos city, BlockPos wild) {
        var level = test.getLevel();
        var house = ZoneService.byId("house_13");
        var facade = house.from().atY(city.getY()).south();
        var inside = facade.east();
        String flag = house.ownerFlag();
        boolean initial = StoryService.getState(level).flags().contains(flag);
        try {
            StoryService.setFlag(level.getServer(), flag, false);
            placeDirt(player, inside);
            test.assertTrue(level.isEmptyBlock(inside), "plot before purchase");
            StoryService.setFlag(level.getServer(), flag, true);
            placeDirt(player, inside);
            test.assertTrue(level.getBlockState(inside).is(Blocks.DIRT), "owned plot");
            placeDirt(player, facade);
            test.assertTrue(level.isEmptyBlock(facade), "outer shell");
        } finally {
            level.removeBlock(inside, false);
            level.removeBlock(facade, false);
            StoryService.setFlag(level.getServer(), flag, initial);
        }
        var edge = ZoneService.byId("city").from().atY(city.getY());
        test.assertTrue(EventHooks.onPistonMovePre(level, edge.west(), Direction.EAST, true), "piston entering city");
        test.assertTrue(EventHooks.onPistonMovePre(level, city, Direction.UP, true), "piston in city");
        test.assertFalse(EventHooks.onPistonMovePre(level, wild, Direction.UP, true), "piston in wild");
        test.assertTrue(EventHooks.fireFluidPlaceBlockEvent(level, city, city.above(), Blocks.STONE.defaultBlockState()).isAir(),
                "fluid cannot replace city blocks");
        test.assertTrue(NeoForge.EVENT_BUS.post(new BlockEvent.FarmlandTrampleEvent(level, city,
                Blocks.FARMLAND.defaultBlockState(), 2, player)).isCanceled(), "trampling");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        test.assertTrue(blocked(player, city.below()), "bucket");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL));
        test.assertTrue(blocked(player, city.below()), "fire starter");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var allowed = ZoneService.anchor("count.barracks_chest").blockPos();
        try {
            level.setBlockAndUpdate(city, Blocks.CHEST.defaultBlockState());
            level.setBlockAndUpdate(allowed, Blocks.CHEST.defaultBlockState());
            test.assertTrue(blocked(player, city), "city chest");
            test.assertFalse(blocked(player, allowed), "barracks chest");
            level.setBlockAndUpdate(city, Blocks.STONE_BUTTON.defaultBlockState());
            test.assertFalse(blocked(player, city), "button");
            level.setBlockAndUpdate(city, Blocks.DIRT.defaultBlockState());
            var center = Vec3.atCenterOf(city);
            level.explode(null, center.x, center.y, center.z, 2, Level.ExplosionInteraction.TNT);
            test.assertTrue(level.getBlockState(city).is(Blocks.DIRT), "explosion");
        } finally {
            level.removeBlock(city, false);
            level.removeBlock(allowed, false);
        }
        test.assertTrue(EntityType.ZOMBIE.create(level, null, city, MobSpawnType.NATURAL, false, false) == null,
                "monster spawn in city");
        var zombie = EntityType.ZOMBIE.create(level, null, wild, MobSpawnType.NATURAL, false, false);
        test.assertTrue(zombie != null, "monster spawn in wild");
        zombie.moveTo(Vec3.atBottomCenterOf(city));
        test.assertFalse(EventHooks.canEntityGrief(level, zombie), "mob griefing");
    }

    private static boolean blocked(FakePlayer player, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        return CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit).isCanceled();
    }

    private static void placeDirt(FakePlayer player, BlockPos pos) {
        var stack = new ItemStack(Items.DIRT);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }
}
