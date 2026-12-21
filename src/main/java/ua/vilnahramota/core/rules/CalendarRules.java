package ua.vilnahramota.core.rules;

import ua.vilnahramota.core.content.ContentSet;
import ua.vilnahramota.core.content.Effect;
import ua.vilnahramota.core.content.Quest;
import ua.vilnahramota.core.content.Scene;
import ua.vilnahramota.core.event.StoryEvent;
import ua.vilnahramota.core.state.Address;
import ua.vilnahramota.core.state.Clock;
import ua.vilnahramota.core.state.Housing;
import ua.vilnahramota.core.state.Phase;
import ua.vilnahramota.core.state.Scale;
import ua.vilnahramota.core.state.Scales;
import ua.vilnahramota.core.state.StoryState;
import ua.vilnahramota.core.state.Trade;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Календар (TECH_SPEC 3.5): сюжетний день із трьох фаз, небо кожної фази й те, що стається вранці.
 *
 * Прогноз перед сном — це рядки того самого розрахунку, що й ранок, тож прогноз не може розійтися з ранком.
 * Пізніші модулі (майстерня, податок на траву, Лінійка, газета) додають свої кроки сюди ж.
 */
public final class CalendarRules {
    /** Тіків у дні Minecraft. Сюжетний день N на небі починається з (N - 1) * DAY_TICKS. */
    public static final long DAY_TICKS = 24000;

    private CalendarRules() {
    }

    // ---- Небо й фази ----

    /** З розділу 2 часом керує сюжет. У розділі 1 календар звичайний: рахується час світу (3.5, 2.7). */
    public static boolean storyTime(int chapter) {
        return chapter >= 2;
    }

    /** Звідки на небі починається фаза (3.5): ранок зі світанку, вечір із полудня, ніч із заходу сонця. */
    public static long skyStart(Phase phase) {
        return switch (phase) {
            case MORNING -> 0;
            case EVENING -> 6000;
            case NIGHT -> 12000;
        };
    }

    /** До якого часу небо йде й там чекає (3.5): ранок до полудня, вечір до заходу сонця, ніч до півночі. */
    public static long skyEnd(Phase phase) {
        return switch (phase) {
            case MORNING -> 6000;
            case EVENING -> 12000;
            case NIGHT -> 18000;
        };
    }

    /**
     * Час неба на наступний тік, коли часом керує сюжет: він іде по тіку до кінця фази й там чекає.
     * Якщо небо поза фазою (новий день, «Зачекати», команда), воно стає на її межу.
     */
    public static long nextSky(Clock clock, long dayTime) {
        long base = (clock.day() - 1L) * DAY_TICKS;
        long start = base + skyStart(clock.phase());
        long end = base + skyEnd(clock.phase());
        if (dayTime < start) return start;
        if (dayTime >= end) return end;
        return dayTime + 1;
    }

    /** Світанок сюжетного дня на небі. */
    public static long dawn(int day) {
        return (day - 1L) * DAY_TICKS;
    }

    /** Номер дня Minecraft за часом неба (від нуля). У розділі 1 кожен новий світанок — новий сюжетний день. */
    public static long skyDay(long dayTime) {
        return Math.floorDiv(dayTime, DAY_TICKS);
    }

    /** Фаза за часом неба в розділі 1: ранок до полудня, вечір до заходу сонця, далі ніч до світанку. */
    public static Phase skyPhase(long dayTime) {
        long time = Math.floorMod(dayTime, DAY_TICKS);
        if (time < skyEnd(Phase.MORNING)) return Phase.MORNING;
        if (time < skyEnd(Phase.EVENING)) return Phase.EVENING;
        return Phase.NIGHT;
    }

    /** «Зачекати» завершує ранок і вечір. Ніч закінчує лише сон (3.5). */
    public static boolean canWait(Phase phase) {
        return phase != Phase.NIGHT;
    }

    // ---- Ранок і прогноз ----

