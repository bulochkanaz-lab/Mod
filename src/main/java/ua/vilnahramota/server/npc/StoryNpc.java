package ua.vilnahramota.server.npc;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

/** Роль передається через customName, ім’я — лише після отримання грамоти. */
public final class StoryNpc extends PathfinderMob {
    private static final EntityDataAccessor<String> ID = SynchedEntityData.defineId(StoryNpc.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> NAMED = SynchedEntityData.defineId(StoryNpc.class, EntityDataSerializers.BOOLEAN);
    static final String IN_SCENE = "vilna_hramota.in_scene";

    public StoryNpc(EntityType<? extends StoryNpc> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ID, "");
        builder.define(NAMED, false);
    }

    void identify(String id, boolean named, boolean child) {
        entityData.set(ID, id);
        entityData.set(NAMED, named);
        getAttribute(Attributes.SCALE).setBaseValue(child ? 0.75 : 1);
    }

    public String id() { return entityData.get(ID); }
    public boolean named() { return entityData.get(NAMED); }

    @Override public boolean isPushable() { return super.isPushable() && !getTags().contains(IN_SCENE); }
    @Override public boolean hurt(DamageSource source, float amount) { return false; }

    public static final class StoryDonkey extends Donkey {
        StoryDonkey(EntityType<? extends Donkey> type, Level level) { super(type, level); }
        @Override public boolean isPushable() { return super.isPushable() && !getTags().contains(IN_SCENE); }
        @Override protected void registerGoals() {}
        @Override public boolean hurt(DamageSource source, float amount) { return false; }
    }

    public static final class StoryChicken extends Chicken {
        StoryChicken(EntityType<? extends Chicken> type, Level level) { super(type, level); }
        @Override public boolean isPushable() { return super.isPushable() && !getTags().contains(IN_SCENE); }
        @Override protected void registerGoals() {}
        @Override public boolean hurt(DamageSource source, float amount) { return false; }
    }

    public static final class StoryGoat extends Goat {
        StoryGoat(EntityType<? extends Goat> type, Level level) { super(type, level); }
        @Override public boolean isPushable() { return super.isPushable() && !getTags().contains(IN_SCENE); }
        @Override protected void registerGoals() {}
        @Override public boolean hurt(DamageSource source, float amount) { return false; }
    }
}
