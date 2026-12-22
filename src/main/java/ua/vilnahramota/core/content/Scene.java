package ua.vilnahramota.core.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Сцена з data/vilna_hramota/story/scenes/ (TECH_SPEC 4.4). Назва файлу збігається з id.
 * Кроки виконує SceneRunner (М6); тут лише формат і перевірка посилань.
 *
 * Ціль (поля near, to, at, target) — це "player", назва NPC або назва якоря.
 */
public record Scene(String id, List<Step> steps) {
    public Scene {
        steps = List.copyOf(steps);
    }

    /** Ціль "гравець" у полях near, to, at, target. */
    public static final String PLAYER = "player";

    /**
     * Один крок.
     *
     * @param label     мітка для branch, on_timeout і on_hit
     * @param safePoint звідси сцена продовжиться після виходу з гри (Б25)
     */
    public record Step(Optional<String> label, boolean safePoint, Action action) {
    }

    /** Що робить крок, поле "do": spawn, walk, look, say, dialogue, wait, fade, camera, sound, teleport, branch, set_flag, effects, start_scene, stop. */
    public sealed interface Action {
        String kind();
    }

    /** Ставить NPC біля цілі. */
    public record Spawn(String npc, String near, int distance) implements Action {
        public String kind() {
            return "spawn";
        }
    }

    /**
     * NPC іде до цілі й зупиняється за stopAt блоків. Якщо не дійшов за timeout секунд, сцена йде на мітку onTimeout.
     * Якщо гравець тим часом ударив когось з акторів сцени, вона йде на мітку onHit (сценарій, розділ 1: «битися»).
     * followers ідуть за ним. passBy задає фоновий пробіг на вказану кількість блоків за ціль.
     */
    public record Walk(String npc, String to, int stopAt, Optional<Integer> timeout, Optional<String> onTimeout,
                       Optional<String> onHit, int passBy, List<String> followers) implements Action {
        public Walk {
            followers = List.copyOf(followers);
        }

        public Walk(String npc, String to, int stopAt, Optional<Integer> timeout, Optional<String> onTimeout,
                    Optional<String> onHit) {
            this(npc, to, stopAt, timeout, onTimeout, onHit, 0, List.of());
        }

        public String kind() {
            return "walk";
        }
    }

    /** NPC дивиться на ціль. */
    public record Look(String npc, String at) implements Action {
        public String kind() {
            return "look";
        }
    }

    /** Коротка репліка субтитром, не зупиняє гравця (TECH_SPEC 7.3). */
    public record Say(String npc, String text) implements Action {
        public String kind() {
            return "say";
        }
    }

    /** Розмова з dialogues/. */
    public record ShowDialogue(String id) implements Action {
        public String kind() {
            return "dialogue";
        }
    }

    /** Пауза. */
    public record Wait(float seconds) implements Action {
        public String kind() {
            return "wait";
        }
    }

    /** Затемнення або його зняття (TECH_SPEC 8, «Темний екран»). */
    public record Fade(FadeTo to, float seconds) implements Action {
        public String kind() {
            return "fade";
        }
    }

    public enum FadeTo { BLACK, CLEAR }

    /**
     * Камера переходить до цілі, "player" повертає її героєві (TECH_SPEC 4.4). ride: герой їде разом із камерою.
     * Його переносить до якоря, самого його не видно, а швидкість рівна. Без цього далека камера показує порожнечу:
     * клієнт вантажить світ навколо тіла героя.
     */
    public record Camera(String to, float seconds, boolean ride) implements Action {
        public String kind() {
            return "camera";
        }
    }

    /** Звук біля цілі. */
    public record Sound(String sound, String at, float pitch) implements Action {
        public String kind() {
            return "sound";
        }

        /** Номер нотного блока (0–24) для цієї висоти звуку: за ним нота над головою має свій колір (TECH_SPEC 8). */
        public static int note(float pitch) {
            return Math.clamp(Math.round(12 + 12 * Math.log(pitch) / Math.log(2)), 0, 24);
        }
    }

    /** Переносить гравця або NPC на якір. */
    public record Teleport(String target, String anchor) implements Action {
        public String kind() {
            return "teleport";
        }
    }

    /** Якщо умова виконується, сцена йде на мітку then, інакше на else або до наступного кроку. */
    public record Branch(Condition condition, String then, Optional<String> otherwise) implements Action {
        public String kind() {
            return "branch";
        }
    }

    /** Ставить або знімає прапорець. */
    public record SetFlag(String flag, boolean value) implements Action {
        public String kind() {
            return "set_flag";
        }
    }

    /** Будь-які ефекти з TECH_SPEC 4.2. */
    public record RunEffects(List<Effect> effects) implements Action {
        public RunEffects {
            effects = List.copyOf(effects);
        }

        public String kind() {
            return "effects";
        }
    }

    /** Запускає іншу сцену. */
    public record StartScene(String scene) implements Action {
        public String kind() {
            return "start_scene";
        }
    }

    /** Кінець сцени. */
    public record Stop() implements Action {
        public String kind() {
            return "stop";
        }
    }

    private static final MapCodec<Action> ACTION = actionCodec();

