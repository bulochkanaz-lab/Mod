# Журнал рішень — Вільна грамота

## 2026-12-20 — М0: Каркас
- Створено базову структуру проєкту за TECH_SPEC 2.5
- Використано MDK-1.21.1-ModDevGradle
- Мод збирається і запускається з порожньою логікою

## 2026-12-20 — М1: Стан, правила, StoryService, команди /vg
Гілка `module/M1`. Виконавець: Claude (Opus).

### Що зроблено
- `core/state`: `StoryState` і вкладені записи та enum точно за TECH_SPEC 3.2. Кодеки з назвами полів як у прикладі 3.3, `schema` = 1.
- `core/rules`: `ScaleRules`, `AddressRules`, `HannaRules`, `Verdict`, `Economy`, `EndingResolver`, `ElectionRules`, `WorkshopRules`. Код із прикладів розділу 6 перенесено без змін.
- `core/event`: `StoryEvent` (sealed): `SetScale`, `AddScale`, `SetFlag`, `SetCoins`, `AddCoins`, `ChooseAlley`, `GrantCharter`, `SetAddress`, `AdvanceWorkshop`, `GoTo`, `Reset`.
- `server/story`: `StorySavedData` (Overworld, файл `data/vilna_hramota_story.dat`) і `StoryService`.
- `server/command`: `VgCommand`, тобто команди `/vg state`, `set`, `scale`, `flag`, `coins`, `goto`, `reset` з підказками.
- JUnit 5: 67 тестів. Перевіряють стартові значення, формат 3.3, межі шкал, прописку, терпіння Ганни (дні виселення з 1.4), ціни (таблиця 6.6), вироки, кінцівки, голоси, події, збереження в NBT і правило 2.6.1 про імпорти `core`.
- Перевірено в грі: команди працюють, стан пережив вихід зі світу й повторний вхід, `/vg reset` скидає стан.

### Рішення
1. **Назви, яких немає в TECH_SPEC.** `Scale` (ідентифікатори шкал з 4.2 і 9.4), `StateCodecs` (спільні кодеки), `ScaleRules`, `HannaRules`, `WorkshopRules` (правила з 6.8, 6.10 і сценарію, для яких TECH_SPEC не дав класу), `VgCommand`. Нових пакетів немає.
2. **Числа балансу** лежать у класах правил як константи з позначкою «пізніше винести в balance.json (М2)», як дозволяє завдання М1. `balance.json` поки `{}`.
3. **JUnit.** Блок `unitTest` з README ModDevGradle увімкнено, тож тести бачать класи Minecraft (потрібно для тесту NBT). Запит `junit-jupiter:5.7.1` з README Gradle піднімає до 5.10.2: цю версію фіксує NeoForge через `junit-fml` 4.0.45.
4. **Нечитабельний файл стану не перезаписується.** Лог ERROR, `/vg state` показує попередження, а `/vg reset` свідомо скидає стан. Так помилка читання не зітре прогрес.
5. **Події не перевіряють, чи дія дозволена.** Перевіряє той, хто створює подію, через `core/rules`. Наприклад, `StoryService.setAddress` спершу питає `AddressRules.canMoveTo`.
6. **`ChooseAlley` лише записує вибір.** Довіру й повагу за провулок змінює контент (`add_scale` у М13), щоб не рахувати двічі.
7. **`AdvanceWorkshop` додає 30 гніву барона** за кожен новий етап (сценарій, TECH_SPEC 6.10: 30, 60, 90). Контент не повинен додавати цей гнів удруге.
8. **`GrantCharter` робить героя вільним** (`free = true`): у грамоті написано «Ніхто, вільний».
9. **Адреси.** До грамоти лише `BARRACKS` (3.4, c4.charter). Із грамотою `MONASTERY` завжди (Б5), `FAMILY` за умови `alley = HELPED`, `OWN_HOUSE` за прапорця `house.bought` (owner_flag із 4.1). Терпіння Ганни під час заселення береться з вироку, після виїзду знову `-1`.
10. **`AddCoins` не опускає монети нижче нуля.** Штрафи й податки, що йдуть у борг, рахує `Economy.charge` (6.2).
11. **Команди.** Доступ мають оператор (рівень 2) або гравець у креативі. `/vg set <trust|respect|patience|anger>` (завдання М1) і `/vg scale <id>` (TECH_SPEC 9.4) роблять одне й те саме. `/vg coins N` встановлює кількість, а не додає. `/vg goto` ставить вузол без умов, справжні переходи робитиме машина станів.
12. **Git.** М0 закомічено в `main`, файл правил окремим комітом у `main`, М1 у `module/M1`.

