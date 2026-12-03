# VoidRift — быстрый тест типов разломов

Перед тестами собери плагин:

```bash
mvn clean -DskipTests package
```

---

## Общая схема

1. Создать разлом под нужный шаблон:

```text
/riftadmin setup rift <rift-id> <template>
```

2. Создать разлом-событие:

```text
/riftadmin setup event <event-id>
```

3. Создать врата:

```text
/riftadmin setup portal <event-id>
```

4. Проверить и открыть:

```text
/riftadmin validate <event-id>
/riftadmin startnow <event-id>
```

---

## Шаблоны разломов

```text
COMBAT
WAVE_SURVIVAL
BOSS_FIGHT
RESOURCE_RACE
PVP_ARENA
TIMED_CHALLENGE
CAPTURE_POINT
ESCORT
KING_OF_THE_HILL
LOOT_HUNT
BOSS_RUSH
DUNGEON_RUN
EXTRACTION
CUSTOM
```

---

## WAVE_SURVIVAL

Разлом:

```text
/riftadmin setup rift wave_gate WAVE_SURVIVAL
```

Событие:

```text
type: WAVE_SURVIVAL
objective: CLEAR_WAVES
```

Проверить:

- мобы спавнятся пачками;
- после зачистки всех живых мобов засчитывается волна;
- пустая волна без реально заспавненных мобов не засчитывается;
- `wave: 0` у моба означает “доступен на любой волне”;
- `wave: 3` означает “доступен только на третьей волне”;
- после нужного количества волн разлом закрывается.

---

## BOSS_FIGHT

Разлом:

```text
/riftadmin setup rift boss_gate BOSS_FIGHT
```

Важно: в мастере добавить моба с `boss: yes`.

Событие:

```text
type: BOSS_FIGHT
objective: KILL_BOSS
```

Проверить:

- босс появляется при старте;
- миньоны появляются отдельно от босса;
- убийство миньона не закрывает разлом;
- убийство босса выполняет цель;
- сундук босса появляется, если включён в `arenas.yml`.

---

## BOSS_RUSH

Разлом:

```text
/riftadmin setup rift rush_gate BOSS_RUSH
```

Важно: добавить несколько boss-мобов. Каждый boss-моб должен иметь свои точки спавна.

Если у boss-моба одна точка — он будет статичным. Если точек несколько — плагин выберет одну случайно.

Событие:

```text
type: BOSS_RUSH
objective: KILL_BOSS amount: 3
```

Проверить:

- сначала появляется первый босс;
- после убийства первого появляется следующий босс;
- обычные мобы/миньоны не засчитываются как боссы;
- после убийства последнего босса цель выполняется;
- сундук босса появляется после каждого убитого босса, если включён.

---

## RESOURCE_RACE

Разлом:

```text
/riftadmin setup rift mine_gate RESOURCE_RACE
```

Событие:

```text
type: RESOURCE_RACE
objective: SCORE_POINTS
```

Очки в `events.yml`:

```yaml
resource-race:
  default-block-score: 1
  default-item-score: 0
  blocks:
    DIAMOND_ORE: 12
    EMERALD_ORE: 14
  items:
    DIAMOND: 12
    EMERALD: 14
```

Проверить:

- добыча блоков даёт очки;
- сбор предметов даёт очки, если предмет настроен;
- побеждает игрок/команда с нужным количеством очков или топ по score.

---

## PVP_ARENA

Разлом:

```text
/riftadmin setup rift pvp_gate PVP_ARENA
```

Событие:

```text
type: PVP_ARENA
objective: SCORE_POINTS
```

Очки:

```yaml
pvp:
  kill-score: 1
  death-penalty: 0
```

Проверить:

- PvP включается только внутри разлома/участников;
- убийство игрока даёт очки;
- смерть применяет штраф, если он настроен;
- мобы не обязательны для этого типа.

---

## TIMED_CHALLENGE

Разлом:

```text
/riftadmin setup rift timer_gate TIMED_CHALLENGE
```

Событие:

```text
type: TIMED_CHALLENGE
finish-mode: TIMER
```

Проверить:

- разлом живёт ровно `duration-seconds`;
- цель может быть “выжить”, “набрать очки”, “убить мобов” или кастомная;
- после таймера игроки получают награды по выбранному `winner-mode`.

---

## CAPTURE_POINT

Разлом:

```text
/riftadmin setup rift point_gate CAPTURE_POINT
```

Событие:

```text
type: CAPTURE_POINT
objective: SCORE_POINTS
```

Настройки:

```yaml
control:
  score-per-second: 1
  max-scoring-players: 3
  contested-stops-scoring: false
```

Точки удержания:

```text
/riftadmin rift point_gate control list
/riftadmin rift point_gate control clear
/riftadmin rift point_gate control add main 5
```

Проверить:

- если точек нет, используется вся область разлома;
- если точки есть, очки капают только внутри радиуса;
- точка видна кольцом партиклов;
- можно делать PvE-режим с мобами или PvP-режим без мобов.

---

## KING_OF_THE_HILL

Похоже на `CAPTURE_POINT`, но дефолтно:

```yaml
control:
  score-per-second: 1
  max-scoring-players: 1
  contested-stops-scoring: true
```

Для KOTH лучше поставить одну точку:

```text
/riftadmin rift koth_gate control clear
/riftadmin rift koth_gate control add hill 6
```

Проверить:

- один игрок на точке получает очки;
- если два игрока стоят на точке и `contested-stops-scoring: true`, очки не капают;
- когда один игрок выходит с точки, оставшийся снова получает очки.

---

## LOOT_HUNT

Разлом:

```text
/riftadmin setup rift loot_gate LOOT_HUNT
```

Событие:

```text
type: LOOT_HUNT
objective: COLLECT_FROM_CHEST
```

Проверить:

- сундуки появляются/заполняются;
- прогресс засчитывается только от активных сундуков VoidRift;
- предметы из обычных сундуков/инвентарей не закрывают цель;
- разлом закрывается после нужного количества взятых предметов.

---

## EXTRACTION

Разлом:

```text
/riftadmin setup rift extract_gate EXTRACTION
```

Событие:

```text
type: EXTRACTION
objectives:
  - COLLECT_ITEM artifact
  - USE_PORTAL exit
complete-on: ALL
```

Артефакт создаётся VoidRift и кладётся в один случайный сундук события. Обычный `NETHER_STAR` без внутренней метки события не засчитывается.

Настройка артефакта:

```yaml
extraction:
  artifact:
    material: NETHER_STAR
    name: "&d✦ Реликт Бездны"
    target: artifact
```

Проверить:

- игрок берёт артефакт;
- выходит через портал `exit`;
- разлом завершается.
- если включено `exit-opens-on-complete`, выход должен появиться только после взятия артефакта.

---

## DUNGEON_RUN

Разлом:

```text
/riftadmin setup rift dungeon_gate DUNGEON_RUN
```

Мастер события создаёт `quest-chain`. Базовый вариант:

1. зачистить мобов;
2. убить босса.

Дальше цепочку можно расширять вручную в `events.yml`.

---

## ESCORT

Базовый рабочий режим — довести игрока/объект до выходных врат `exit`.

Разлом:

```text
/riftadmin setup rift escort_gate ESCORT
```

Событие:

```text
type: ESCORT
objective: USE_PORTAL exit
```

Проверить:

- входные врата телепортируют игрока в разлом;
- выходные врата `exit` обязательны;
- использование `exit` закрывает цель;
- с `exit-opens-on-complete: true` выход появится только после выполнения дополнительной цели, если она есть;
- если нужен NPC/route manager, в мастере события можно выбрать `custom escort_complete`.

---

## CUSTOM

Используй, если нужно событие, которое закрывается внешним условием:

```yaml
objectives:
  - type: CUSTOM
    target: my_custom_objective
```

Проверить:

- событие стартует;
- внешний код/админ-логика отправляет прогресс;
- цель засчитывается;
- награды выдаются.
