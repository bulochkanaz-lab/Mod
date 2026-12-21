package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.rules.CalendarRules;
import ua.vilnahramota.core.state.Phase;

import java.util.List;

/**
 * Сервер → клієнт: прогноз перед сном (TECH_SPEC 3.5). Гравець натиснув на ліжко в сюжетному часі,
 * і клієнт показує, що станеться вранці: «Терпіння Ганни −8», «До суду лишиться 1 день».
 * Небезпечні рядки червоні й просять підтвердження. Відповідь — SleepConfirm або WaitPhase.
 *
 * @param phase зараз; уранці ліжко питає «Завершити день раніше?»
 * @param day   сьогоднішній день
 * @param lines рядки ранку з CalendarRules.nextMorning
 */
public record SleepForecast(Phase phase, int day, List<CalendarRules.Line> lines) implements CustomPacketPayload {
    public static final Type<SleepForecast> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "sleep_forecast"));

    private static final StreamCodec<FriendlyByteBuf, CalendarRules.Line> LINE = StreamCodec.of((buf, line) -> {
        buf.writeUtf(line.key());
        buf.writeCollection(line.args(), FriendlyByteBuf::writeUtf);
        buf.writeBoolean(line.danger());
    }, buf -> new CalendarRules.Line(buf.readUtf(), buf.readList(FriendlyByteBuf::readUtf), buf.readBoolean()));

    public static final StreamCodec<FriendlyByteBuf, SleepForecast> STREAM_CODEC = StreamCodec.of((buf, forecast) -> {
        buf.writeEnum(forecast.phase);
        buf.writeVarInt(forecast.day);
        buf.writeCollection(forecast.lines, LINE);
    }, buf -> new SleepForecast(buf.readEnum(Phase.class), buf.readVarInt(), buf.readList(LINE)));

    public SleepForecast {
        lines = List.copyOf(lines);
    }

    /** Є рядок, який просить підтвердження. */
    public boolean danger() {
        return lines.stream().anyMatch(CalendarRules.Line::danger);
    }

    @Override
    public Type<SleepForecast> type() {
        return TYPE;
    }
}