### Змінені файли
- `build.gradle`: JUnit 5, `unitTest`, системна властивість для тесту імпортів.
- `src/main/java/ua/vilnahramota/VilnaHramota.java`: додано лише реєстрацію `VgCommand`.
- `src/main/resources/assets/vilna_hramota/lang/uk_ua.json`: ключі `vg.*`.
- Нові: `core/state/*` (25 файлів), `core/rules/*` (8), `core/event/StoryEvent.java`, `server/story/StorySavedData.java`, `server/story/StoryService.java`, `server/command/VgCommand.java`, `src/test/java/...` (11 класів тестів).

### Що залишилося поза М1
- Ранок і сон: застосування `AddressRules` і `HannaRules` щодня, прогноз, `/vg day next`. Це М8 (`StoryClock`) і М17.
- Читання `balance.json`: М2.
- `StateMigrations`: з першою зміною схеми (3.8).
- Позначка історії, щоб правила діяли лише у світі «Вільної грамоти» (2.7): М11.
- Пакет `StorySnapshot` для клієнта (3.7): разом із HUD.

## 2026-12-20 — М2: Завантаження JSON, умови, ефекти, checkContent
[Claude] 2026-12-20. Гілка `module/M2`. Її створено від `module/M1`, а не від `main`: М2 стоїть на коді М1, а М1 ще чекає перевірки автора.

### Що зроблено
- `core/content`: моделі контенту з кодеками DFU. `Condition` має 13 типів, `Effect` 15 типів (обидва списки з 4.2). Є `Dialogue` (4.2), `Quest` (4.3), `Scene` з 15 видами кроків (4.4), `Balance` (числа з `balance.json`), `ContentSet` (увесь контент), `ContentChecker` (перевірки 4.5 і 9.4) і `ContentCodecs` (спільні кодеки).
- `core/event`: нові події для ефектів, що змінюють стан: `AddDebt`, `AddEvidence`, `StartQuest`, `StartScene`, `ApplyPatch`, `EndPhase`, `RecordFact`, `SetNpc`.
- `server/content/ContentLoader`: слухач `SimpleJsonResourceReloadListener` на теку `story/`, підключений через `AddReloadListenerEvent`. Працює під час запуску світу й після `/reload`.
- `server/story/StoryService`: додано `test(player, condition)` і `applyEffects(player, effects)`. Ефекти стану стають подіями й проходять через `apply`, предмети й звук діють на гравця.
- `balance.json` заповнено. Правила М1 більше не тримають чисел балансу в коді, а читають їх через `Balance.current()`.
- Gradle-завдання `checkContent`. Зламаний контент зупиняє `build`, а список проблем видно в консолі.
- Тести: 46 нових JUnit (разом 113, усі зелені) і 1 GameTest у справжньому сервері (`runGameTestServer`, пройшов).

