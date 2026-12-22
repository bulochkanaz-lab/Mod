package ua.vilnahramota.server.story;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import ua.vilnahramota.VilnaHramota;

import java.util.ArrayList;
import java.util.List;

/**
 * Речі, які лицарі забрали під час арешту (сценарій, розділ 1). Їх повертає завдання гільдії
 * «Щури на замковому складі» (TECH_SPEC 6.7, М18): на дні дальньої скрині лежить саме це.
 * Файл data/vilna_hramota_confiscated.dat на Overworld, тож речі потрапляють і в точки повернення.
 */
public final class Confiscated extends SavedData {
    public static final String FILE_ID = VilnaHramota.MOD_ID + "_confiscated";
    public static final Factory<Confiscated> FACTORY = new Factory<>(Confiscated::new, Confiscated::load);

    private final List<ItemStack> items = new ArrayList<>();

    /** Додає забрані речі. Порожні пропускає. */
    public static void add(MinecraftServer server, List<ItemStack> taken) {
        Confiscated data = data(server);
        for (ItemStack stack : taken) {
            if (!stack.isEmpty()) {
                data.items.add(stack.copy());
            }
        }
        data.setDirty();
    }

    /** Що зараз лежить у сховищі. Копії, сховище не змінюється. */
    public static List<ItemStack> items(MinecraftServer server) {
        return data(server).items.stream().map(ItemStack::copy).toList();
    }

    /** Віддає все й очищає сховище: так речі повертає завдання гільдії. */
    public static List<ItemStack> takeAll(MinecraftServer server) {
        Confiscated data = data(server);
        List<ItemStack> all = new ArrayList<>(data.items);
        data.items.clear();
        data.setDirty();
        return all;
    }

    private static Confiscated data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE_ID);
    }

    static Confiscated load(CompoundTag tag, HolderLookup.Provider registries) {
        Confiscated data = new Confiscated();
        for (Tag item : tag.getList("items", Tag.TAG_COMPOUND)) {
            ItemStack.parse(registries, item).ifPresentOrElse(data.items::add,
                    () -> VilnaHramota.LOGGER.error("A confiscated item is unreadable and skipped: {}", item));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (ItemStack stack : items) {
            list.add(stack.save(registries));
        }
        tag.put("items", list);
        return tag;
    }
}
