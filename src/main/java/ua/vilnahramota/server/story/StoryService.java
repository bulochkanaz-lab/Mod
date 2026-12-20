package ua.vilnahramota.server.story;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.rules.AddressRules;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Alley;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.StoryState;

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
}
