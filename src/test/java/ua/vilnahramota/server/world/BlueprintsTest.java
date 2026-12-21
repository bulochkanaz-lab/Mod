package ua.vilnahramota.server.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.network.QuestTarget;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class BlueprintsTest {
    private static final Path STORY = TestBalance.resources().resolve("data/vilna_hramota/story");

    private static JsonObject map() throws IOException {
        return JsonParser.parseString(Files.readString(STORY.resolve("zones/map.json"))).getAsJsonObject();
    }

    /** checkContent запускає JUnit. Зіставляємо завдання саме з кресленнями карти, що йде в JAR. */
    @Test
    void questPlansExistAndHaveEnoughSlots() throws IOException {
        var layout = ZoneService.Layout.read(map());
        try (var files = Files.walk(STORY.resolve("quests"))) {
            for (var file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var quest = Quest.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(file))).getOrThrow();
                for (var objective : quest.objectives()) {
                    if (objective.blueprint().isEmpty()) continue;
                    var name = objective.blueprint().get();
                    var plan = layout.blueprints().get(name);
                    assertNotNull(plan, quest.id() + " → " + name);
                    assertEquals(objective.needed(), plan.offsets().size(), name);
                    var block = BuiltInRegistries.BLOCK.getOptional(plan.material()).orElseThrow();
                    assertNotEquals(Items.AIR, block.asItem(), name);
                    if (!plan.suppliedBy().isEmpty()) {
                        assertTrue(quest.objectives().stream().anyMatch(before -> objective.after().contains(before.id())
                                && before.npc().filter(plan.suppliedBy()::equals).isPresent()), name);
                    }
                }
            }
        }
    }

    @Test
    void rejectDuplicateSlotsAndMissingAnchor() throws IOException {
        var data = map();
        var roof = data.getAsJsonObject("blueprints").getAsJsonObject("dokiia_roof");
        var offsets = roof.getAsJsonArray("offsets");
        offsets.add(offsets.get(0));
        assertThrows(IllegalArgumentException.class, () -> ZoneService.Layout.read(data));
        offsets.remove(offsets.size() - 1);
        roof.addProperty("anchor", "missing");
        assertThrows(IllegalArgumentException.class, () -> ZoneService.Layout.read(data));
    }

    @Test
    void targetAndClickRoundTrip() throws IOException {
        var layout = ZoneService.Layout.read(map());
        var plan = layout.blueprints().get("dokiia_roof");
        var origin = layout.anchors().get(plan.anchor()).blockPos();
        var positions = plan.offsets().stream().map(origin::offset).toList();
        var view = new QuestTarget("walk1.roof", "slabs", Optional.empty(), Optional.of(plan.material()), positions);
        var click = new QuestTarget.Place(positions.getFirst());
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            QuestTarget.CODEC.encode(buf, view);
            QuestTarget.Place.CODEC.encode(buf, click);
            assertEquals(view, QuestTarget.CODEC.decode(buf));
            assertEquals(click, QuestTarget.Place.CODEC.decode(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
