package ua.vilnahramota.server.story;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;

/**
 * Сюжетна ніч минула: гравець проспав її в ліжку або розробник набрав /vg day next (TECH_SPEC 3.5).
 * Подія йде на NeoForge.EVENT_BUS уже після нового ранку, але до точки повернення, тож усе, що змінить слухач,
 * потрапить у точку sleep. Для цього вона й є: те, що за ніч стається у світі, робить код світу,
 * наприклад рослини на дозволених ділянках виростають на 3 стадії (Б15).
 */
public class NightPassedEvent extends Event {
    private final ServerLevel level;

    public NightPassedEvent(ServerLevel level) {
        this.level = level;
    }

    /** Overworld сюжетного світу. */
    public ServerLevel getLevel() {
        return level;
    }
}
