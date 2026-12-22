package ua.vilnahramota.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.core.state.Phase;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Пакети HUD і журналу (TECH_SPEC 3.7) доходять до іншого боку без змін. */
class StoryPacketsTest {
    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T value) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        codec.encode(buf, value);
        T decoded = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "the whole packet must be read");
        return decoded;
    }

    @Test
    void snapshotWithGoalSurvives() {
        StorySnapshot.Goal goal = new StorySnapshot.Goal("walk1.roof", "quest.walk1.roof.title", "slabs",
                "quest.walk1.roof.slabs", 2, 6, Optional.of(new Vec3(-114.5, 65, 20.5)), 120, false);
        StorySnapshot snapshot = new StorySnapshot(8, Phase.MORNING, 2, 22, 5, -1, 0, 10, 0,
                Map.of("day_of_scales", 18), Optional.of(goal));

        assertEquals(snapshot, roundTrip(StorySnapshot.STREAM_CODEC, snapshot));
    }

    @Test
    void snapshotWithoutGoalOrTargetSurvives() {
        StorySnapshot empty = new StorySnapshot(1, Phase.NIGHT, 1, 20, 0, -1, 0, 0, 0, Map.of(), Optional.empty());
        StorySnapshot noTarget = new StorySnapshot(9, Phase.EVENING, 2, 20, 0, -1, 0, 0, 0, Map.of(), Optional.of(
                new StorySnapshot.Goal("q", "t", "o", "x", 0, 1, Optional.empty(), 0, true)));

        assertEquals(empty, roundTrip(StorySnapshot.STREAM_CODEC, empty));
        assertEquals(noTarget, roundTrip(StorySnapshot.STREAM_CODEC, noTarget));
    }

    @Test
    void toastSurvives() {
        ToastCue toast = new ToastCue("trust_zlata", 5, "quest.walk1.roof.title");
        ToastCue drop = new ToastCue("trust_zlata", -40, "");

        assertEquals(toast, roundTrip(ToastCue.STREAM_CODEC, toast));
        assertEquals(drop, roundTrip(ToastCue.STREAM_CODEC, drop));
    }

    @Test
    void journalPageSurvives() {
        JournalPage page = new JournalPage(List.of(
                new JournalPage.QuestEntry("walk1.roof", "quest.walk1.roof.title", 2, "active", true, true, List.of(
                        new JournalPage.ObjectiveEntry("talk", "quest.walk1.roof.talk", 1, 1, false),
                        new JournalPage.ObjectiveEntry("slabs", "quest.walk1.roof.slabs", 2, 6, true)), false),
                new JournalPage.QuestEntry("work.stable", "quest.work.stable.title", 2, "declined", false, false, List.of(), true)));

        assertEquals(page, roundTrip(JournalPage.STREAM_CODEC, page));
    }

    @Test
    void sleepPacketsSurvive() {
        SleepForecast forecast = new SleepForecast(Phase.NIGHT, 17, List.of(
                new CalendarRules.Line("vg.forecast.day", List.of("18"), false),
                new CalendarRules.Line("vg.forecast.deadline.today", List.of("vg.deadline.day_of_scales"), false),
                new CalendarRules.Line("vg.forecast.evicted", List.of(), true)));

        assertEquals(forecast, roundTrip(SleepForecast.STREAM_CODEC, forecast));
        assertEquals(true, forecast.danger());
        assertEquals(new SleepConfirm(true), roundTrip(SleepConfirm.STREAM_CODEC, new SleepConfirm(true)));
        assertEquals(new WaitPhase(), roundTrip(WaitPhase.STREAM_CODEC, new WaitPhase()));
    }

    /** Розділ 1 (М9): чобіт, ім'я для писаря й «сюжету ще не видно». Слот -1 означає «нічого не ховати». */
    @Test
    void chapterOnePacketsSurvive() {
        assertEquals(new StoryHidden(), roundTrip(StoryHidden.STREAM_CODEC, new StoryHidden()));
        assertEquals(new BootOffer(), roundTrip(BootOffer.STREAM_CODEC, new BootOffer()));
        assertEquals(new NamePrompt(), roundTrip(NamePrompt.STREAM_CODEC, new NamePrompt()));
        for (int slot : new int[]{-1, 0, 40}) {
            assertEquals(new BootChoice(slot), roundTrip(BootChoice.STREAM_CODEC, new BootChoice(slot)));
        }
        String longest = "Ї".repeat(HeroName.MAX_LENGTH);
        for (String name : new String[]{"", "Максим", longest}) {
            assertEquals(new HeroName(name), roundTrip(HeroName.STREAM_CODEC, new HeroName(name)));
        }
    }

    @Test
    void journalActionSurvives() {
        for (JournalAction.Action action : JournalAction.Action.values()) {
            JournalAction value = new JournalAction(action, action == JournalAction.Action.OPEN ? "" : "walk1.roof");
            assertEquals(value, roundTrip(JournalAction.STREAM_CODEC, value));
        }
    }
}
