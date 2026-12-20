package ua.vilnahramota.server.story;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import ua.vilnahramota.core.content.Dialogue;

/**
 * Події розмови на NeoForge.EVENT_BUS. Через них розмова зв'язана з NPC (М4) і пізніше зі сценами (М6),
 * а DialogueService нічого не знає про сутності.
 */
public abstract class DialogueEvent extends Event {
    private final ServerPlayer player;
    private final String dialogue;

    protected DialogueEvent(ServerPlayer player, String dialogue) {
        this.player = player;
        this.dialogue = dialogue;
    }

    public ServerPlayer player() {
        return player;
    }

    /** id діалогу. */
    public String dialogue() {
        return dialogue;
    }

    /**
     * Вузол от-от з'явиться у вікні. Слухач з NPC може повернути мовця до look_at (TECH_SPEC 5.6)
     * і вирішити, чи показати ім'я мовця, а не лише роль (5.2). Типово ім'я видно, якщо NpcState.named.
     */
    public static final class Line extends DialogueEvent {
        private final String nodeId;
        private final Dialogue.Node node;
        private boolean speakerNamed;

        public Line(ServerPlayer player, String dialogue, String nodeId, Dialogue.Node node, boolean speakerNamed) {
            super(player, dialogue);
            this.nodeId = nodeId;
            this.node = node;
            this.speakerNamed = speakerNamed;
        }

        public String nodeId() {
            return nodeId;
        }

        public Dialogue.Node node() {
            return node;
        }

        public boolean speakerNamed() {
            return speakerNamed;
        }

        public void setSpeakerNamed(boolean speakerNamed) {
            this.speakerNamed = speakerNamed;
        }
    }

    /** Розмова закінчилася: дійшла до кінця або її зупинили. */
    public static final class Closed extends DialogueEvent {
        private final boolean finished;

        public Closed(ServerPlayer player, String dialogue, boolean finished) {
            super(player, dialogue);
            this.finished = finished;
        }

        /** true, якщо гравець дійшов до кінця; false, якщо розмову зупинено (нова розмова, вихід із гри, stop). */
        public boolean finished() {
            return finished;
        }
    }
}
