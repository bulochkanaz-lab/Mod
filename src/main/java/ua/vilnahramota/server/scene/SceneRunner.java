package ua.vilnahramota.server.scene;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Progress;
import ua.vilnahramota.core.state.SceneResume;
import ua.vilnahramota.network.SceneCue;
import ua.vilnahramota.network.SceneCue.Kind;
import ua.vilnahramota.server.content.ContentLoader;
import ua.vilnahramota.server.npc.NpcDirector;
import ua.vilnahramota.server.npc.NpcHitEvent;
import ua.vilnahramota.server.story.DialogueEvent;
import ua.vilnahramota.server.story.DialogueService;
import ua.vilnahramota.server.story.StoryService;
import ua.vilnahramota.server.world.ZoneService;

import java.util.HashMap;
import java.util.Map;

/** Одна активна сцена на сюжетний світ. Сервер виконує один крок або його частину за тік. */
public final class SceneRunner {
    private static final int SUBTITLE_TICKS = 60;
    private static SceneRunner active;
    private final ServerPlayer player;
    private final Scene scene;
    private final SceneActors actors;
    private final Map<String, Integer> labels = new HashMap<>();
    private SceneResume saved;
    private int checkpoint;
    private int index;
    private int elapsed;
    private int passed;
    private boolean black;
    private String camera;
    private String dialogue;

    private SceneRunner(ServerPlayer player, Scene scene, Progress progress) {
        this.player = player;
        this.scene = scene;
        this.actors = new SceneActors(player);
        for (int i = 0; i < scene.steps().size(); i++) {
            var label = scene.steps().get(i).label();
            if (label.isPresent()) labels.put(label.get(), i);
        }
        checkpoint = index = progress.sceneStep();
        saved = progress.resume();
        black = saved.black();
        camera = saved.camera();
    }

