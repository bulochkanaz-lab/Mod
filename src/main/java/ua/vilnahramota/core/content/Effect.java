package ua.vilnahramota.core.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Evidence;
import ua.vilnahramota.core.state.Life;
import ua.vilnahramota.core.state.Scale;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Ефект із контенту (TECH_SPEC 4.2): set_flag, add_scale, add_coins, add_debt, give_item, take_item,
 * add_evidence, grant_charter, start_quest, start_scene, apply_patch, end_phase, record_fact, set_npc,
 * play_sound. Нові типи додаємо лише разом зі списком у TECH_SPEC.
 *
 * Ефект, що змінює стан, стає подією StoryEvent і проходить через StoryService.apply (2.6, правило 2).
 * Предмети й звук діють на світ, їх виконує сервер (StoryService.applyEffects).
 */
public sealed interface Effect {
    /** Тип у JSON, поле "type". */
    String type();

    /** Подія для стану історії. Порожньо для ефектів, що діють на світ: give_item, take_item, play_sound. */
    Optional<StoryEvent> toEvent();

    Codec<Effect> CODEC = Effect.codec();

    /** Ставить прапорець, а з "value": false знімає. */
    record SetFlag(String flag, boolean value) implements Effect {
        public String type() {
            return "set_flag";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.SetFlag(flag, value));
        }
    }

    /** Змінює шкалу на value в межах 0–100. checkContent не пропускає зміну більшу за 40 (TECH_SPEC 4.5). */
    record AddScale(Scale scale, int value) implements Effect {
        public String type() {
            return "add_scale";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.AddScale(scale, value));
        }
    }

    /** Додає монети, від'ємне value забирає. Менше за нуль монет не стає: спершу перевір coins_min. */
    record AddCoins(int value) implements Effect {
        public String type() {
            return "add_coins";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.AddCoins(value));
        }
    }

    /** Додає борг, від'ємне value його гасить (TECH_SPEC 6.2). */
    record AddDebt(int value) implements Effect {
        public String type() {
            return "add_debt";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.AddDebt(value));
        }
    }

    /** Дає гравцеві count предметів item. Що не влізло в інвентар, падає поруч. */
    record GiveItem(String item, int count) implements Effect {
        public String type() {
            return "give_item";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.empty();
        }
    }

    /** Забирає до count предметів item. Скільки є, стільки й забере: спершу перевір has_item. */
    record TakeItem(String item, int count) implements Effect {
        public String type() {
            return "take_item";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.empty();
        }
    }

    /** Додає доказ у справу Тимоша (TECH_SPEC 6.4). */
    record AddEvidence(Evidence evidence) implements Effect {
        public String type() {
            return "add_evidence";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.AddEvidence(evidence));
        }
    }

    /** Вільна грамота героя «Ніхто, вільний» (сценарій, розділ 4). */
    record GrantCharter() implements Effect {
        public String type() {
            return "grant_charter";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.GrantCharter());
        }
    }

    /** Розпочинає завдання з quests/. */
    record StartQuest(String quest) implements Effect {
        public String type() {
            return "start_quest";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.StartQuest(quest));
        }
    }

    /** Розпочинає сцену з scenes/. */
    record StartScene(String scene) implements Effect {
        public String type() {
            return "start_scene";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.StartScene(scene));
        }
    }

    /** Записує зміну в місті: новий дах, вода в колодязі тощо (TECH_SPEC 8, WorldPatches). */
    record ApplyPatch(String patch) implements Effect {
        public String type() {
            return "apply_patch";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.ApplyPatch(patch));
        }
    }

    /** Дія на пів дня: ранок → вечір → ніч (TECH_SPEC 3.5). */
    record EndPhase() implements Effect {
        public String type() {
            return "end_phase";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.EndPhase());
        }
    }

    /** Записує, що герой дізнався, і в який день (приклад 3.3: "facts"). */
    record RecordFact(String fact) implements Effect {
        public String type() {
            return "record_fact";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.RecordFact(fact));
        }
    }

    /** Змінює стан NPC: life, named, anchor. Потрібне хоча б одне з трьох полів. */
    record SetNpc(String npc, Optional<Life> life, Optional<Boolean> named, Optional<String> anchor) implements Effect {
        public String type() {
            return "set_npc";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.of(new StoryEvent.SetNpc(npc, life, named, anchor));
        }
    }

    /** Звук біля гравця. volume і pitch, як у ванільному /playsound, за замовчуванням 1. */
    record PlaySound(String sound, float volume, float pitch) implements Effect {
        public String type() {
            return "play_sound";
        }

        public Optional<StoryEvent> toEvent() {
            return Optional.empty();
        }
    }

    private static Codec<Effect> codec() {
        Map<String, MapCodec<? extends Effect>> types = new LinkedHashMap<>();
        types.put("set_flag", RecordCodecBuilder.<SetFlag>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("flag").forGetter(SetFlag::flag),
                Codec.BOOL.optionalFieldOf("value", true).forGetter(SetFlag::value)
        ).apply(i, SetFlag::new)));
        types.put("add_scale", RecordCodecBuilder.<AddScale>mapCodec(i -> i.group(
                ContentCodecs.SCALE.fieldOf("scale").forGetter(AddScale::scale),
                Codec.INT.fieldOf("value").forGetter(AddScale::value)
        ).apply(i, AddScale::new)));
        types.put("add_coins", Codec.INT.fieldOf("value").<AddCoins>xmap(AddCoins::new, AddCoins::value));
        types.put("add_debt", Codec.INT.fieldOf("value").<AddDebt>xmap(AddDebt::new, AddDebt::value));
        types.put("give_item", RecordCodecBuilder.<GiveItem>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("item").forGetter(GiveItem::item),
                ContentCodecs.POSITIVE.optionalFieldOf("count", 1).forGetter(GiveItem::count)
        ).apply(i, GiveItem::new)));
        types.put("take_item", RecordCodecBuilder.<TakeItem>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("item").forGetter(TakeItem::item),
                ContentCodecs.POSITIVE.optionalFieldOf("count", 1).forGetter(TakeItem::count)
        ).apply(i, TakeItem::new)));
        types.put("add_evidence", ContentCodecs.lowerEnum(Evidence.class).fieldOf("evidence")
                .<AddEvidence>xmap(AddEvidence::new, AddEvidence::evidence));
        types.put("grant_charter", MapCodec.unit(new GrantCharter()));
        types.put("start_quest", ContentCodecs.ID.fieldOf("quest").<StartQuest>xmap(StartQuest::new, StartQuest::quest));
        types.put("start_scene", ContentCodecs.ID.fieldOf("scene").<StartScene>xmap(StartScene::new, StartScene::scene));
        types.put("apply_patch", ContentCodecs.ID.fieldOf("patch").<ApplyPatch>xmap(ApplyPatch::new, ApplyPatch::patch));
        types.put("end_phase", MapCodec.unit(new EndPhase()));
        types.put("record_fact", ContentCodecs.ID.fieldOf("fact").<RecordFact>xmap(RecordFact::new, RecordFact::fact));
        types.put("set_npc", RecordCodecBuilder.<SetNpc>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("npc").forGetter(SetNpc::npc),
                ContentCodecs.lowerEnum(Life.class).optionalFieldOf("life").forGetter(SetNpc::life),
                Codec.BOOL.optionalFieldOf("named").forGetter(SetNpc::named),
                ContentCodecs.ID.optionalFieldOf("anchor").forGetter(SetNpc::anchor)
        ).apply(i, SetNpc::new)).validate(effect -> effect.life().isPresent() || effect.named().isPresent()
                || effect.anchor().isPresent()
                ? DataResult.success(effect)
                : DataResult.error(() -> "set_npc без змін: потрібне life, named або anchor")));
        types.put("play_sound", RecordCodecBuilder.<PlaySound>mapCodec(i -> i.group(
                ContentCodecs.ID.fieldOf("sound").forGetter(PlaySound::sound),
                ContentCodecs.NON_NEGATIVE_FLOAT.optionalFieldOf("volume", 1f).forGetter(PlaySound::volume),
                ContentCodecs.NON_NEGATIVE_FLOAT.optionalFieldOf("pitch", 1f).forGetter(PlaySound::pitch)
        ).apply(i, PlaySound::new)));
        return ContentCodecs.dispatch("type", types, Effect::type);
    }
}
