package ua.vilnahramota.server.story;

import com.mojang.serialization.DataResult;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.state.StoryState;

/**
 * Стан історії на Overworld, файл data/vilna_hramota_story.dat (TECH_SPEC 3.1).
 * Змінює його лише StoryService.
 */
public final class StorySavedData extends SavedData {
    /** Назва файлу в теці data світу. */
    public static final String FILE_ID = VilnaHramota.MOD_ID + "_story";

    public static final Factory<StorySavedData> FACTORY = new Factory<>(StorySavedData::new, StorySavedData::load);

    private StoryState state = StoryState.initial();

    /**
     * Файл, який не вдалося прочитати. Поки він тут, збереження записує його назад без змін,
     * щоб помилка читання не стерла прогрес. /vg reset свідомо скидає стан і знімає цей захист.
     */
    private CompoundTag unreadable;

    StoryState state() {
        return state;
    }

    boolean isUnreadable() {
        return unreadable != null;
    }

    void setState(StoryState newState) {
        state = newState;
        setDirty();
    }

    /** Знімає захист нечитабельного файлу: наступне збереження запише поточний стан. */
    void forgetUnreadable() {
        if (unreadable != null) {
            unreadable = null;
            setDirty();
        }
    }

    static StorySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        StorySavedData data = new StorySavedData();
        DataResult<StoryState> result = StoryState.CODEC.parse(NbtOps.INSTANCE, tag);
        result.result().ifPresentOrElse(state -> data.state = state, () -> {
            data.unreadable = tag.copy();
            VilnaHramota.LOGGER.error("Story state in {}.dat is unreadable, keeping the file untouched: {}",
                    FILE_ID, result.error().map(DataResult.Error::message).orElse("unknown error"));
        });
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (unreadable != null) {
            VilnaHramota.LOGGER.error("Story state not saved: {}.dat was unreadable on load. Use /vg reset to start over.", FILE_ID);
            return tag.merge(unreadable.copy());
        }
        DataResult<Tag> encoded = StoryState.CODEC.encodeStart(NbtOps.INSTANCE, state);
        encoded.result().ifPresentOrElse(
                value -> tag.merge((CompoundTag) value),
                () -> VilnaHramota.LOGGER.error("Story state not saved, encoding failed: {}",
                        encoded.error().map(DataResult.Error::message).orElse("unknown error")));
        return tag;
    }
}
