package ua.vilnahramota.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Пакети розмови (TECH_SPEC 3.7) доходять до іншого боку без змін. */
class DialoguePacketsTest {
    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T value) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        codec.encode(buf, value);
        T decoded = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "the whole packet must be read");
        return decoded;
    }

    @Test
    void viewWithChoicesSurvives() {
        DialogueView view = new DialogueView(7, "walk1.donkey", "c1", "zlata", true, "",
                List.of(new DialogueView.Option(0, "dlg.walk1.c1.hay", false), new DialogueView.Option(2, "dlg.walk1.c1.silent", true)),
                false, true);

        assertEquals(view, roundTrip(DialogueView.STREAM_CODEC, view));
        assertFalse(view.isClosed());
    }

    @Test
    void closedViewSurvivesAndSaysClosed() {
        DialogueView closed = roundTrip(DialogueView.STREAM_CODEC, DialogueView.closed(3));

        assertTrue(closed.isClosed());
        assertEquals(3, closed.session());
    }

    @Test
    void choiceAndNextSurvive() {
        DialogueChoice choice = new DialogueChoice(7, "c1", 2);
        DialogueChoice next = new DialogueChoice(7, "a1", DialogueChoice.NEXT);

        assertEquals(choice, roundTrip(DialogueChoice.STREAM_CODEC, choice));
        assertEquals(next, roundTrip(DialogueChoice.STREAM_CODEC, next));
    }
}