### Рішення
1. **Контент читається суворо.** Невідоме поле, тип умови, ефекту чи кроку є помилкою, а не мовчазним пропуском. Так видно вигадані назви, від яких застерігає 4.5. Збереження стану, як і в М1, читається м'яко.
2. **Значення enum у контенті пишуться малими літерами:** `"alley": "helped"`, `"phase": "evening"`, `"life": "jailed"`, `"evidence": "ticket"`. Так само записано інші назви в контенті (`trust_zlata`, типи). Файл стану лишається з великими літерами, як у прикладі 3.3.
3. **`id` збігається з назвою файлу:** `dialogues/walk1.donkey.json` → `"id": "walk1.donkey"`. Розбіжність є помилкою. Підтеки не потрібні.
4. **Назви NPC** беремо з назв файлів `npcs/*.json`. Сам формат NPC задасть М4, а поки досить `{}`. **Назви якорів** беремо з ключів `"anchors"` у `zones/*.json` (формат 4.1). Зони й далі читає `ZoneService` із М3, тут потрібні лише назви для перевірки посилань.
5. **Поля, яких немає в прикладах TECH_SPEC.** Їх визначено так, щоб формат був найменшим. Нові поля додаються разом з оновленням цього списку:
   - Умови: `flag {flag}`, `not {condition}`, `all {conditions}`, `any {conditions}`, `scale_min {scale, value}`, `scale_max {scale, value}`, `coins_min {value}`, `has_item {item, count=1}`, `phase {phase}`, `day_min {value}`, `npc_is {npc, life}`, `evidence {evidence}`, `alley {alley}`.
   - Ефекти: `set_flag {flag, value=true}`, `add_scale {scale, value}`, `add_coins {value}`, `add_debt {value}`, `give_item {item, count=1}`, `take_item {item, count=1}`, `add_evidence {evidence}`, `grant_charter {}`, `start_quest {quest}`, `start_scene {scene}`, `apply_patch {patch}`, `end_phase {}`, `record_fact {fact}`, `set_npc {npc, life?, named?, anchor?}`, `play_sound {sound, volume=1, pitch=1}`.
   - Кроки сцени: `spawn {npc, near, distance=0}`, `walk {npc, to, stop_at=0, timeout?, on_timeout?}`, `look {npc, at}`, `say {npc, text}`, `dialogue {id}`, `wait {seconds}`, `fade {to: black|clear, seconds}`, `camera {to, seconds=0}`, `sound {sound, at=player}`, `teleport {target, anchor}`, `branch {if, then, else?}`, `set_flag {flag, value=true}`, `effects {effects}`, `start_scene {scene}`, `stop {}`. Будь-який крок може мати `label` і `safe_point`. Ціль у `near`, `to`, `at` і `camera.to` — це `"player"`, NPC або якір.
   - Діалог: у вузла є `speaker?`, `text?`, `look_at?`, `effects?` і рівно один вихід: `next`, `choices` або `end`. У варіанта є `text`, `if?` (без нього варіант видно завжди), `effects?` і рівно один із `next`/`end`.
   - Завдання: `hint_after_seconds` і `can_decline` обов'язкові, як у прикладі 4.3. Поля цілі залежать від типу: `talk` npc; `reach` anchor; `collect` item, count?; `deliver` item, npc, count?; `carry` item, anchor, count?; `blueprint` blueprint, count?; `inspect` anchor; `defeat` entity, count?; `wait` без полів.
6. **Що роблять умови й ефекти.**
   - `scale_min` і `scale_max` включають межу. Терпіння Ганни поза родиною (-1) не задовольняє жодної межі.
   - `set_flag` з `false` знімає прапорець і не вважається його встановленням.
   - Монет і боргу не стає менше за нуль.
   - `start_quest` не перезапускає завдання, яке вже є.
   - `start_scene` ставить нову сцену з кроку 0. Саме так сцена переходить в іншу (`c1.knights` → `c1.ride`).
   - `end_phase` (3.5) переводить ранок у вечір, а вечір у ніч. Уночі нічого не змінюється: ніч закінчує сон.
   - `record_fact` записує факт один раз, із поточним днем.
   - `set_npc` змінює лише вказані поля.
   - `give_item` працює як ванільний `/give`: що не влізло, падає поруч. `take_item` працює як `/clear` і забирає стільки, скільки є. Тому спершу варто перевірити `has_item`.
   - `play_sound` грає звук біля гравця, категорія `MASTER`.
7. **checkContent — це JUnit-тест `CheckContentTest` плюс завдання Gradle `checkContent`, що запускає тести.** Перевірці потрібні реєстри предметів, сутностей і звуків. У ModDevGradle їх має лише один тестовий запуск, `test`: окреме завдання MDG не налаштовує. Тому `build` і `checkContent` зупиняються на тій самій перевірці, а в консолі видно повний список проблем.
8. **Що перевіряє checkContent.** Усе з 4.5:
   - вихід із вузла й посилання next;
   - невідомі NPC, якорі, прапорці, предмети, сцени;
   - ключі `uk_ua.json`;
   - зміна шкали більша за 40;
   - прапорець, який читається, але ніде не ставиться.

   Також перевіряється досяжність із 9.4: недосяжний вузол чи крок, розмова без шляху до `end`. Окрім цього:
   - невідомі мітки сцени й цикли в `after`;
   - невідомі сутності й звуки, невідомі діалог і завдання;
   - `id` не збігається з назвою файлу або в назві файлу недопустимі символи;
   - NPC має таку саму назву, як якір, або зветься `player`.