    /**
     * Рядок прогнозу перед сном (3.5): «Терпіння Ганни −8», «До суду лишиться 1 день».
     *
     * @param key    ключ із lang/uk_ua.json
     * @param args   аргументи ключа: числа або ключі назв (наприклад vg.deadline.trial), їх перекладає клієнт
     * @param danger небезпечний рядок: червоний і просить підтвердження
     */
    public record Line(String key, List<String> args, boolean danger) {
        public Line {
            args = List.copyOf(args);
        }

        static Line of(String key, Object... args) {
            return new Line(key, strings(args), false);
        }

        static Line danger(String key, Object... args) {
            return new Line(key, strings(args), true);
        }

        private static List<String> strings(Object... args) {
            List<String> out = new ArrayList<>();
            for (Object arg : args) out.add(String.valueOf(arg));
            return out;
        }
    }

    /** Стан після ночі й що з ним сталося. */
    public record Morning(StoryState state, List<Line> lines) {
        public Morning {
            lines = List.copyOf(lines);
        }

        /** Є рядок, який просить підтвердження. */
        public boolean danger() {
            return lines.stream().anyMatch(Line::danger);
        }
    }

    /**
     * Ніч минула: новий день, ранок і все, що стається щоранку. Це застосовує подія StoryEvent.NewDay,
     * а прогноз перед сном показує рядки.
     *
     * Порядок: день; торгівля; дедлайни; Ганна (виселення); прописка (попередження, штраф, арешт);
     * податок містянина й внесок родині; скільки пішло в борг.
     */
    public static Morning nextMorning(StoryState state) {
        List<Line> lines = new ArrayList<>();
        int day = state.clock().day() + 1;
        StoryState next = state.withClock(new Clock(day, Phase.MORNING, state.clock().deadlines()));
        lines.add(Line.of("vg.forecast.day", day));

        next = next.withTrade(nextTrade(next.trade(), next.progress().chapter()));
        lines.addAll(deadlines(next.clock().deadlines(), day));

        // Терпіння Ганни (6.8): щоранку −8, на нулі вона виселяє героя. Назад родина не приймає (DECISIONS.md).
        if (next.housing().address() == Address.FAMILY && next.scales().patienceHanna() != Scales.NO_PATIENCE) {
            int patience = next.scales().patienceHanna();
            HannaRules.Morning hanna = HannaRules.morning(patience);
            if (hanna.evicted()) {
                next = new StoryEvent.SetAddress(Address.NONE).applyTo(next);
                lines.add(Line.danger("vg.forecast.evicted"));
            } else {
                next = next.withScales(next.scales().with(Scale.PATIENCE_HANNA, hanna.patience()));
                lines.add(Line.of("vg.forecast.hanna", patience - hanna.patience()));
            }
        }

        // Прописка (6.2) діє лише для вільного з грамотою. Ранок виселення — перший ранок без адреси.
        boolean arrested = false;
        Housing housing = next.housing();
        if (housing.charter()) {
            int days = AddressRules.daysWithoutAfterMorning(housing.address(), housing.daysWithout());
            next = next.withHousing(housing.withDaysWithout(days));
            switch (AddressRules.morning(housing.address(), days)) {
                case OK -> {
                }
                case WARNING -> lines.add(Line.of("vg.forecast.address.warning"));
                case FINE -> {
                    int fine = AddressRules.fine();
                    next = next.withPurse(Economy.charge(next.purse(), fine))
                            .withHousing(next.housing().withFines(next.housing().fines() + 1));
                    lines.add(Line.of("vg.forecast.address.fine", fine));
                }
                case ARREST -> {
                    arrested = true;
                    next = new StoryEvent.SetFlag(AddressRules.ARRESTED_FLAG, true).applyTo(next);
                    lines.add(Line.danger("vg.forecast.address.arrest"));
                }
            }
            if (!arrested) {
                int tax = AddressRules.tax();
                next = next.withPurse(Economy.charge(next.purse(), tax));
                lines.add(Line.of("vg.forecast.tax", tax));
                if (next.housing().address() == Address.FAMILY) {
                    int fee = AddressRules.familyFee();
                    next = next.withPurse(Economy.charge(next.purse(), fee));
                    lines.add(Line.of("vg.forecast.family_fee", fee));
                }
            }
        }

        int debt = next.purse().debt() - state.purse().debt();
        if (debt > 0) {
            lines.add(Line.of("vg.forecast.debt", debt));
        }
        return new Morning(next, lines);
    }

