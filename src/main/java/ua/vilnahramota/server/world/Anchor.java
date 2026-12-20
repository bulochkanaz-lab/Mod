package ua.vilnahramota.server.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Назва є ключем у JSON. Для телепорту зберігаємо й дробову частину координат. */
public record Anchor(Vec3 pos, float yaw) {
    static final Codec<Anchor> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Vec3.CODEC.fieldOf("pos").forGetter(Anchor::pos),
            Codec.FLOAT.optionalFieldOf("yaw", 0f).forGetter(Anchor::yaw)
    ).apply(instance, Anchor::new));

    public Anchor {
        if (!Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z) || !Float.isFinite(yaw)) {
            throw new IllegalArgumentException("Non-finite anchor");
        }
    }

    public BlockPos blockPos() {
        return BlockPos.containing(pos);
    }
}
