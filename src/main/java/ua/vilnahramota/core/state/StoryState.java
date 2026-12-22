package ua.vilnahramota.core.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Увесь стан історії одного світу (TECH_SPEC 3.2). Запис незмінний: кожна зміна дає новий стан,
 * і робить її лише StoryService.apply(StoryEvent) (TECH_SPEC 2.6, правило 2).
 *
 * Полів 15, а межа RecordCodecBuilder 16. Нові дані додаємо у вкладені записи, а не сюди.
 */
public record StoryState(
        int schema, Progress progress, Clock clock, Scales scales,
        Purse purse, Housing housing, CaseFile caseFile, Trade trade,
        Workshop workshop, Election election,
        Map<String, NpcState> npcs, Set<String> flags,
        Map<String, Integer> counters, List<Fact> facts, Set<String> patches) {

    /** Версія формату збереження (TECH_SPEC 3.8). Зростає з кожною зміною формату. */
    public static final int SCHEMA = 2;

    public static final Codec<StoryState> CODEC = RecordCodecBuilder.<StoryState>create(i -> i.group(
            StateCodecs.field(Codec.INT, "schema", SCHEMA).forGetter(StoryState::schema),
            StateCodecs.field(Progress.CODEC, "progress", Progress.INITIAL).forGetter(StoryState::progress),
            StateCodecs.field(Clock.CODEC, "clock", Clock.INITIAL).forGetter(StoryState::clock),
            StateCodecs.lazyField(Scales.CODEC, "scales", Scales::initial).forGetter(StoryState::scales),
            StateCodecs.field(Purse.CODEC, "purse", Purse.INITIAL).forGetter(StoryState::purse),
            StateCodecs.field(Housing.CODEC, "housing", Housing.INITIAL).forGetter(StoryState::housing),
            StateCodecs.field(CaseFile.CODEC, "case_file", CaseFile.INITIAL).forGetter(StoryState::caseFile),
            StateCodecs.field(Trade.CODEC, "trade", Trade.INITIAL).forGetter(StoryState::trade),
            StateCodecs.field(Workshop.CODEC, "workshop", Workshop.INITIAL).forGetter(StoryState::workshop),
            StateCodecs.field(Election.CODEC, "election", Election.INITIAL).forGetter(StoryState::election),
            StateCodecs.field(StateCodecs.stringMap(NpcState.CODEC), "npcs", Map.of()).forGetter(StoryState::npcs),
            StateCodecs.field(StateCodecs.STRING_SET, "flags", Set.of()).forGetter(StoryState::flags),
            StateCodecs.field(StateCodecs.stringMap(Codec.INT), "counters", Map.of()).forGetter(StoryState::counters),
            StateCodecs.field(Fact.CODEC.listOf(), "facts", List.of()).forGetter(StoryState::facts),
            StateCodecs.field(StateCodecs.STRING_SET, "patches", Set.of()).forGetter(StoryState::patches)
    ).apply(i, StoryState::new)).comapFlatMap(StateMigrations::upgrade, state -> state);

    public StoryState {
        npcs = StateCodecs.sortedMap(npcs);
        flags = StateCodecs.stringSet(flags);
        counters = StateCodecs.sortedMap(counters);
        facts = List.copyOf(facts);
        patches = StateCodecs.stringSet(patches);
    }

    /** Стан нової гри: галявина, перший день, стартові шкали з balance.json. */
    public static StoryState initial() {
        return new StoryState(SCHEMA, Progress.INITIAL, Clock.INITIAL, Scales.initial(),
                Purse.INITIAL, Housing.INITIAL, CaseFile.INITIAL, Trade.INITIAL,
                Workshop.INITIAL, Election.INITIAL,
                Map.of(), Set.of(), Map.of(), List.of(), Set.of());
    }

    public boolean hasFlag(String flag) {
        return flags.contains(flag);
    }

    public StoryState withProgress(Progress value) {
        return new StoryState(schema, value, clock, scales, purse, housing, caseFile, trade, workshop, election, npcs, flags, counters, facts, patches);
    }

    public StoryState withScales(Scales value) {
        return new StoryState(schema, progress, clock, value, purse, housing, caseFile, trade, workshop, election, npcs, flags, counters, facts, patches);
    }

    public StoryState withPurse(Purse value) {
        return new StoryState(schema, progress, clock, scales, value, housing, caseFile, trade, workshop, election, npcs, flags, counters, facts, patches);
    }

    public StoryState withHousing(Housing value) {
        return new StoryState(schema, progress, clock, scales, purse, value, caseFile, trade, workshop, election, npcs, flags, counters, facts, patches);
    }

    public StoryState withCounters(Map<String, Integer> value) {
        return new StoryState(schema, progress, clock, scales, purse, housing, caseFile, trade, workshop, election, npcs, flags, value, facts, patches);
    }

    public StoryState withTrade(Trade value) {
        return new StoryState(schema, progress, clock, scales, purse, housing, caseFile, value, workshop, election, npcs, flags, counters, facts, patches);
    }

    public StoryState withCaseFile(CaseFile value) {
        return new StoryState(schema, progress, clock, scales, purse, housing, value, trade, workshop, election, npcs, flags, counters, facts, patches);
    }

    public StoryState withWorkshop(Workshop value) {
        return new StoryState(schema, progress, clock, scales, purse, housing, caseFile, trade, value, election, npcs, flags, counters, facts, patches);
    }

    public StoryState withFlags(Set<String> value) {
        return new StoryState(schema, progress, clock, scales, purse, housing, caseFile, trade, workshop, election, npcs, value, counters, facts, patches);
    }

    public StoryState withClock(Clock value) {
        return new StoryState(schema, progress, value, scales, purse, housing, caseFile, trade, workshop, election, npcs, flags, counters, facts, patches);
    }

    public StoryState withNpcs(Map<String, NpcState> value) {
        return new StoryState(schema, progress, clock, scales, purse, housing, caseFile, trade, workshop, election, value, flags, counters, facts, patches);
    }

    public StoryState withFacts(List<Fact> value) {
        return new StoryState(schema, progress, clock, scales, purse, housing, caseFile, trade, workshop, election, npcs, flags, counters, value, patches);
    }

    public StoryState withPatches(Set<String> value) {
        return new StoryState(schema, progress, clock, scales, purse, housing, caseFile, trade, workshop, election, npcs, flags, counters, facts, value);
    }

    /** Що історія пам'ятає про NPC; кого ще немає в npcs, той у стартовому стані NpcState.INITIAL. */
    public NpcState npc(String id) {
        return npcs.getOrDefault(id, NpcState.INITIAL);
    }
}