    public static boolean start(ServerPlayer player, String id) {
        if (!ZoneService.isStoryWorld(player.level()) || DialogueService.isOpen(player)
                || !StoryService.getState(player).progress().scene().isEmpty()
                || !ContentLoader.current().scenes().containsKey(id)) return false;
        StoryService.apply(player.server, new StoryEvent.StartScene(id));
        return true;
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) tickPlayer(player, ContentLoader.current().scenes());
    }

    public static void tickPlayer(ServerPlayer player, Map<String, Scene> scenes) {
        if (active != null && active.player != player) return;
        if (!ZoneService.isStoryWorld(player.level()) || !player.isAlive()) {
            suspend(player, true);
            return;
        }
        var progress = StoryService.getState(player).progress();
        if (active != null && !active.scene.id().equals(progress.scene())) suspend(player, true);
        if (progress.scene().isEmpty()) return;
        try {
            if (active == null) {
                if (DialogueService.isOpen(player)) return;
                var scene = scenes.get(progress.scene());
                if (scene == null) throw new IllegalStateException("Missing scene " + progress.scene());
                active = new SceneRunner(player, scene, progress);
                active.restore();
            }
            active.step();
        } catch (IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException ex) {
            int index = active == null ? progress.sceneStep() : active.index;
            VilnaHramota.LOGGER.error("Cannot run scene {} step {}", progress.scene(), index, ex);
            player.sendSystemMessage(Component.translatable("vg.scene.error", progress.scene(), index));
            finish(player);
        }
    }

    private void restore() {
        send(new SceneCue(Kind.BEGIN, 0));
        if (black) send(new SceneCue(Kind.BLACK, 0));
        actors.restore(saved);
        if (!camera.isEmpty()) camera(camera, 0, false);
    }

    private void send(SceneCue cue) {
        PacketDistributor.sendToPlayer(player, cue);
    }

    private void camera(String id, int ticks, boolean ride) {
        if (Scene.PLAYER.equals(id)) {
            camera = "";
            send(new SceneCue(Kind.PLAYER, ticks));
        } else {
            camera = id;
            var view = actors.target(id, true);
            var eye = ZoneService.anchor(id) == null ? view.pos() : view.pos().add(0, player.getEyeHeight(), 0);
            // На два тіки довше за крок: камера не завмирає між відрізками поїздки, бо наступний приходить раніше.
            if (ride && ticks > 0) ticks += 2;
            send(new SceneCue(ride ? Kind.RIDE : Kind.CAMERA, ticks, eye, view.yaw(), 0, "", ""));
        }
    }

    private static int ticks(float seconds) {
        return Math.round(seconds * 20);
    }

    private int jump(String label) {
        Integer next = labels.get(label);
        if (next == null) throw new IllegalStateException("Unknown label " + label);
        return next;
    }

    private void step() {
        if (index == scene.steps().size()) {
            finish(player);
            return;
        }
        var step = scene.steps().get(index);
        if (elapsed == 0 && passed > 0 && step.safePoint()) {
            checkpoint = index;
            passed = 0;
            save(actors.snapshot(camera, black));
        }
        actors.tickRunners();
        if (dialogue != null) return;
        actors.faceTargets();
        int next = index + 1;
        boolean replay = passed < saved.route().size();
        switch (step.action()) {
            case Scene.Spawn spawn -> actors.spawn(spawn);
            case Scene.Walk walk -> {
                if (!actors.walk(walk, elapsed)) {
                    if (walk.timeout().isEmpty() || elapsed < ticks(walk.timeout().get())) {
                        elapsed++;
                        return;
                    }
                    actors.actor(walk.npc()).getNavigation().stop();
                    next = walk.onTimeout().map(this::jump).orElse(next);
                }
            }
            case Scene.Look look -> actors.look(look);
            case Scene.Say say -> {
                if (elapsed == 0) {
                    actors.actor(say.npc());
                    boolean named = NpcDirector.isNamed(StoryService.getState(player), say.npc());
                    String speaker = "npc." + say.npc() + (named ? ".name" : ".role");
                    send(new SceneCue(Kind.SAY, SUBTITLE_TICKS, player.position(), 0, 0, say.text(), speaker));
                }
                if (elapsed++ < SUBTITLE_TICKS) return;
            }
            case Scene.ShowDialogue show -> {
                if (!replay) {
                    if (DialogueService.isOpen(player)) return;
                    dialogue = show.id();
                    boolean started = saved.dialogueNode().isEmpty()
                            ? DialogueService.start(player, dialogue)
                            : DialogueService.resume(player, dialogue, saved.dialogueNode());
                    if (!started || !DialogueService.isOpen(player))
                        throw new IllegalStateException("Failed to open dialogue " + show.id());
                    return;
                }
            }
            case Scene.Wait wait -> {
                if (elapsed++ < ticks(wait.seconds())) return;
            }
            case Scene.Fade fade -> {
                int duration = ticks(fade.seconds());
                if (elapsed == 0) {
                    black = fade.to() == Scene.FadeTo.BLACK;
                    send(new SceneCue(black ? Kind.BLACK : Kind.CLEAR, duration));
                }
                if (elapsed++ < duration) return;
            }
            case Scene.Camera move -> {
                int duration = ticks(move.seconds());
                if (elapsed == 0) {
                    if (move.ride()) actors.teleport(new Scene.Teleport(Scene.PLAYER, move.to()));
                    camera(move.to(), duration, move.ride());
                }
                if (elapsed++ < duration) return;
            }
            case Scene.Sound sound -> send(new SceneCue(Kind.SOUND, 0, actors.target(sound.at(), true).pos(),
                    0, sound.pitch(), sound.sound(), ""));
            case Scene.Teleport teleport -> actors.teleport(teleport);
            case Scene.Branch branch -> {
                if (!replay) next = StoryService.test(player, branch.condition()) ? jump(branch.then())
                        : branch.otherwise().map(this::jump).orElse(next);
            }
            case Scene.SetFlag flag -> {
                if (!replay) StoryService.setFlag(player.server, flag.flag(), flag.value());
            }
            case Scene.RunEffects effects -> {
                if (!replay) {
                    var progress = StoryService.applyEffects(player, effects.effects()).progress();
                    if (!scene.id().equals(progress.scene())) {
                        suspend(player, true);
                        return;
                    }
                }
            }
            case Scene.StartScene start -> {
                StoryService.apply(player.server, new StoryEvent.StartScene(start.scene()));
                suspend(player, true);
                return;
            }
            case Scene.Stop stop -> {
                finish(player);
                return;
            }
        }
        advance(next);
    }

    // Повторюємо постановку від safe_point, але не видаємо предмети й нагороди вдруге.
    private void advance(int next) {
        if (passed < saved.route().size()) next = saved.route().get(passed);
        else save(saved.advance(next));
        index = next;
        passed++;
        elapsed = 0;
        if (index == scene.steps().size()) finish(player);
    }

    private void save(SceneResume resume) {
        saved = resume;
        StoryService.apply(player.server, new StoryEvent.SaveScene(scene.id(), checkpoint, saved));
    }

    private static boolean owns(DialogueEvent event) {
        return active != null && active.player == event.player() && event.dialogue().equals(active.dialogue)
                && active.scene.id().equals(StoryService.getState(event.player()).progress().scene());
    }

    @SubscribeEvent
    public static void line(DialogueEvent.Line event) {
        if (owns(event)) active.save(active.saved.inDialogue(event.nodeId()));
    }

    @SubscribeEvent
    public static void closed(DialogueEvent.Closed event) {
        if (!owns(event)) return;
        active.dialogue = null;
        if (event.finished()) active.advance(active.index + 1);
    }

    /** М9: гравець ударив актора, поки той іде: сцена переходить на мітку on_hit (сценарій, розділ 1: «битися»). */
    @SubscribeEvent
    public static void hit(NpcHitEvent event) {
        var scene = active;
        if (scene == null || scene.player != event.player() || !scene.actors.plays(event.npc())
                || !scene.scene.id().equals(StoryService.getState(event.player()).progress().scene())) return;
        // Кожен spawn займає тік. Перший лицар уже може отримати удар, поки з'являються інші.
        int index = scene.index;
        while (index < scene.scene.steps().size() && scene.scene.steps().get(index).action() instanceof Scene.Spawn) index++;
        if (index < scene.scene.steps().size()
                && scene.scene.steps().get(index).action() instanceof Scene.Walk walk && walk.onHit().isPresent()) {
            scene.actors.actor(walk.npc()).getNavigation().stop();
            walk.followers().stream().filter(scene.actors::plays).forEach(id -> scene.actors.actor(id).getNavigation().stop());
            scene.advance(scene.jump(walk.onHit().get()));
        }
    }

    /**
     * М9: у розмові, в темряві й поки камера не в нього, герой не може захиститися, тож шкоди не отримує.
     * Інакше зомбі на світанку третього дня міг убити його посеред «Чий ти?» або поїздки.
     */
    @SubscribeEvent
    public static void protect(LivingIncomingDamageEvent event) {
        if (active != null && active.player == event.getEntity()
                && (active.black || !active.camera.isEmpty() || active.dialogue != null)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) event.setCanceled(true);
    }

    private static void finish(ServerPlayer player) {
        StoryService.apply(player.server, new StoryEvent.SaveScene("", 0, SceneResume.EMPTY));
        suspend(player, true);
    }

    public static void suspend(ServerPlayer player, boolean notify) {
        if (active == null || active.player != player) return;
        var previous = active;
        active = null;
        previous.actors.release();
        if (notify) {
            if (previous.dialogue != null) DialogueService.stop(player);
            previous.send(new SceneCue(Kind.END, 0));
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) suspend(player, false);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        if (active != null) suspend(active.player, false);
    }
}