    /** Партії рахуються за день (6.6). У розділі 5 ціни падають щодня: перший ранок розділу — день 0. */
    private static Trade nextTrade(Trade trade, int chapter) {
        int priceDay = trade.priceDay();
        if (chapter >= 5) {
            priceDay = priceDay < 0 ? 0 : priceDay + 1;
        }
        return new Trade(Map.of(), priceDay);
    }

    /** «До Дня Терезів лишиться 2 дні» для кожного дедлайну, який ще не минув. */
    private static List<Line> deadlines(Map<String, Integer> deadlines, int day) {
        List<Line> lines = new ArrayList<>();
        deadlines.entrySet().stream()
                .filter(entry -> entry.getValue() >= day)
                .sorted(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .forEach(entry -> {
                    int left = entry.getValue() - day;
                    String name = "vg.deadline." + entry.getKey();
                    lines.add(left == 0
                            ? Line.of("vg.forecast.deadline.today", name)
                            : Line.of("vg.forecast.deadline." + pluralForm(left), name, left));
                });
        return lines;
    }

    /** Українська форма числівника для ключів *.one, *.few, *.many: 1 день, 2 дні, 5 днів, 11 днів, 21 день. */
    public static String pluralForm(int number) {
        int n = Math.abs(number);
        if (n % 100 >= 11 && n % 100 <= 14) return "many";
        if (n % 10 == 1) return "one";
        if (n % 10 >= 2 && n % 10 <= 4) return "few";
        return "many";
    }

    // ---- Дії на пів дня ----

    /**
     * Чи забирає дія пів дня (3.5): пісочний годинник має бути видно ще до початку.
     * Так буває, коли серед ефектів є end_phase або його має завдання чи сцена, які ці ефекти запускають.
     */
    public static boolean halfDay(List<Effect> effects, ContentSet content) {
        for (Effect effect : effects) {
            if (effect instanceof Effect.EndPhase) {
                return true;
            }
            if (effect instanceof Effect.StartQuest start) {
                Quest quest = content.quests().get(start.quest());
                if (quest != null && halfDay(quest)) return true;
            }
            if (effect instanceof Effect.StartScene start) {
                Scene scene = content.scenes().get(start.scene());
                if (scene != null && halfDay(scene)) return true;
            }
        }
        return false;
    }

    /** Завершення завдання забирає пів дня: end_phase серед on_complete. */
    public static boolean halfDay(Quest quest) {
        return quest.onComplete().stream().anyMatch(Effect.EndPhase.class::isInstance);
    }

    /** Сцена має крок effects з end_phase. */
    public static boolean halfDay(Scene scene) {
        return scene.steps().stream()
                .map(Scene.Step::action)
                .filter(Scene.RunEffects.class::isInstance)
                .map(Scene.RunEffects.class::cast)
                .anyMatch(run -> run.effects().stream().anyMatch(Effect.EndPhase.class::isInstance));
    }

    /** Лише для тестів і команд: усі ключі, які можуть з'явитися в рядках прогнозу. */
    public static final Set<String> KEYS = Set.of(
            "vg.forecast.day", "vg.forecast.hanna", "vg.forecast.evicted",
            "vg.forecast.address.warning", "vg.forecast.address.fine", "vg.forecast.address.arrest",
            "vg.forecast.tax", "vg.forecast.family_fee", "vg.forecast.debt",
            "vg.forecast.deadline.today", "vg.forecast.deadline.one", "vg.forecast.deadline.few", "vg.forecast.deadline.many");

    /** Порядок рядків для показу: спершу небезпечні. */
    public static final Comparator<Line> DANGER_FIRST = Comparator.comparing(line -> !line.danger());
}
