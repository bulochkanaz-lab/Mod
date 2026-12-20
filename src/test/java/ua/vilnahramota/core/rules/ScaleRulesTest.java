package ua.vilnahramota.core.rules;

import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScaleRulesTest {
    @Test
    void clampKeepsZeroToHundred() {
        assertEquals(0, ScaleRules.clamp(-5));
        assertEquals(0, ScaleRules.clamp(Long.MIN_VALUE));
        assertEquals(50, ScaleRules.clamp(50));
        assertEquals(100, ScaleRules.clamp(150));
        assertEquals(100, ScaleRules.clamp(Long.MAX_VALUE));
    }

    @Test
    void setClampsEveryScale() {
        for (Scale scale : Scale.values()) {
            assertEquals(100, ScaleRules.set(Scales.INITIAL, scale, 101).get(scale));
            assertEquals(0, ScaleRules.set(Scales.INITIAL, scale, -1).get(scale));
            assertEquals(42, ScaleRules.set(Scales.INITIAL, scale, 42).get(scale));
        }
    }

    @Test
    void addStopsAtBounds() {
        assertEquals(100, ScaleRules.add(Scales.INITIAL, Scale.TRUST_ZLATA, 90).trustZlata());
        assertEquals(0, ScaleRules.add(Scales.INITIAL, Scale.TRUST_ZLATA, -40).trustZlata());
        assertEquals(0, ScaleRules.add(Scales.INITIAL, Scale.RESPECT_CITY, -10).respectCity());
        assertEquals(100, ScaleRules.add(Scales.INITIAL, Scale.ANGER_BARON, Integer.MAX_VALUE).angerBaron());
    }

    @Test
    void addChangesOnlyItsScale() {
        Scales scales = ScaleRules.add(Scales.INITIAL, Scale.RESPECT_CITY, 10);

        assertEquals(new Scales(20, 10, Scales.NO_PATIENCE, 0), scales);
    }

    @Test
    void hannaPatienceStaysOffOutsideFamily() {
        assertEquals(Scales.NO_PATIENCE, ScaleRules.add(Scales.INITIAL, Scale.PATIENCE_HANNA, 5).patienceHanna());
        Scales inFamily = Scales.INITIAL.with(Scale.PATIENCE_HANNA, 10);
        assertEquals(0, ScaleRules.add(inFamily, Scale.PATIENCE_HANNA, -20).patienceHanna());
    }
}
