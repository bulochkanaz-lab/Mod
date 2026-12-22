package ua.vilnahramota.server.npc;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.state.Life;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.server.story.DialogueEvent;
import ua.vilnahramota.server.story.QuestService;
import ua.vilnahramota.server.story.StoryService;
import ua.vilnahramota.server.world.Anchor;
import ua.vilnahramota.server.world.Blueprints;
import ua.vilnahramota.server.world.ZoneService;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

public final class NpcDirector {
    private static final Set<String> HUNT = Set.of("orest", "knight_1", "knight_2", "knight_3");
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, VilnaHramota.MOD_ID);
    public static final Supplier<EntityType<StoryNpc>> HUMAN = register("story_npc", StoryNpc::new, EntityType.PLAYER);
    public static final Supplier<EntityType<StoryNpc.StoryDonkey>> DONKEY = register("podatok", StoryNpc.StoryDonkey::new, EntityType.DONKEY);
    public static final Supplier<EntityType<StoryNpc.StoryChicken>> CHICKEN = register("hen", StoryNpc.StoryChicken::new, EntityType.CHICKEN);
    public static final Supplier<EntityType<StoryNpc.StoryGoat>> GOAT = register("goat", StoryNpc.StoryGoat::new, EntityType.GOAT);
    public static final Supplier<EntityType<StoryNpc.Boar>> BOAR = register("boar", StoryNpc.Boar::new, EntityType.PIG);
    static final Map<String, Supplier<? extends EntityType<? extends Mob>>> TYPES =
            Map.of("human", HUMAN, "donkey", DONKEY, "chicken", CHICKEN, "goat", GOAT, "boar", BOAR);
    private static final TicketController TICKETS = new TicketController(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "scene"));
    private static final Map<String, Actor> actors = new HashMap<>();
    private static final Map<UUID, Gaze> gazes = new HashMap<>();

    private static <T extends Mob> Supplier<EntityType<T>> register(String name, EntityType.EntityFactory<T> factory, EntityType<?> model) {
        return ENTITIES.register(name, id -> EntityType.Builder.of(factory, MobCategory.MISC)
                .sized(model.getWidth(), model.getHeight()).noSave().noSummon().build(id.toString()));
    }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) -> {
            e.put(HUMAN.get(), Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.25)
                    .add(Attributes.FOLLOW_RANGE, 24).build());
            e.put(DONKEY.get(), AbstractChestedHorse.createBaseChestedHorseAttributes().build());
            e.put(CHICKEN.get(), Chicken.createAttributes().build());
            e.put(GOAT.get(), Goat.createAttributes().build());
            e.put(BOAR.get(), Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.36)
                    .add(Attributes.FOLLOW_RANGE, 32).build());
        });
        bus.addListener((RegisterTicketControllersEvent e) -> e.register(TICKETS));
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new Schedule.Loader()));
        NeoForge.EVENT_BUS.register(NpcDirector.class);
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !ZoneService.isStoryWorld(level)) return;
        gazes.values().forEach(Gaze::apply);
        if (level.getGameTime() % 10 != 0) return;
        var state = StoryService.getState(level);
        update(level, state, phase(level, state));
    }

    private static Phase phase(ServerLevel level, StoryState state) {
        if (state.progress().chapter() == 1) {
            long time = level.getDayTime() % 24000;
            return time < 12000 ? Phase.MORNING : time < 13000 ? Phase.EVENING : Phase.NIGHT;
        }
        return state.clock().phase();
    }

    static void update(ServerLevel level, StoryState state, Phase phase) {
        actors.entrySet().removeIf(entry -> {
            Actor actor = entry.getValue();
            if (actor.ticket != null) {
                if (!actor.mob.isRemoved()) {
                    actor.follow(level);
                    return false;
                }
                actor.force(level, false);
                return true;
            }
            var rule = Schedule.all.get(entry.getKey());
            if (rule == null || actor.mob.isRemoved() || actor.mob.getType() != TYPES.get(rule.kind()).get()) {
                actor.mob.discard();
                return true;
            }
            return false;
        });
        Schedule.all.forEach((id, rule) -> {
            var actor = actors.get(id);
            if (actor != null && actor.ticket != null) return;
            var anchor = destination(id, rule, state, phase);
            if (anchor == null
                    || (!near(level, anchor.pos()) && (actor == null || !near(level, actor.mob.position())))) {
                if (actor != null) actors.remove(id).mob.discard();
                return;
            }
            if (actor == null) actor = create(level, id, rule, anchor);
            if (actor == null) return;
            if (actor.mob instanceof StoryNpc human) {
                human.identify(id, isNamed(state, id), rule.child());
            }
            actor.walk(level, anchor);
        });
    }

    private static Anchor destination(String id, Schedule rule, StoryState state, Phase phase) {
        if (rule.sceneOnly()) return null;
        // На посту не потрібна друга копія загону, який іде за кабаном або супроводжує героя.
        if (HUNT.contains(id) && (state.progress().scene().equals("c1.knights")
                || state.progress().scene().equals("c1.ride"))) return null;
        var saved = state.npcs().get(id);
        var life = saved == null ? Life.ACTIVE : saved.life();
        if (life == Life.DEAD || life == Life.AWAY) return null;
        if (saved != null && !saved.anchor().isBlank()) return ZoneService.anchor(saved.anchor());
        return ZoneService.anchor(life == Life.JAILED ? "dungeon.cell_2"
                : life == Life.SEIZED ? "yard.block" : rule.target(phase));
    }

    /** Далекого персонажа можна знайти за розкладом без завантаження його чанка. */
    public static Anchor scheduled(ServerLevel level, String id) {
        var rule = Schedule.all.get(id);
        var state = StoryService.getState(level);
        return rule == null ? null : destination(id, rule, state, phase(level, state));
    }

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || player.isSpectator() || !ZoneService.isStoryWorld(player.level())) return;
        for (var entry : actors.entrySet()) {
            if (entry.getValue().mob != event.getTarget()) continue;
            var before = StoryService.getState(player).progress().quests();
            if (QuestService.talkTo(player, entry.getKey())) {
                Blueprints.afterTalk(player, entry.getKey(), before);
                event.setCancellationResult(InteractionResult.CONSUME);
                event.setCanceled(true);
            }
            return;
        }
    }

    private static boolean near(ServerLevel level, Vec3 pos) {
        return level.players().stream().anyMatch(p -> p.distanceToSqr(pos) <= 64 * 64);
    }

    public static boolean isNamed(StoryState state, String id) {
        var rule = Schedule.all.get(id);
        if (rule != null && !rule.kind().equals("human")) return false;
        boolean family = (id.equals("les") || id.equals("sonia")) && named(state, "hanna");
        return (rule != null && rule.named()) || named(state, id) || family;
    }

    private static boolean named(StoryState state, String id) {
        var saved = state.npcs().get(id);
        return (saved != null && saved.named()) || state.flags().contains("npc." + id + ".named");
    }

    @SubscribeEvent
    public static void line(DialogueEvent.Line event) {
        var player = event.player();
        event.node().speaker().ifPresent(speaker -> {
            event.setSpeakerNamed(isNamed(StoryService.getState(player), speaker));
            if (!ZoneService.isStoryWorld(player.level())) return;
            event.node().lookAt().ifPresent(target -> {
                var gaze = new Gaze(speaker, target);
                gazes.put(player.getUUID(), gaze);
                gaze.apply();
            });
        });
    }

    @SubscribeEvent
    public static void closed(DialogueEvent.Closed event) {
        gazes.remove(event.player().getUUID());
    }

    // look_at діє до наступного look_at або кінця розмови. Актори можуть з'явитися пізніше.
    private record Gaze(String speaker, String target) {
        void apply() {
            var from = find(speaker);
            var to = find(target);
            if (from == null || to == null || from == to) return;
            from.lookAt(EntityAnchorArgument.Anchor.EYES, to.getEyePosition());
            from.setYBodyRot(from.getYRot());
            from.getLookControl().setLookAt(to, 30, 30);
        }
    }

    public static Mob find(String id) {
        Actor actor = actors.get(id);
        return actor == null || actor.mob.isRemoved() ? null : actor.mob;
    }

    private static Actor create(ServerLevel level, String id, Schedule rule, Anchor anchor) {
        Mob mob = TYPES.get(rule.kind()).get().create(level);
        if (mob == null) return null;
        mob.moveTo(anchor.pos().x, anchor.pos().y, anchor.pos().z, anchor.yaw(), 0);
        mob.setPersistenceRequired();
        mob.setCustomName(Component.translatable("npc." + id + ".role"));
        if (mob instanceof StoryNpc human) human.identify(id, rule.named(), rule.child());
        if (!level.addFreshEntity(mob)) return null;
        var actor = new Actor(mob);
        actors.put(id, actor);
        return actor;
    }

    /** М6 бере персонажа під керування сцени й повертає його через release. */
    public static Mob claim(ServerLevel level, String id, String at) {
        return claimAt(level, id, ZoneService.anchor(at));
    }

    public static Mob claim(ServerLevel level, String id) {
        if (!ZoneService.isStoryWorld(level)) return null;
        var rule = Schedule.all.get(id);
        if (rule == null || rule.sceneOnly()) return null;
        var state = StoryService.getState(level);
        var saved = state.npcs().get(id);
        String at = saved != null && !saved.anchor().isEmpty() ? saved.anchor() : rule.target(phase(level, state));
        return claim(level, id, at);
    }

    public static Mob claimAt(ServerLevel level, String id, Anchor anchor) {
        if (!ZoneService.isStoryWorld(level)) return null;
        var rule = Schedule.all.get(id);
        if (rule == null || anchor == null) return null;
        var actor = actors.get(id);
        if (actor != null && actor.mob.isRemoved()) {
            release(level, id);
            actors.remove(id);
            actor = null;
        }
        if (actor == null) actor = create(level, id, rule, anchor);
        if (actor == null) return null;
        if (actor.ticket == null) {
            actor.follow(level);
            actor.mob.getNavigation().stop();
            actor.mob.addTag(StoryNpc.IN_SCENE);
            if (actor.mob instanceof StoryNpc human) {
                human.identify(id, isNamed(StoryService.getState(level), id), rule.child());
            }
        }
        return actor.mob;
    }

    public static void release(ServerLevel level, String id) {
        var actor = actors.get(id);
        if (actor == null || actor.ticket == null) return;
        actor.force(level, false);
        actor.ticket = null;
        actor.mob.getNavigation().stop();
        actor.mob.removeTag(StoryNpc.IN_SCENE);
        var rule = Schedule.all.get(id);
        if (rule != null && rule.sceneOnly()) actor.mob.discard();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == ServerLevel.OVERWORLD) {
            actors.keySet().forEach(id -> release(level, id));
            actors.clear();
            gazes.clear();
        }
    }

    private static final class Actor {
        final Mob mob;
        ChunkPos ticket;
        Vec3 last;
        Vec3 target;
        long since;

        Actor(Mob mob) {
            this.mob = mob;
            this.last = mob.position();
        }

        void follow(ServerLevel level) {
            ChunkPos next = mob.chunkPosition();
            if (next.equals(ticket)) return;
            if (ticket != null) force(level, false);
            ticket = next;
            force(level, true);
        }

        void force(ServerLevel level, boolean add) {
            TICKETS.forceChunk(level, mob, ticket.x, ticket.z, add, true);
        }

        void walk(ServerLevel level, Anchor anchor) {
            Vec3 goal = anchor.pos();
            long now = level.getGameTime();
            if (!goal.equals(target)) mob.getNavigation().stop();
            if (!goal.equals(target) || last.distanceToSqr(mob.position()) > 0.25) {
                target = goal;
                last = mob.position();
                since = now;
            }
            var nav = mob.getNavigation();
            if (mob.distanceToSqr(goal) < 1) {
                nav.stop();
                since = now;
                return;
            }
            boolean hidden = now - since >= 100 && level.players().stream()
                    .noneMatch(p -> p.hasLineOfSight(mob) && p.getLookAngle().dot(mob.position().subtract(p.position())) > 0);
            if (!near(level, mob.position()) || hidden || now - since >= 200) {
                nav.stop();
                mob.teleportTo(goal.x, goal.y, goal.z);
                since = now;
            } else if (nav.isDone()) {
                Vec3 delta = goal.subtract(mob.position());
                Vec3 step = delta.length() > 24 ? mob.position().add(delta.normalize().scale(24)) : goal;
                nav.moveTo(step.x, step.y, step.z, 1);
            }
        }
    }
}
