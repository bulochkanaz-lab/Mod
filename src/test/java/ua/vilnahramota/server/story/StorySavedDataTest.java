package ua.vilnahramota.server.story;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.content.TestBalance;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.StoryState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Стан переживає вихід із гри: запис у NBT і читання назад (TECH_SPEC 3.1, критерій М1). */
class StorySavedDataTest {
    @BeforeAll
    static void balance() {
        TestBalance.install();
    }

    @Test
    void stateSurvivesSaveAndLoad() {
        StoryState state = StoryState.initial();
        state = new StoryEvent.SetScale(Scale.TRUST_ZLATA, 67).applyTo(state);
        state = new StoryEvent.ChooseAlley(Alley.HELPED).applyTo(state);
        state = new StoryEvent.GrantCharter().applyTo(state);
        state = new StoryEvent.SetAddress(Address.FAMILY).applyTo(state);
        state = new StoryEvent.SetFlag("c1.surrendered", true).applyTo(state);
        state = new StoryEvent.AdvanceWorkshop().applyTo(state);
        state = new StoryEvent.GoTo("c4.house").applyTo(state);
        StorySavedData data = new StorySavedData();
        data.setState(state);

        StorySavedData loaded = StorySavedData.load(data.save(new CompoundTag(), null), null);

        assertFalse(loaded.isUnreadable());
        assertEquals(state, loaded.state());
    }

    @Test
    void unreadableFileIsNotOverwritten() {
        CompoundTag broken = new CompoundTag();
        CompoundTag housing = new CompoundTag();
        housing.put("address", StringTag.valueOf("CASTLE"));
        broken.put("housing", housing);

        StorySavedData loaded = StorySavedData.load(broken, null);
        loaded.setState(new StoryEvent.SetCoins(99).applyTo(loaded.state()));

        assertTrue(loaded.isUnreadable());
        assertEquals(broken, loaded.save(new CompoundTag(), null));
    }

    @Test
    void forgettingUnreadableFileSavesTheNewState() {
        CompoundTag broken = new CompoundTag();
        broken.put("schema", StringTag.valueOf("one"));
        StorySavedData loaded = StorySavedData.load(broken, null);

        loaded.forgetUnreadable();
        StorySavedData reloaded = StorySavedData.load(loaded.save(new CompoundTag(), null), null);

        assertFalse(reloaded.isUnreadable());
        assertEquals(StoryState.initial(), reloaded.state());
    }
}
