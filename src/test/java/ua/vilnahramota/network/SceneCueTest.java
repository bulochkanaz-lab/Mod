package ua.vilnahramota.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SceneCueTest {
    @Test
    void allCuesSurviveWireFormat() {
        for (var kind : SceneCue.Kind.values()) {
            var packet = new SceneCue(kind, 40, new Vec3(1.125, 3, -5.25), -179, 24, "dlg.walk1.a1", "npc.zlata.name");
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                SceneCue.STREAM_CODEC.encode(buf, packet);
                assertEquals(packet, SceneCue.STREAM_CODEC.decode(buf));
                assertEquals(0, buf.readableBytes());
            } finally {
                buf.release();
            }
        }
    }
}