9. **Що поки не перевіряється.**
   - Назви креслень (`blueprint`) і змін міста (`apply_patch`): їхніх списків ще немає, вони з'являться з `Blueprints` і `WorldPatches`.
   - Переклади й звуки мода під час гри. Це ресурси клієнта, сервер їх не бачить. Їх перевіряє лише збірка.
   - Переходи машини станів (3.4): їх задає код, а не контент.
10. **Прапорці, які ставить код.** Їх перелічено в `ContentChecker.FLAGS_SET_BY_CODE`, зараз список порожній. Модуль, що ставить прапорець у Java, дописує його туди. `owner_flag` зон не вважається читанням: це формат М3, а `house.bought` поставить М17.
11. **У `balance.json` лише числа, які вже читає код.** Наступні модулі додають свої числа разом із механіками. Деякі числа є будовою сюжету, а не балансом, тож лишаються в коді:
    - межі шкал 0–100;
    - три етапи майстерні;
    - торгівля з розділу 4;
    - пороги очок вироку;
    - половина ціни за борг;
    - шість розділів;
    - межа 40 із 4.5.
12. **`Balance.current()`** ставить завантажувач. Якщо після `/reload` новий `balance.json` зламано, лишається попередній. Стартові шкали теж узято з балансу, тому `Scales.INITIAL` замінено на `Scales.initial()`.
13. **Під час гри зламаний файл пропускається.** Про нього пише лог ERROR `Story content: ...`, а решта контенту працює. Підсумок записує лог INFO `Story content loaded: ...`.
14. **GameTest.** `ContentGameTests` перевіряє завантаження й ефекти на гравці. Структура `structure/test/empty.nbt` побайтово та сама, що в `module/M3` (blob `d2c3512`), тому злиття гілок не дасть конфлікту.
15. **Назви, яких немає в TECH_SPEC:** `ContentCodecs`, `ContentSet`, `ContentChecker`, `Balance`, `ContentLoader`, `ContentGameTests` і записи всередині `Condition`, `Effect` і `Scene`. Нових пакетів немає.
16. **`ПРАВИЛА_ДЛЯ_МОДЕЛЕЙ.md`.** За згодою автора виправлено два пункти: сценарій має пріоритет, крім Б1–Б27; коміт лише на прохання автора. Додано правило підписувати записи `[Claude]` або `[Astra]`.

### Змінені файли
- Нові: `core/content/*` (9 класів), `server/content/ContentLoader.java`, `server/content/ContentGameTests.java`, `data/vilna_hramota/structure/test/empty.nbt`.
- Змінені:
  - `core/event/StoryEvent.java`;
  - `core/rules/*` (числа з `Balance`);
  - `core/state/*` (методи `with...`, `Scales.initial()`, `StateCodecs.lazyField`);
  - `server/story/StoryService.java`;
  - `VilnaHramota.java` (додано лише реєстрацію `ContentLoader`);
  - `data/vilna_hramota/story/balance.json`;
  - `build.gradle` (шляхи для тестів, `testLogging`, завдання `checkContent`);
  - `ПРАВИЛА_ДЛЯ_МОДЕЛЕЙ.md`.
- Тести:
  - нові `core/content/*Test`, `server/content/CheckContentTest`, `SpecExamplesTest`, допоміжні `TestBalance`, `Json`, `ContentFiles`;
  - приклади 4.1–4.4 у `src/test/resources/fixtures`;
  - у тестах М1 баланс ставиться з `balance.json`.

### Що залишилося
- Після злиття з М3 прогнати `checkContent`: тоді якорі з `zones/map.json` теж підуть у перевірку.
- М4 задає формат `npcs/*.json`. М5–М7 користуються моделями `Dialogue`, `Scene`, `Quest` і методами `StoryService.test`/`applyEffects`.
- Перевірки креслень і змін міста додати, коли з'являться їхні списки.

