package ua.vilnahramota.server.world;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.QuestState;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.story.QuestService;
import ua.vilnahramota.server.story.StoryService;

@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlueprintGameTests {
    @GameTest(template = "test/empty", batch = "blueprints")
    public static void repairInSurvival(GameTestHelper test) throws Exception {
        test.assertTrue(GameTestHooks.isGametestServer(), "Use runGameTestServer");
        var level = test.getLevel();
        var server = level.getServer();
        if (!ZoneService.isStoryWorld(level)) ZoneService.generate(level);
        var player = FakePlayerFactory.getMinecraft(level);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        var start = StoryService.reset(server);
        var roof = ZoneService.blueprint("dokiia_roof").positions();
        test.assertTrue(roof.size() == 6 && roof.stream().allMatch(level::isEmptyBlock), "six empty positions");
        BlockPos first = roof.getFirst();
        try {
            StoryService.apply(server, new StoryEvent.StartQuest("walk1.roof"));
            var person = ZoneService.anchor("market.dokiia").pos();
            test.assertTrue(Blueprints.view(player).scheduled().orElseThrow().equals(person), "schedule");
            test.assertFalse(Blueprints.place(player, first), "not before talk");
            var npc = NpcDirector.claim(level, "dokiia");
            player.moveTo(person.add(0, 0, -2));
            test.assertTrue(player.interactOn(npc, InteractionHand.MAIN_HAND).consumesAction(), "NPC click");
            player.interactOn(npc, InteractionHand.MAIN_HAND);
            test.assertTrue(player.getInventory().countItem(Items.OAK_SLAB) == 6, "one set of slabs");
            test.assertTrue(Blueprints.view(player).blocks().equals(roof), "real blueprint");
            var anchor = ZoneService.anchor("market.dokiia_roof").pos();
            test.assertTrue(QuestService.goal(player).orElseThrow().target().orElseThrow().equals(anchor), "HUD target");
            player.moveTo(ZoneService.anchor("market.walk_start").pos());
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(first));
            test.assertFalse(Blueprints.place(player, first), "out of reach");
            var slabs = player.getMainHandItem();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BIRCH_SLAB));
            player.moveTo(anchor);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atBottomCenterOf(first).add(0, .25, 0));
            test.assertFalse(Blueprints.place(player, first), "wrong slab");
            player.setItemInHand(InteractionHand.MAIN_HAND, slabs);
            test.assertFalse(Blueprints.place(player, first.west()), "outside plan");
            test.assertFalse(Blueprints.place(player, roof.getLast()), "not aimed");
            var obstacle = first.below();
            test.assertTrue(level.isEmptyBlock(obstacle), "empty below");
            try {
                level.setBlockAndUpdate(obstacle, Blocks.STONE.defaultBlockState());
                test.assertFalse(Blueprints.place(player, first), "behind wall");
            } finally {
                level.removeBlock(obstacle, false);
            }
            int placed = 0;
            for (var pos : roof) {
                player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atBottomCenterOf(pos).add(0, .25, 0));
                test.assertTrue(Blueprints.place(player, pos), "place " + pos + " picked " + Blueprints.view(player).pick(player));
                test.assertTrue(level.getBlockState(pos).is(Blocks.OAK_SLAB), "correct material");
                test.assertFalse(Blueprints.place(player, pos), "duplicate");
                test.assertTrue(player.getInventory().countItem(Items.OAK_SLAB) == 6 - ++placed, "one spent");
                test.assertFalse(player.gameMode.destroyBlock(pos), "still protected");
            }
            var after = StoryService.getState(player);
            test.assertTrue(after.progress().quests().get("walk1.roof").status().equals(QuestState.DONE), "done");
            test.assertTrue(after.patches().contains("dokiia_roof_fixed"), "patch");
            test.assertTrue(after.purse().coins() == start.purse().coins() + 10, "coins");
            test.assertTrue(after.scales().trustZlata() == start.scales().trustZlata() + 5, "trust");
            test.assertTrue(after.scales().respectCity() == start.scales().respectCity() + 5, "respect");
            test.assertTrue(Blueprints.view(player).blocks().isEmpty(), "no preview after completion");
        } finally {
            NpcDirector.release(level, "dokiia");
            roof.forEach(pos -> level.removeBlock(pos, false));
            player.getInventory().clearContent();
            StoryService.reset(server);
        }
        test.succeed();
    }
}
