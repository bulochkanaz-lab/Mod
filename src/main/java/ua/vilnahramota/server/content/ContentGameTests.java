package ua.vilnahramota.server.content;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Condition;
import ua.vilnahramota.core.content.ContentSet;
import ua.vilnahramota.core.content.Effect;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.server.story.StoryService;

import java.util.List;

/**
 * М2 у справжньому сервері (runGameTestServer): контент завантажено слухачем перезавантаження,
 * а умови й ефекти з предметами працюють на гравці. Формат і перевірки покривають тести JUnit.
 */
@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContentGameTests {
    private ContentGameTests() {
    }

    @GameTest(template = "test/empty")
    public static void contentLoadsAndEffectsReachThePlayer(GameTestHelper test) {
        ContentSet content = ContentLoader.current();
        test.assertTrue(content.balance().isPresent(), "balance.json was not loaded by ContentLoader");

        MinecraftServer server = test.getLevel().getServer();
        FakePlayer player = FakePlayerFactory.getMinecraft(test.getLevel());
        player.getInventory().clearContent();
        StoryState start = StoryService.reset(server);
        test.assertTrue(start.scales().trustZlata() == content.balance().get().start().trustZlata(),
                "new game must take trust_zlata from balance.json");

        StoryService.applyEffects(player, List.of(
                new Effect.GiveItem("minecraft:bread", 20),
                new Effect.AddCoins(10),
                new Effect.AddScale(Scale.TRUST_ZLATA, 5),
                new Effect.SetFlag("m2.gametest", true),
                new Effect.PlaySound("minecraft:block.note_block.flute", 1f, 1.1892f)));
        test.assertTrue(StoryService.test(player, new Condition.HasItem("minecraft:bread", 20)), "give_item: 20 bread");
        test.assertTrue(StoryService.test(player, new Condition.All(List.of(
                new Condition.CoinsMin(10),
                new Condition.Flag("m2.gametest"),
                new Condition.ScaleMin(Scale.TRUST_ZLATA, start.scales().trustZlata() + 5)))), "state effects");

        StoryService.applyEffects(player, List.of(new Effect.TakeItem("minecraft:bread", 16)));
        test.assertTrue(StoryService.test(player, new Condition.HasItem("minecraft:bread", 4)), "take_item leaves 4");
        test.assertFalse(StoryService.test(player, new Condition.HasItem("minecraft:bread", 5)), "take_item took 16");

        player.getInventory().clearContent();
        StoryService.reset(server);
        test.succeed();
    }
}
