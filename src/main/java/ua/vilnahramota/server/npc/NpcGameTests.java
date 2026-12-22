package ua.vilnahramota.server.npc;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.server.story.StoryService;
import ua.vilnahramota.server.world.ZoneService;

import java.util.ArrayList;

@GameTestHolder(VilnaHramota.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NpcGameTests {
    @GameTest(template = "test/empty", batch = "npc", timeoutTicks = 1600)
    public static void schedules(GameTestHelper test) throws Exception {
        test.assertTrue(GameTestHooks.isGametestServer(), "Use runGameTestServer");
        var level = test.getLevel();
        var server = level.getServer();
        if (!ZoneService.isStoryWorld(level)) {
            test.assertTrue(server.getCommands().getDispatcher().execute("vg greybox", server.createCommandSourceStack()) == 1,
                    "generate map");
        }
        test.assertTrue(Schedule.all.values().stream().filter(s -> s.kind().equals("human")).count() >= 10, "ten people");
        var player = test.makeMockServerPlayerInLevel();
        var observers = new ArrayList<ServerPlayer>();
        observers.add(player);
        var state = StoryService.getState(level);
        for (Phase phase : Phase.values()) {
            Schedule.all.forEach((id, rule) -> {
                if (rule.sceneOnly()) {
                    test.assertTrue(NpcDirector.find(id) == null, "no scene-only actor in a schedule: " + id);
                    return;
                }
                var anchor = ZoneService.anchor(rule.target(phase));
                test.assertTrue(anchor != null, "anchor " + id + " " + phase);
                player.moveTo(anchor.pos());
                NpcDirector.update(level, state, phase);
                var actor = NpcDirector.find(id);
                test.assertTrue(actor != null && !actor.getType().canSerialize(), "transient " + id);
                NpcDirector.update(level, state, phase);
                test.assertTrue(actor == NpcDirector.find(id), "duplicate " + id);
                test.assertFalse(actor.hurt(level.damageSources().generic(), 100), "damage " + id);
            });
        }
        var point = ZoneService.anchor("market.dokiia");
        var market = new ChunkPos(point.blockPos());
        var from = new ChunkPos(ZoneService.anchor("market.paraska").blockPos());
        boolean addedMarket = level.setChunkForced(market.x, market.z, true);
        boolean addedFrom = level.setChunkForced(from.x, from.z, true);
        player.moveTo(ZoneService.anchor("market.walk_end").pos());
        level.getChunkSource().move(player);
        NpcDirector.update(level, state, Phase.MORNING);
        var dokiia = (StoryNpc) NpcDirector.find("dokiia");
        var source = server.createCommandSourceStack();
        server.getCommands().getDispatcher().execute("vg flag npc.dokiia.named true", source);
        NpcDirector.update(level, StoryService.getState(level), Phase.MORNING);
        test.assertTrue(dokiia.named(), "name revealed");
        StoryService.setFlag(server, "npc.dokiia.named", state.flags().contains("npc.dokiia.named"));
        var claimed = NpcDirector.claim(level, "dokiia", "market.dokiia");
        test.assertTrue(claimed == dokiia && !claimed.isPushable(), "scene claim");
        claimed.moveTo(ZoneService.anchor("market.paraska").pos());
        NpcDirector.update(level, state, Phase.NIGHT);
        test.assertTrue(claimed.getNavigation().isDone(), "schedule interrupted scene");
        NpcDirector.release(level, "dokiia");
        NpcDirector.update(level, state, Phase.MORNING);
        var start = dokiia.position();
        test.runAfterDelay(90, () -> {
            if (addedMarket) level.setChunkForced(market.x, market.z, false);
            if (addedFrom) level.setChunkForced(from.x, from.z, false);
            test.assertTrue(dokiia.isPushable() && dokiia.distanceToSqr(start) > 1,
                    "walk after scene " + dokiia.position() + " ticks=" + dokiia.tickCount + " removed=" + dokiia.isRemoved());
        });
        test.runAfterDelay(220, () -> {
            test.assertTrue(dokiia.distanceToSqr(point.pos()) < 2, "arrival after scene");
            // Спостерігачі тримають усі три частини міста в радіусі симуляції.
            for (String site : new String[]{"count.ditch_2", "bridge.view_reeds"}) {
                var observer = test.makeMockServerPlayerInLevel();
                observers.add(observer);
                observer.moveTo(ZoneService.anchor(site).pos());
                level.getChunkSource().move(observer);
            }
            level.setDayTime(1000);
        });
        test.runAfterDelay(620, () -> {
            checkArrival(test, Phase.MORNING);
            level.setDayTime(12000);
        });
        test.runAfterDelay(1020, () -> {
            checkArrival(test, Phase.EVENING);
            level.setDayTime(14000);
        });
        test.runAfterDelay(1420, () -> {
            checkArrival(test, Phase.NIGHT);
            level.setDayTime(1000);
            observers.forEach(server.getPlayerList()::remove);
            NpcDirector.update(level, state, Phase.MORNING);
            test.succeed();
        });
    }

    private static void checkArrival(GameTestHelper test, Phase phase) {
        Schedule.all.forEach((id, rule) -> {
            if (!rule.kind().equals("human")) return;
            var actor = NpcDirector.find(id);
            var point = ZoneService.anchor(rule.target(phase));
            test.assertTrue(actor != null && actor.distanceToSqr(point.pos()) < 2,
                    id + " " + phase + " at " + (actor == null ? "absent" : actor.position()) + ", expected " + point.pos());
        });
    }
}
