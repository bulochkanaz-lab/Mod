package ua.vilnahramota.core.state;

import com.mojang.serialization.DataResult;

/** Перехід 1 → 2. У старих збереженнях є лише scene і scene_step, немає постановки сцени. */
final class StateMigrations {
    private StateMigrations() {}

    static DataResult<StoryState> upgrade(StoryState state) {
        if (state.schema() == StoryState.SCHEMA) return DataResult.success(state);
        if (state.schema() != 1) return DataResult.error(() -> "Unsupported story schema " + state.schema());
        var progress = state.progress();
        return DataResult.success(new StoryState(2, progress.withScene(progress.scene(), progress.sceneStep()),
                state.clock(), state.scales(), state.purse(), state.housing(), state.caseFile(), state.trade(),
                state.workshop(), state.election(), state.npcs(), state.flags(), state.counters(), state.facts(), state.patches()));
    }
}