## 2026-12-21 — М5: Діалоги, частина Claude
[Claude] 2026-12-21. М5 робимо вдвох: я першим, далі Astra (що лишилося їй, у `status.md`). Гілка `module/M5` створена від `module/M2`. Обидві не закомічені. Щоб потім закомітити М2 окремо від М5, стан М2 збережено в git як дерево `3ecb498` (лише об'єкт git: ні коміту, ні гілки).

### Що зроблено
- `core/content`: у вузлі діалогу поле `major`. Новий клас `DialogueSession` описує хід розмови без Minecraft: поточний вузол, видимі варіанти, «далі», вибір і ефекти.
- `ContentChecker`: `major` лише у вузлі з варіантами; у вузлі не більше 4 варіантів.
- `network`: пакети `DialogueView` (сервер → клієнт) і `DialogueChoice` (клієнт → сервер) з TECH_SPEC 3.7. Їх реєструє `Packets` через `RegisterPayloadHandlersEvent`.
- `server/story`:
  - `DialogueService` веде розмови гравців: перевіряє пакети (3.7), виконує ефекти через `StoryService`, шле наступний вузол.
  - `DialogueEvent` дає події `Line` і `Closed` для NPC і сцен.
  - `StoryService.context(player)` дає умовам стан історії й речі гравця.
- `client/screen`: вікно розмови `DialogueScreen` за макетом 7.3 і `ClientDialogue` (стан розмови на клієнті, історія, точка для портрета).
- `/vg dialogue <id>`, ключі `dialogue.*` і `vg.dialogue.*` в `uk_ua.json`.
- Тести: 124 JUnit (+11) і 2 GameTest (+1). GameTest проходить розмову через осла з TECH_SPEC 4.2 на справжньому сервері, з неправильними пакетами по дорозі.
- Вікно в живому клієнті я не перевіряв: на екрані автора був відкритий інший застосунок. Сервер і пакети перевірено тестами.

### Рішення
1. **Сервер вирішує, клієнт показує (2.6, правило 6).**
   - `DialogueView` несе: сесію, вузол, мовця, `speakerNamed`, ключ репліки, видимі варіанти (номер у вузлі й ключ тексту), `end`, `major`. Порожній вузол означає «розмову закінчено».
   - `DialogueChoice` несе: сесію, вузол і номер варіанта або `-1` («далі»).
   - Пакет із чужою сесією, не тим вузлом, неіснуючим чи прихованим варіантом ігнорується з записом у лог.
2. **Порядок ефектів.** Спершу ефекти варіанта, потім ефекти вузла, у який він веде. Вікно будується вже після них, тож умови варіантів бачать зміни.
3. **Варіант з `if`, умова якого не виконується, сервер не показує й вибрати не дає.** Якщо сховано всі варіанти, розмова закривається з помилкою в лозі, щоб гравець не застряг.
4. **Розмову не можна пропустити.** Esc відкриває меню паузи, після нього вікно розмови повертається. Саме вікно гру не зупиняє: світ і NPC видно.
5. **Сесія живе в пам'яті сервера.** Вихід із гри, нова розмова чи `DialogueService.stop` закривають її (`DialogueEvent.Closed` з `finished=false`). Після повторного входу розмову знову запускає той, хто її почав, наприклад сцена з `safe_point` (Б25).
6. **Головний вибір:** `"major": true` у вузлі з варіантами дає рамку «Це не можна буде змінити» (7.3). Більше 4 варіантів у вузлі не буває, бо клавіші вибору 1–4 (7.7).
7. **Підпис мовця (5.2, 7.3):** «ЗЛАТА · донька графа» або лише роль «ПРАЧКА», з ключів `npc.<id>.name` і `npc.<id>.role` (як у М4). Чи видно ім'я, вирішує сервер: типово за `NpcState.named`. Повне правило М4 (поле `named` у JSON NPC, прапорець `npc.<id>.named`, діти Ганни) підставляє слухач `DialogueEvent.Line` через `setSpeakerNamed`.
8. **Портрет (7.3)** малює код NPC через `ClientDialogue.setPortrait`. Поки там порожня рамка.
9. **Друк літер:** 2 символи за тік. Пробіл спершу допечатує репліку, потім іде далі. Налаштування швидкості й розміру тексту (7.7) з'являться разом із конфігом клієнта.
10. **Історія (H)** показує лише поточну розмову й живе на клієнті. Відповіді гравця підписані «Ніхто» (5.2).
11. **`/vg dialogue <id>`** — команда розробника, щоб перевіряти розмови, поки їх не запускають сцени (М6).
12. **Коротка розмова на ходу субтитрами (7.3) не входить у М5.** Її дасть крок `say` у сценах (М6).
13. **Назви, яких немає в TECH_SPEC:** `DialogueSession`, `DialogueService`, `DialogueEvent`, `Packets`, `DialogueScreen`, `ClientDialogue`, `DialogueGameTests`. Нових пакетів немає.

### Змінені файли
- Нові:
  - `core/content/DialogueSession.java`;
  - `network/DialogueView.java`, `DialogueChoice.java`, `Packets.java`;
  - `server/story/DialogueService.java`, `DialogueEvent.java`, `DialogueGameTests.java`;
  - `client/screen/DialogueScreen.java`, `ClientDialogue.java`;
  - тести `core/content/DialogueSessionTest.java`, `network/DialoguePacketsTest.java`.
- Змінені:
  - `core/content/Dialogue.java` (`major`), `ContentChecker.java`;
  - `server/story/StoryService.java` (`context`);
  - `server/command/VgCommand.java` (`dialogue`);
  - `VilnaHramota.java` (лише реєстрації `Packets` і `DialogueService`);
  - `lang/uk_ua.json`;
  - `ContentCheckerTest.java`.

## М5 — розмова через Податка в сюжетному світі

[Astra] 2026-12-21. Завершено частину з NPC і контентом за TECH_SPEC 4.2, 5.2, 5.6 та 7.3.

- У `module/M5` уже є М2 (`cf103a3`) і частина діалогів Claude (`a49b060`). З `repo/M4` додано відсутні джерела `server/world`, `server/npc`, `client/render`, файли `story/zones` і `story/npcs`, а також тести карти. У `VilnaHramota.java` додано реєстрації М3 й М4. Це копії файлів для спільної збірки. Git-історію та окремі робочі копії не змінено.
- Файл `story/dialogues/walk1.donkey.json` збігається з прикладом TECH_SPEC. До `assets/vilna_hramota/lang/uk_ua.json` додано ключі карти, NPC і вісім рядків `dlg.walk1.*` зі сценарію. Додаткові пакети у світі не потрібні.
- `NpcDirector` обробляє `DialogueEvent.Line`. Для напису над людиною й для вікна діалогу діє одне правило імені з М4. Вказівка `look_at` зберігається до наступної такої вказівки або до `DialogueEvent.Closed`. Тому Злата продовжує дивитися на Податка під час реплік Гордія. Зберігаються лише ідентифікатори. Якщо одного з NPC немає поблизу, діалог іде далі без примусового створення сутностей.
- `StoryNpcRenderer` підключає до `ClientDialogue.setPortrait` окрему копію моделі людини з тим самим скіном, що й у світі. Модель оновлюється разом із ресурсами. Ванільний рендерер осла не знаходив текстуру за типом `vilna_hramota:podatok`, через це клієнт аварійно закривався біля стайні. Для Податка явно задано ванільну текстуру осла. Під час злиття М4 і М5 залишити ці зміни з М5.
- `server/npc/DialogueNpcGameTests.java` перевіряє діалог із ресурсів мода через `/vg dialogue walk1.donkey` на сірій карті. Охоплено імена з розкладу, відкриття імен родини Ганни, напрям погляду, завершення діалогу й ефекти всіх трьох відповідей.
- У `client/screen/ClientDialogue.java` і `DialogueScreen.java` портрет береться з тієї самої репліки, що й підпис. На виборі `c1` видно Гордія. Для Esc екран звільняється перед `pauseGame(false)`, інакше Minecraft 1.21.1 пропускає виклик. Деталі для спільної перевірки є в `review/M5.md`.
- У новому пласкому світі Minecraft 1.21.1 без `m5_check` пройдено шлях від `/vg greybox` до закриття вікна. Перевірено обидва портрети, повернення з паузи на `a2`, вибір 1 на `c1` та історію на H. Після `a5` довіра Злати дорівнювала 22, прапорець `zlata.knows_kremin` установлено. Тестовий запуск ізольовано в `build/m5-smoke`.
- Наступна точка інтеграції — запуск діалогу зі сцени М6. Поведінку кліку по NPC ще має визначити автор до М7.
