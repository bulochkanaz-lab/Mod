package ua.vilnahramota.core.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Objects;

/**
 * Числа балансу з data/vilna_hramota/story/balance.json (TECH_SPEC 1.4; 2.6, правило 5).
 * Тут лише ті числа, які вже читає код. Модулі, що додають механіки, додають і свої числа.
 *
 * Поточний баланс ставить завантажувач контенту (server/content), правила читають його через current().
 */
public record Balance(Start start, AddressLaw address, Hanna hanna, Verdicts verdicts, Market trade,
                      WorkshopLaw workshop, Ballot election, Endings ending, Quests quests, Night night,
                      ChapterOne chapterOne) {

    private static volatile Balance current;

    /** Баланс, який зараз діє в грі. */
    public static Balance current() {
        Balance value = current;
        if (value == null) {
            throw new IllegalStateException("balance.json is not loaded yet");
        }
        return value;
    }

    /** Ставить новий баланс. Викликає завантажувач контенту, а в тестах підготовка тесту. */
    public static void install(Balance balance) {
        current = Objects.requireNonNull(balance);
    }

    /** Стартові шкали (сценарій, «Довіра й закони міста»). Терпіння Ганни стартує з вироку. */
    public record Start(int trustZlata, int respectCity, int angerBaron) {
        private static final Codec<Integer> SCALE = Codec.intRange(0, 100);

        public static final Codec<Start> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                SCALE.fieldOf("trust_zlata").forGetter(Start::trustZlata),
                SCALE.fieldOf("respect_city").forGetter(Start::respectCity),
                SCALE.fieldOf("anger_baron").forGetter(Start::angerBaron)
        ).apply(i, Start::new)));
    }

    /**
     * Прописка й щоденні платежі (TECH_SPEC 6.2): штраф другого ранку без адреси, податок містянина
     * й внесок родині Тимоша за дах і їжу. Платежі стягує ранок (CalendarRules), що не покривають монети, іде в борг.
     */
    public record AddressLaw(int fine, int tax, int familyFee) {
        public static final Codec<AddressLaw> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.NON_NEGATIVE.fieldOf("fine").forGetter(AddressLaw::fine),
                ContentCodecs.NON_NEGATIVE.fieldOf("tax").forGetter(AddressLaw::tax),
                ContentCodecs.NON_NEGATIVE.fieldOf("family_fee").forGetter(AddressLaw::familyFee)
        ).apply(i, AddressLaw::new)));
    }

    /** Терпіння Ганни (TECH_SPEC 6.8): щоранкова втрата й те, що можна повернути за день. */
    public record Hanna(int morningLoss, int dailyGainLimit, int actionGain) {
        public static final Codec<Hanna> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.NON_NEGATIVE.fieldOf("morning_loss").forGetter(Hanna::morningLoss),
                ContentCodecs.NON_NEGATIVE.fieldOf("daily_gain_limit").forGetter(Hanna::dailyGainLimit),
                ContentCodecs.NON_NEGATIVE.fieldOf("action_gain").forGetter(Hanna::actionGain)
        ).apply(i, Hanna::new)));
    }

    /** Що дає один вирок (TECH_SPEC 6.5): терпіння Ганни на старті й приріст поваги міста. */
    public record VerdictValues(int hannaPatience, int respect) {
        public static final Codec<VerdictValues> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.intRange(0, 100).fieldOf("hanna_patience").forGetter(VerdictValues::hannaPatience),
                ContentCodecs.NON_NEGATIVE.fieldOf("respect").forGetter(VerdictValues::respect)
        ).apply(i, VerdictValues::new)));
    }

    /** Чотири вироки за очками 0–1, 2, 3, 4. */
    public record Verdicts(VerdictValues quarry, VerdictValues released, VerdictValues acquitted,
                           VerdictValues acquittedAndArrest) {
        public static final Codec<Verdicts> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                VerdictValues.CODEC.fieldOf("quarry").forGetter(Verdicts::quarry),
                VerdictValues.CODEC.fieldOf("released").forGetter(Verdicts::released),
                VerdictValues.CODEC.fieldOf("acquitted").forGetter(Verdicts::acquitted),
                VerdictValues.CODEC.fieldOf("acquitted_and_arrest").forGetter(Verdicts::acquittedAndArrest)
        ).apply(i, Verdicts::new)));
    }

    /** Один товар (TECH_SPEC 6.6): розмір партії, ціна в розділі 4 і найнижча ціна в розділі 5. */
    public record GoodValues(int batch, int start, int floor) {
        public static final Codec<GoodValues> CODEC = ContentCodecs.object(RecordCodecBuilder.<GoodValues>mapCodec(i -> i.group(
                ContentCodecs.POSITIVE.fieldOf("batch").forGetter(GoodValues::batch),
                ContentCodecs.NON_NEGATIVE.fieldOf("start").forGetter(GoodValues::start),
                ContentCodecs.NON_NEGATIVE.fieldOf("floor").forGetter(GoodValues::floor)
        ).apply(i, GoodValues::new)).validate(good -> good.floor() <= good.start()
                ? DataResult.success(good)
                : DataResult.error(() -> "floor більший за start")));
    }

    /** Товари, які купують купці (TECH_SPEC 6.6). */
    public record Goods(GoodValues iron, GoodValues bread, GoodValues wool, GoodValues dye) {
        public static final Codec<Goods> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                GoodValues.CODEC.fieldOf("iron").forGetter(Goods::iron),
                GoodValues.CODEC.fieldOf("bread").forGetter(Goods::bread),
                GoodValues.CODEC.fieldOf("wool").forGetter(Goods::wool),
                GoodValues.CODEC.fieldOf("dye").forGetter(Goods::dye)
        ).apply(i, Goods::new)));
    }

    /** Торгівля й борг (TECH_SPEC 6.6, 6.2). */
    public record Market(int batchesPerDay, int fallDays, int debtLimit, Goods goods) {
        public static final Codec<Market> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.NON_NEGATIVE.fieldOf("batches_per_day").forGetter(Market::batchesPerDay),
                ContentCodecs.POSITIVE.fieldOf("fall_days").forGetter(Market::fallDays),
                ContentCodecs.NON_NEGATIVE.fieldOf("debt_limit").forGetter(Market::debtLimit),
                Goods.CODEC.fieldOf("goods").forGetter(Market::goods)
        ).apply(i, Market::new)));
    }

    /** Паперова майстерня (TECH_SPEC 6.10): гнів барона за кожен новий етап. */
    public record WorkshopLaw(int angerPerStage) {
        public static final Codec<WorkshopLaw> CODEC = ContentCodecs.object(
                ContentCodecs.NON_NEGATIVE.fieldOf("anger_per_stage").xmap(WorkshopLaw::new, WorkshopLaw::angerPerStage));
    }

    /** Голоси й вага скрині (TECH_SPEC 6.12, Б9). Вага в фунтах. */
    public record Ballot(int oldVotersPerSide, int emptyChest, double paper, double parchment) {
        private static final Codec<Double> WEIGHT = Codec.doubleRange(0, Double.MAX_VALUE);

        public static final Codec<Ballot> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.NON_NEGATIVE.fieldOf("old_voters_per_side").forGetter(Ballot::oldVotersPerSide),
                ContentCodecs.NON_NEGATIVE.fieldOf("empty_chest").forGetter(Ballot::emptyChest),
                WEIGHT.fieldOf("paper").forGetter(Ballot::paper),
                WEIGHT.fieldOf("parchment").forGetter(Ballot::parchment)
        ).apply(i, Ballot::new)));
    }

    /** Пороги кінцівок (TECH_SPEC 6.13). */
    public record Endings(int respect, int trust, int donkeyMeetings) {
        public static final Codec<Endings> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.NON_NEGATIVE.fieldOf("respect").forGetter(Endings::respect),
                ContentCodecs.NON_NEGATIVE.fieldOf("trust").forGetter(Endings::trust),
                ContentCodecs.NON_NEGATIVE.fieldOf("donkey_meetings").forGetter(Endings::donkeyMeetings)
        ).apply(i, Endings::new)));
    }

    /** Завдання (TECH_SPEC 4.3): на скільки блоків треба підійти до якоря для цілей reach і carry. */
    public record Quests(double reachRadius) {
        public static final Codec<Quests> CODEC = ContentCodecs.object(
                Codec.doubleRange(0, Double.MAX_VALUE).fieldOf("reach_radius").xmap(Quests::new, Quests::reachRadius));
    }

    /** Сюжетна ніч (Б15): на скільки стадій за ніч виростають рослини на дозволених ділянках. */
    public record Night(int cropStages) {
        public static final Codec<Night> CODEC = ContentCodecs.object(
                ContentCodecs.NON_NEGATIVE.fieldOf("crop_stages").xmap(Night::new, Night::cropStages));
    }

    /**
     * Розділ 1 (TECH_SPEC 3.4, 3.5, Б1, Б3): у який день і через скільки хвилин гри приходять лицарі, як близько
     * до поста зупиняє патруль, коли сусід підганяє спати, скільки предметів сховати в чоботі й за скільки днів страта.
     */
    public record ChapterOne(int knightsDay, int knightsAfterMinutes, int postRadius, int sleepHintMinutes, int bootItems,
                             int executionInDays) {
        public static final Codec<ChapterOne> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
                ContentCodecs.POSITIVE.fieldOf("knights_day").forGetter(ChapterOne::knightsDay),
                ContentCodecs.POSITIVE.fieldOf("knights_after_minutes").forGetter(ChapterOne::knightsAfterMinutes),
                ContentCodecs.POSITIVE.fieldOf("post_radius").forGetter(ChapterOne::postRadius),
                ContentCodecs.POSITIVE.fieldOf("sleep_hint_minutes").forGetter(ChapterOne::sleepHintMinutes),
                ContentCodecs.NON_NEGATIVE.fieldOf("boot_items").forGetter(ChapterOne::bootItems),
                ContentCodecs.POSITIVE.fieldOf("execution_in_days").forGetter(ChapterOne::executionInDays)
        ).apply(i, ChapterOne::new)));
    }

    public static final Codec<Balance> CODEC = ContentCodecs.object(RecordCodecBuilder.mapCodec(i -> i.group(
            Start.CODEC.fieldOf("start").forGetter(Balance::start),
            AddressLaw.CODEC.fieldOf("address").forGetter(Balance::address),
            Hanna.CODEC.fieldOf("hanna").forGetter(Balance::hanna),
            Verdicts.CODEC.fieldOf("verdicts").forGetter(Balance::verdicts),
            Market.CODEC.fieldOf("trade").forGetter(Balance::trade),
            WorkshopLaw.CODEC.fieldOf("workshop").forGetter(Balance::workshop),
            Ballot.CODEC.fieldOf("election").forGetter(Balance::election),
            Endings.CODEC.fieldOf("ending").forGetter(Balance::ending),
            Quests.CODEC.fieldOf("quests").forGetter(Balance::quests),
            Night.CODEC.fieldOf("night").forGetter(Balance::night),
            ChapterOne.CODEC.fieldOf("chapter_one").forGetter(Balance::chapterOne)
    ).apply(i, Balance::new)));
}
