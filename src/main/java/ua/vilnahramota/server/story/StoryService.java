package ua.vilnahramota.server.story;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Condition;
import ua.vilnahramota.core.content.Effect;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.rules.AddressRules;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.StoryState;

import java.util.List;
import java.util.Optional;

/**
 * Єдиний вхід до стану історії (TECH_SPEC 2.6, правило 2). Інші класи стан лише читають,
 * а змінюють його подіями через apply. Стан лежить на Overworld, тож він один на світ.
 *
 * Потоки: стан незмінний, а заміна стану синхронізована на StorySavedData.
 * Для одиночної гри цього досить; викликати слід із серверного потоку.
 */
public final class StoryService {
    private StoryService() {
    }

    public static StoryState getState(MinecraftServer server) {
        return data(server).state();
    }

    public static StoryState getState(ServerLevel level) {
        return getState(level.getServer());
    }

    public static StoryState getState(ServerPlayer player) {
        return getState(player.server);
    }

    /** Файл стану не прочитано під час завантаження, тож зміни не зберігаються до /vg reset. */
    public static boolean isUnreadable(MinecraftServer server) {
        return data(server).isUnreadable();
    }

    /** Застосовує подію й позначає стан для збереження. Повертає новий стан. */
    public static StoryState apply(MinecraftServer server, StoryEvent event) {
        StorySavedData data = data(server);
        synchronized (data) {
            StoryState before = data.state();
            StoryState after = event.applyTo(before);
            if (!after.equals(before)) {
                data.setState(after);
                // М7: HUD, тости й мета завдань дізнаються про зміну тут, бо інших входів до стану немає.
                StorySync.changed(server, before, after);
            }
            return after;
        }
    }

    public static StoryState setScale(MinecraftServer server, Scale scale, int value) {
        return apply(server, new StoryEvent.SetScale(scale, value));
    }

    public static StoryState addScale(MinecraftServer server, Scale scale, int delta) {
        return apply(server, new StoryEvent.AddScale(scale, delta));
    }

    public static StoryState setTrustZlata(MinecraftServer server, int value) {
        return setScale(server, Scale.TRUST_ZLATA, value);
    }

    public static StoryState addTrustZlata(MinecraftServer server, int delta) {
        return addScale(server, Scale.TRUST_ZLATA, delta);
    }

    public static StoryState setRespectCity(MinecraftServer server, int value) {
        return setScale(server, Scale.RESPECT_CITY, value);
    }

    public static StoryState addRespectCity(MinecraftServer server, int delta) {
        return addScale(server, Scale.RESPECT_CITY, delta);
    }

    public static StoryState setPatienceHanna(MinecraftServer server, int value) {
        return setScale(server, Scale.PATIENCE_HANNA, value);
    }

    public static StoryState addPatienceHanna(MinecraftServer server, int delta) {
        return addScale(server, Scale.PATIENCE_HANNA, delta);
    }

    public static StoryState setAngerBaron(MinecraftServer server, int value) {
        return setScale(server, Scale.ANGER_BARON, value);
    }

    public static StoryState addAngerBaron(MinecraftServer server, int delta) {
        return addScale(server, Scale.ANGER_BARON, delta);
    }

    public static StoryState setFlag(MinecraftServer server, String flag, boolean value) {
        return apply(server, new StoryEvent.SetFlag(flag, value));
    }

    public static StoryState setCoins(MinecraftServer server, int coins) {
        return apply(server, new StoryEvent.SetCoins(coins));
    }

    public static StoryState addCoins(MinecraftServer server, int delta) {
        return apply(server, new StoryEvent.AddCoins(delta));
    }

    public static StoryState chooseAlley(MinecraftServer server, Alley alley) {
        return apply(server, new StoryEvent.ChooseAlley(alley));
    }

    public static StoryState grantCharter(MinecraftServer server) {
        return apply(server, new StoryEvent.GrantCharter());
    }

    /** Записує адресу, якщо AddressRules її дозволяє. Повертає false, якщо не дозволяє. */
    public static boolean setAddress(MinecraftServer server, Address address) {
        StorySavedData data = data(server);
        synchronized (data) {
            if (!AddressRules.canMoveTo(data.state(), address)) {
                return false;
            }
            apply(server, new StoryEvent.SetAddress(address));
            return true;
        }
    }

    public static StoryState advanceWorkshop(MinecraftServer server) {
        return apply(server, new StoryEvent.AdvanceWorkshop());
    }

    public static StoryState goTo(MinecraftServer server, String node) {
        return apply(server, new StoryEvent.GoTo(node));
    }

