package ua.vilnahramota.server.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ZoneServiceTest {
    private static JsonObject resource() throws IOException {
        var stream = ZoneServiceTest.class.getResourceAsStream("/data/vilna_hramota/story/zones/map.json");
        assertNotNull(stream);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static Zone zone(ZoneService.Layout map, String id) {
        return map.zones().stream().filter(z -> z.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void inclusiveBoundsAndNestedZones() throws IOException {
        var map = ZoneService.Layout.read(resource());
        Zone city = zone(map, "city");
        assertEquals(city, map.at(city.from()));
        assertEquals(city, map.at(city.to()));
        assertEquals(Zone.Type.WILD, map.at(city.from().west()).type());
        assertEquals(Zone.Type.WILD, map.at(city.to().above()).type());
        assertEquals(Zone.Type.WILD, map.at(city.from().below()).type());
        assertEquals("house_13", map.at(zone(map, "house_13").from()).id());
        assertEquals("count", map.at(map.anchors().get("count.gate").blockPos()).id());
        assertEquals("dungeon", map.at(map.anchors().get("dungeon.cell_2").blockPos()).id());
        assertNull(map.at(zone(map, "forest").from().west()));
    }

    @Test
    void plotNeedsOwnershipAndExcludesEveryFace() throws IOException {
        var map = ZoneService.Layout.read(resource());
        Zone house = zone(map, "house_13");
        var bought = Set.of("house.bought");
        BlockPos inside = house.from().east().above().south();
        assertFalse(house.canBuild(inside, Set.of(), false));
        assertTrue(house.canBuild(inside, bought, false));
        for (BlockPos p : BlockPos.betweenClosed(house.from(), house.to())) {
            if (p.getX() == house.from().getX() || p.getY() == house.from().getY() || p.getZ() == house.from().getZ()
                    || p.getX() == house.to().getX() || p.getY() == house.to().getY() || p.getZ() == house.to().getZ()) {
                assertFalse(house.canBuild(p, bought, false));
            }
        }
        Zone tannery = zone(map, "tannery");
        assertFalse(tannery.canBuild(tannery.from().east().above().south(), bought, false));
    }

    @Test
    void questOnlyAllowsMarkedBlocksAndCityIsClosed() throws IOException {
        var map = ZoneService.Layout.read(resource());
        for (String id : Set.of("monastery", "bridge")) {
            var quest = zone(map, id);
            assertFalse(quest.canBuild(quest.from(), Set.of(), false));
            assertTrue(quest.canBuild(quest.from(), Set.of(), true));
        }
        Zone city = zone(map, "city");
        assertFalse(city.canBuild(city.from(), Set.of("house.bought"), true));
        Zone meadow = zone(map, "start_meadow");
        assertTrue(meadow.canBuild(meadow.from(), Set.of(), false));
    }

    @Test
    void allDemoAnchorsAndRoutesArePresent() throws IOException {
        var map = ZoneService.Layout.read(resource());
        var names = map.anchors().keySet();
        assertEquals(40, names.size());
        assertTrue(names.containsAll(Set.of("meadow.wake", "meadow.knights_from", "road.checkpoint",
                "bridge.scale", "bridge.panas", "bridge.view_reeds", "dungeon.cell_1", "dungeon.cell_2",
                "dungeon.straw_bed", "dungeon.door", "yard.clerk", "yard.block", "yard.count_from",
                "count.gate", "count.barracks_bed", "count.barracks_chest", "count.stable", "count.sacks_from",
                "count.sacks_to", "count.kremin", "count.donkey", "market.walk_start", "market.paraska",
                "market.dokiia", "market.dokiia_roof", "market.carrot_1", "market.walk_end")));
        for (int i = 1; i <= 6; i++) assertTrue(names.contains("road.ride_" + i));
        for (int i = 1; i <= 4; i++) assertTrue(names.contains("count.ditch_" + i));
        for (int i = 1; i <= 3; i++) assertTrue(names.contains("count.hen_" + i));
        for (var anchor : map.anchors().values()) {
            assertNotNull(map.at(anchor.blockPos()));
            assertEquals(map.greybox().floorY(), anchor.blockPos().below().getY());
        }
    }

    @Test
    void malformedMapCannotReplaceWorkingLayout() throws IOException {
        var data = resource();
        data.getAsJsonObject("anchors").remove("bridge.scale");
        assertThrows(IllegalArgumentException.class, () -> ZoneService.Layout.read(data));
        var bounds = resource();
        var city = bounds.getAsJsonObject("zones").getAsJsonObject("city");
        city.add("from", bounds.getAsJsonObject("zones").getAsJsonObject("start_meadow").get("from"));
        assertThrows(IllegalArgumentException.class, () -> ZoneService.Layout.read(bounds));
    }

    @Test
    void overridesSurviveReloadAndStayInOneWorld(@TempDir Path dir) throws IOException {
        var defaults = ZoneService.Layout.read(resource()).anchors();
        var old = defaults.get("bridge.scale");
        var moved = new Anchor(Vec3.atBottomCenterOf(old.blockPos().east()), old.yaw() + 45);
        var anchors = new Anchors(dir);
        assertFalse(Files.exists(dir.resolve("anchors.json")));
        anchors.set("bridge.scale", moved);
        anchors.set("test.point", old);
        var reloaded = new Anchors(dir).merge(defaults);
        assertEquals(moved, reloaded.get("bridge.scale"));
        assertEquals(old, reloaded.get("test.point"));
        assertEquals(defaults.size() + 1, reloaded.size());
        assertEquals(defaults, new Anchors(dir.resolve("other")).merge(defaults));
    }

    @Test
    void unreadableOverridesAreNotOverwritten(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve("anchors.json"), "{broken");
        var local = new Anchors(dir);
        assertTrue(local.merge(Map.of()).isEmpty());
        assertThrows(IOException.class, () -> local.set("test.point", new Anchor(Vec3.ZERO, 0)));
        assertEquals("{broken", Files.readString(file));
    }
}
