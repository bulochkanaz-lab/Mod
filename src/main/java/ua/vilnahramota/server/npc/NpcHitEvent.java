package ua.vilnahramota.server.npc;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * Гравець ударив NPC рукою, зброєю чи стрілою. Поранити його не можна (TECH_SPEC 5.1), але сюжет може відповісти.
 * Подія йде на NeoForge.EVENT_BUS. У М9 її слухає сцена лицарів: хто б'ється, той опирався.
 */
public class NpcHitEvent extends Event {
    private final ServerPlayer player;
    private final String npc;

    public NpcHitEvent(ServerPlayer player, String npc) {
        this.player = player;
        this.npc = npc;
    }

    public ServerPlayer player() {
        return player;
    }

    /** Назва NPC зі story/npcs. */
    public String npc() {
        return npc;
    }
}