    /** Чи виконується умова з контенту для цього гравця (TECH_SPEC 4.2). */
    public static boolean test(ServerPlayer player, Condition condition) {
        return condition.test(context(player));
    }

    /** Що бачать умови для цього гравця: стан історії зараз і його речі. */
    public static Condition.Context context(ServerPlayer player) {
        StoryState state = getState(player);
        return new Condition.Context() {
            @Override
            public StoryState state() {
                return state;
            }

            @Override
            public int itemCount(String item) {
                return countItems(player, item);
            }
        };
    }

    /**
     * Виконує ефекти з контенту по черзі (TECH_SPEC 4.2). Ефекти стану стають подіями й проходять через apply,
     * предмети й звук діють на гравця. Повертає стан після всіх ефектів.
     */
    public static StoryState applyEffects(ServerPlayer player, List<Effect> effects) {
        MinecraftServer server = player.server;
        for (Effect effect : effects) {
            Optional<StoryEvent> event = effect.toEvent();
            if (event.isPresent()) {
                apply(server, event.get());
                continue;
            }
            switch (effect) {
                case Effect.GiveItem give -> giveItems(player, give.item(), give.count());
                case Effect.TakeItem take -> takeItems(player, take.item(), take.count());
                case Effect.PlaySound sound -> playSound(player, sound);
                default -> VilnaHramota.LOGGER.error("Effect {} has neither a story event nor a world action", effect.type());
            }
        }
        return getState(server);
    }

    /**
     * Ефекти з причиною для тостів (TECH_SPEC 7.2: «▲ Довіра Злати · Полагодили дах»).
     *
     * @param reason ключ причини, наприклад назва завдання
     */
    public static StoryState applyEffects(ServerPlayer player, List<Effect> effects, String reason) {
        return StorySync.withReason(reason, () -> applyEffects(player, effects));
    }

    /** Скидає стан до стартового, навіть якщо файл не вдалося прочитати. */
    public static StoryState reset(MinecraftServer server) {
        StorySavedData data = data(server);
        synchronized (data) {
            data.forgetUnreadable();
            return apply(server, new StoryEvent.Reset());
        }
    }

    private static StorySavedData data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(StorySavedData.FACTORY, StorySavedData.FILE_ID);
    }

    /** Предмет за ідентифікатором або повітря, якщо такого немає (checkContent цього не пропускає). */
    private static Item item(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? Items.AIR : BuiltInRegistries.ITEM.get(location);
    }

    /** Як ванільний /clear з кількістю 0: інвентар, сітка крафту й предмет у курсорі. */
    static int countItems(ServerPlayer player, String id) {
        Item item = item(id);
        if (item == Items.AIR) {
            return 0;
        }
        return player.getInventory().clearOrCountMatchingItems(stack -> stack.is(item), 0, player.inventoryMenu.getCraftSlots());
    }

    /** Як ванільний /give: стосами, а що не влізло, падає біля гравця. */
    private static void giveItems(ServerPlayer player, String id, int count) {
        Item item = item(id);
        if (item == Items.AIR) {
            VilnaHramota.LOGGER.error("give_item: unknown item {}", id);
            return;
        }
        int maxStack = new ItemStack(item).getMaxStackSize();
        for (int left = count; left > 0; ) {
            int size = Math.min(maxStack, left);
            left -= size;
            ItemStack stack = new ItemStack(item, size);
            boolean added = player.getInventory().add(stack);
            if (!added || !stack.isEmpty()) {
                ItemEntity dropped = player.drop(stack, false);
                if (dropped != null) {
                    dropped.setNoPickUpDelay();
                    dropped.setTarget(player.getUUID());
                }
            }
        }
        player.containerMenu.broadcastChanges();
    }

    /** Як ванільний /clear: забирає до count предметів. */
    static void takeItems(ServerPlayer player, String id, int count) {
        Item item = item(id);
        if (item == Items.AIR) {
            VilnaHramota.LOGGER.error("take_item: unknown item {}", id);
            return;
        }
        player.getInventory().clearOrCountMatchingItems(stack -> stack.is(item), count, player.inventoryMenu.getCraftSlots());
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.slotsChanged(player.getInventory());
    }

    private static void playSound(ServerPlayer player, Effect.PlaySound sound) {
        ResourceLocation location = ResourceLocation.tryParse(sound.sound());
        if (location == null) {
            VilnaHramota.LOGGER.error("play_sound: bad sound id {}", sound.sound());
            return;
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvent.createVariableRangeEvent(location), SoundSource.MASTER, sound.volume(), sound.pitch());
    }
}
