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
