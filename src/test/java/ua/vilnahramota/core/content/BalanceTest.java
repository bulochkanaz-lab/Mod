package ua.vilnahramota.core.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** balance.json мода містить числа зі сценарію й TECH_SPEC і читається суворо. */
class BalanceTest {
    @Test
    void shippedBalanceHoldsTheSpecNumbers() {
        Balance balance = TestBalance.load();

        assertEquals(new Balance.Start(20, 0, 0), balance.start());
        assertEquals(new Balance.AddressLaw(20, 5, 5), balance.address());
        assertEquals(new Balance.Hanna(8, 3, 1), balance.hanna());
        assertEquals(new Balance.VerdictValues(40, 0), balance.verdicts().quarry());
        assertEquals(new Balance.VerdictValues(100, 20), balance.verdicts().acquittedAndArrest());
        assertEquals(new Balance.GoodValues(8, 24, 8), balance.trade().goods().iron());
        assertEquals(new Balance.GoodValues(16, 16, 5), balance.trade().goods().bread());
        assertEquals(2, balance.trade().batchesPerDay());
        assertEquals(6, balance.trade().fallDays());
        assertEquals(50, balance.trade().debtLimit());
        assertEquals(30, balance.workshop().angerPerStage());
        assertEquals(new Balance.Ballot(30, 60, 0.05, 0.2), balance.election());
        assertEquals(new Balance.Endings(70, 60, 6), balance.ending());
        assertEquals(new Balance.Quests(3), balance.quests());
        assertEquals(new Balance.Night(3), balance.night());
        assertEquals(new Balance.ChapterOne(3, 40, 12, 5, 1, 15), balance.chapterOne());
    }

    @Test
    void unknownOrMissingNumbersAreErrors() {
        JsonObject typo = TestBalance.json().getAsJsonObject().deepCopy();
        typo.getAsJsonObject("trade").addProperty("debt_limt", 50);
        assertTrue(error(typo).contains("debt_limt"));

        JsonObject missing = TestBalance.json().getAsJsonObject().deepCopy();
        missing.getAsJsonObject("hanna").remove("morning_loss");
        assertTrue(error(missing).contains("morning_loss"));

        JsonObject upsideDown = TestBalance.json().getAsJsonObject().deepCopy();
        upsideDown.getAsJsonObject("trade").getAsJsonObject("goods").getAsJsonObject("dye").addProperty("floor", 9);
        assertTrue(error(upsideDown).contains("floor"));

        JsonObject noFall = TestBalance.json().getAsJsonObject().deepCopy();
        noFall.getAsJsonObject("trade").addProperty("fall_days", 0);
        error(noFall);
    }

    private static String error(JsonElement json) {
        DataResult<Balance> result = Balance.CODEC.parse(JsonOps.INSTANCE, json);
        return result.error().map(DataResult.Error::message).orElseThrow(() -> new AssertionError("Expected an error"));
    }
}
