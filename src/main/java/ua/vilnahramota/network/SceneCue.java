package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import ua.vilnahramota.VilnaHramota;

/** Лише показ сцени (3.7). Координати й тривалість обчислює сервер. */
public record SceneCue(Kind kind, int ticks, Vec3 position, float yaw, float pitch, String key, String speaker)
        implements CustomPacketPayload {
    /** RIDE — та сама камера, але герой їде разом із нею: швидкість рівна, самого його не видно. */
    public enum Kind { BEGIN, END, BLACK, CLEAR, CAMERA, PLAYER, SOUND, SAY, RIDE }

    public static final Type<SceneCue> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "scene_cue"));
    public static final StreamCodec<FriendlyByteBuf, SceneCue> STREAM_CODEC = StreamCodec.of((out, cue) -> {
        out.writeEnum(cue.kind);
        out.writeVarInt(cue.ticks);
        out.writeVec3(cue.position);
        out.writeFloat(cue.yaw);
        out.writeFloat(cue.pitch);
        out.writeUtf(cue.key);
        out.writeUtf(cue.speaker);
    }, in -> new SceneCue(in.readEnum(Kind.class), in.readVarInt(), in.readVec3(), in.readFloat(),
            in.readFloat(), in.readUtf(), in.readUtf()));

    public SceneCue(Kind kind, int ticks) {
        this(kind, ticks, Vec3.ZERO, 0, 0, "", "");
    }

    @Override public Type<SceneCue> type() { return TYPE; }
}