    public static final Codec<Step> STEP_CODEC = RecordCodecBuilder.create(i -> i.group(
            ContentCodecs.ID.optionalFieldOf("label").forGetter(Step::label),
            Codec.BOOL.optionalFieldOf("safe_point", false).forGetter(Step::safePoint),
            ACTION.forGetter(Step::action)
    ).apply(i, Step::new));

    public static final Codec<Scene> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
            ContentCodecs.ID.fieldOf("id").forGetter(Scene::id),
            ContentCodecs.nonEmptyList(STEP_CODEC).fieldOf("steps").forGetter(Scene::steps)
    ).apply(i, Scene::new)));

    private static MapCodec<Action> actionCodec() {
        Map<String, MapCodec<? extends Action>> kinds = new LinkedHashMap<>();
        kinds.put("spawn", RecordCodecBuilder.<Spawn>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("npc").forGetter(Spawn::npc),
                ContentCodecs.ID.fieldOf("near").forGetter(Spawn::near),
                ContentCodecs.NON_NEGATIVE.optionalFieldOf("distance", 0).forGetter(Spawn::distance)
        ).apply(i, Spawn::new)));
        kinds.put("walk", RecordCodecBuilder.<Walk>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("npc").forGetter(Walk::npc),
                ContentCodecs.ID.fieldOf("to").forGetter(Walk::to),
                ContentCodecs.NON_NEGATIVE.optionalFieldOf("stop_at", 0).forGetter(Walk::stopAt),
                ContentCodecs.POSITIVE.optionalFieldOf("timeout").forGetter(Walk::timeout),
                ContentCodecs.ID.optionalFieldOf("on_timeout").forGetter(Walk::onTimeout),
                ContentCodecs.ID.optionalFieldOf("on_hit").forGetter(Walk::onHit),
                ContentCodecs.NON_NEGATIVE.optionalFieldOf("pass_by", 0).forGetter(Walk::passBy),
                ContentCodecs.ID.listOf().optionalFieldOf("followers", List.of()).forGetter(Walk::followers)
        ).apply(i, Walk::new)));
        kinds.put("look", RecordCodecBuilder.<Look>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("npc").forGetter(Look::npc),
                ContentCodecs.ID.fieldOf("at").forGetter(Look::at)
        ).apply(i, Look::new)));
        kinds.put("say", RecordCodecBuilder.<Say>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("npc").forGetter(Say::npc),
                ContentCodecs.ID.fieldOf("text").forGetter(Say::text)
        ).apply(i, Say::new)));
        kinds.put("dialogue", ContentCodecs.ID.fieldOf("id").<ShowDialogue>xmap(ShowDialogue::new, ShowDialogue::id));
        kinds.put("wait", ContentCodecs.NON_NEGATIVE_FLOAT.fieldOf("seconds").<Wait>xmap(Wait::new, Wait::seconds));
        kinds.put("fade", RecordCodecBuilder.<Fade>mapCodec(i -> i.group(
                ContentCodecs.lowerEnum(FadeTo.class).fieldOf("to").forGetter(Fade::to),
                ContentCodecs.NON_NEGATIVE_FLOAT.fieldOf("seconds").forGetter(Fade::seconds)
        ).apply(i, Fade::new)));
        kinds.put("camera", RecordCodecBuilder.<Camera>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("to").forGetter(Camera::to),
                ContentCodecs.NON_NEGATIVE_FLOAT.optionalFieldOf("seconds", 0f).forGetter(Camera::seconds),
                Codec.BOOL.optionalFieldOf("ride", false).forGetter(Camera::ride)
        ).apply(i, Camera::new)));
        kinds.put("sound", RecordCodecBuilder.<Sound>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("sound").forGetter(Sound::sound),
                ContentCodecs.ID.optionalFieldOf("at", PLAYER).forGetter(Sound::at),
                ContentCodecs.NON_NEGATIVE_FLOAT.optionalFieldOf("pitch", 1f).forGetter(Sound::pitch)
        ).apply(i, Sound::new)));
        kinds.put("teleport", RecordCodecBuilder.<Teleport>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("target").forGetter(Teleport::target),
                ContentCodecs.ID.fieldOf("anchor").forGetter(Teleport::anchor)
        ).apply(i, Teleport::new)));
        kinds.put("branch", RecordCodecBuilder.<Branch>mapCodec(i -> i.group(
                Condition.CODEC.fieldOf("if").forGetter(Branch::condition),
                ContentCodecs.ID.fieldOf("then").forGetter(Branch::then),
                ContentCodecs.ID.optionalFieldOf("else").forGetter(Branch::otherwise)
        ).apply(i, Branch::new)));
        kinds.put("set_flag", RecordCodecBuilder.<SetFlag>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("flag").forGetter(SetFlag::flag),
                Codec.BOOL.optionalFieldOf("value", true).forGetter(SetFlag::value)
        ).apply(i, SetFlag::new)));
        kinds.put("effects", ContentCodecs.nonEmptyList(Effect.CODEC).fieldOf("effects")
                .<RunEffects>xmap(RunEffects::new, RunEffects::effects));
        kinds.put("start_scene", ContentCodecs.ID.fieldOf("scene").<StartScene>xmap(StartScene::new, StartScene::scene));
        kinds.put("stop", MapCodec.unit(new Stop()));
        return ContentCodecs.dispatchMap("do", kinds, Action::kind, "label", "safe_point");
    }
}
