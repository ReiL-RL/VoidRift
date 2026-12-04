package me.reil.voidrift.draft;

import me.reil.voidrift.config.*;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;

import java.util.*;

/** A portable plan contains rules and symbolic points, never runnable world coordinates. */
public final class DraftSpec {
    public final String id;
    public final Map<String, Object> event;
    public final List<Map<String, Object>> mobs;
    public final List<Map<String, Object>> loot = new ArrayList<>();
    public final LinkedHashMap<String, String> points = new LinkedHashMap<>();
    public final boolean global;
    public final boolean spatial;
    public final Map<String, Object> boss;
    public final Map<String, Object> chests;
    public final Map<String, Object> chestTypes;
    public final Map<String, Object> arenaSettings;
    public final Map<String, Object> arenaOptions;
    public static final Map<String, String> ARENA_FIELDS;

    static {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("max-mobs", "max-mobs");
        fields.put("scale", "scale-mobs-per-player");
        fields.put("interval", "spawning.interval-seconds");
        fields.put("initial-min", "spawning.initial-min");
        fields.put("initial-max", "spawning.initial-max");
        fields.put("cycle-min", "spawning.per-cycle-min");
        fields.put("cycle-max", "spawning.per-cycle-max");
        fields.put("boss-count", "spawning.boss-fight.boss-count");
        fields.put("boss-on-start", "spawning.boss-fight.spawn-boss-on-start");
        fields.put("minions-initial-min", "spawning.boss-fight.initial-minions-min");
        fields.put("minions-initial-max", "spawning.boss-fight.initial-minions-max");
        fields.put("minions-cycle-min", "spawning.boss-fight.minions-per-cycle-min");
        fields.put("minions-cycle-max", "spawning.boss-fight.minions-per-cycle-max");
        ARENA_FIELDS = Collections.unmodifiableMap(fields);
    }

    public DraftSpec(Map<?, ?> source) {
        id = String.valueOf(source.get("id"));
        arenaOptions = ArenaOptions.read(source.get("arena-options"));
        if (source.containsKey("arena-settings") && !(source.get("arena-settings") instanceof Map))
            fail("arena-settings должен быть списком настроек");
        arenaSettings =
                source.get("arena-settings") instanceof Map
                        ? map((Map<?, ?>) source.get("arena-settings"))
                        : new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : arenaSettings.entrySet()) {
            if (!ARENA_FIELDS.containsKey(entry.getKey()))
                fail("Неизвестная настройка спавна: " + entry.getKey());
            if (entry.getKey().equals("boss-on-start")) {
                if (!(entry.getValue() instanceof Boolean)) fail("boss-on-start: true/false");
            } else
                entry.setValue(
                        integer(
                                entry.getValue(),
                                entry.getKey().equals("interval") ? 1 : 0,
                                entry.getKey().equals("interval") ? 3600 : 10000,
                                "Настройка спавна " + entry.getKey()));
        }
        for (String[] pair :
                new String[][] {
                    {"initial-min", "initial-max"},
                    {"cycle-min", "cycle-max"},
                    {"minions-initial-min", "minions-initial-max"},
                    {"minions-cycle-min", "minions-cycle-max"}
                }) {
            if (arenaSettings.containsKey(pair[0]) != arenaSettings.containsKey(pair[1]))
                fail("Укажи минимум и максимум спавна вместе: " + pair[0] + " / " + pair[1]);
            if (arenaSettings.containsKey(pair[0])
                    && (Integer) arenaSettings.get(pair[0]) > (Integer) arenaSettings.get(pair[1]))
                fail("Минимум спавна не может быть больше максимума: " + pair[0]);
        }
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}"))
            fail("id: 1–48 строчных латинских букв, цифр, _ или -");
        if (!(source.get("event") instanceof Map)) fail(id + ": отсутствует event");
        event = map((Map<?, ?>) source.get("event"));
        global = "GLOBAL".equalsIgnoreCase(String.valueOf(event.get("scope")));
        spatial = !global && !"ISLAND_WAR".equals(String.valueOf(event.get("type")));
        boss =
                source.get("boss") instanceof Map
                        ? map((Map<?, ?>) source.get("boss"))
                        : new LinkedHashMap<>();
        chests =
                source.get("chests") instanceof Map
                        ? map((Map<?, ?>) source.get("chests"))
                        : new LinkedHashMap<>();
        me.reil.voidrift.loot.ChestCatalog catalog =
                new me.reil.voidrift.loot.ChestCatalog(source.get("chest-types"));
        chestTypes = catalog.toMap();
        Map<String, me.reil.voidrift.puzzle.PuzzleSpec> puzzles =
                me.reil.voidrift.puzzle.PuzzleSpec.readAll(event.get("puzzles"));
        Object stagesForPuzzles = event.get("quest-chain");
        if (stagesForPuzzles instanceof List)
            for (Object rawStage : (List<?>) stagesForPuzzles)
                if (rawStage instanceof Map
                        && ((Map<?, ?>) rawStage).get("objectives") instanceof List)
                    for (Object rawGoal : (List<?>) ((Map<?, ?>) rawStage).get("objectives"))
                        if (rawGoal instanceof Map) {
                            Object target = ((Map<?, ?>) rawGoal).get("target");
                            if (target instanceof String
                                    && ((String) target).startsWith("answer:")
                                    && !puzzles.containsKey(((String) target).substring(7)))
                                fail("Не настроена головоломка: " + target);
                        }

        if (!Arrays.asList("ORIGIN", "SPAWN")
                .contains(String.valueOf(event.getOrDefault("return-mode", "ORIGIN"))))
            fail("return-mode: ORIGIN / SPAWN");
        Map<String, String> rewardPoints = new LinkedHashMap<>();
        Object graph = event.get("graph");
        if (graph instanceof Map && ((Map<?, ?>) graph).get("nodes") instanceof List)
            for (Object value : (List<?>) ((Map<?, ?>) graph).get("nodes"))
                if (value instanceof Map && "REWARD".equals(((Map<?, ?>) value).get("type"))) {
                    me.reil.voidrift.graph.StepReward reward =
                            new me.reil.voidrift.graph.StepReward(
                                    ((Map<?, ?>) value).get("reward"));
                    catalog.validatePool(reward.types);
                    if (!reward.delivery.equals("NONE")
                            && !reward.delivery.equals("INVENTORY")
                            && reward.locationMode.equals("POINT"))
                        rewardPoints.put(
                                "reward_" + ((Map<?, ?>) value).get("id"),
                                "Место награды шага: " + ((Map<?, ?>) value).get("id"));
                    if (global
                            && reward.locationMode.equals("RANDOM")
                            && Arrays.asList("CHEST", "DROP").contains(reward.delivery))
                        fail("Для случайного места награды нужна арена");
                }
        catalog.validatePool(chests.get("types"));
        catalog.validatePool(boss.get("types"));
        catalog.validatePlacements(chests.get("placements"));
        validateDelivery(boss, true);
        validateDelivery(chests, false);
        mobs = new ArrayList<>();
        Object rawMobs = source.get("mobs");
        if (rawMobs != null && !(rawMobs instanceof List)) fail(id + ": mobs должен быть списком");
        Set<String> seen = new HashSet<>();
        if (rawMobs != null)
            for (Object raw : (List<?>) rawMobs) {
                if (!(raw instanceof Map)) fail("mobs: ожидается описание моба");
                Map<String, Object> mob = map((Map<?, ?>) raw);
                String provider =
                        String.valueOf(mob.getOrDefault("provider", "VANILLA"))
                                .toUpperCase(Locale.ROOT);
                if (!Arrays.asList("VANILLA", "ELITEMOBS", "MYTHICMOBS").contains(provider))
                    fail("mob.provider: VANILLA / ELITEMOBS / MYTHICMOBS");
                String entity = String.valueOf(mob.get("id"));
                if (mob.containsKey("elite-level")) {
                    if (!provider.equals("ELITEMOBS")) fail("elite-level is only for EliteMobs");
                    mob.put(
                            "elite-level",
                            integer(mob.get("elite-level"), 1, 1000, "Уровень EliteMobs"));
                }
                if (provider.equals("VANILLA") || mob.containsKey("elite-level")) {
                    entity = entity.toUpperCase(Locale.ROOT);
                    EntityType type;
                    try {
                        type = EntityType.valueOf(entity);
                    } catch (IllegalArgumentException ex) {
                        throw new IllegalArgumentException("Unknown vanilla mob: " + entity);
                    }
                    if (!type.isAlive() || !type.isSpawnable()) fail("Mob cannot spawn: " + entity);
                } else if (!entity.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,95}"))
                    fail("Custom mob ID: letters, digits, _, -, .");
                SpawnGroups.validate(mob);
                if (!seen.add(SpawnGroups.key(mob).toLowerCase(Locale.ROOT)))
                    fail("Повторяется ID группы спавна: " + SpawnGroups.key(mob));
                String model = String.valueOf(mob.getOrDefault("model-id", ""));
                if (!model.isEmpty()
                        && (!provider.equals("VANILLA") || !model.matches("[A-Za-z0-9_-]{1,96}")))
                    fail(
                            "FMM model-id is for vanilla mobs; EliteMobs models belong in the boss"
                                    + " config");
                mob.put("provider", provider);
                if (mob.containsKey("boss") && !(mob.get("boss") instanceof Boolean))
                    fail("mob.boss: true/false");
                mob.put("wave", integer(mob.getOrDefault("wave", 0), 0, 10000, "Волна моба"));
                mob.put("weight", integer(mob.getOrDefault("weight", 1), 0, 10000, "Вес моба"));
                if (mob.containsKey("name")
                        && (!(mob.get("name") instanceof String)
                                || ((String) mob.get("name")).length() > 1024))
                    fail("Имя моба: до 1024 символов");
                mob.put("id", entity);
                mobs.add(mob);
            }
        if (graph instanceof Map && ((Map<?, ?>) graph).get("nodes") instanceof List)
            for (Object value : (List<?>) ((Map<?, ?>) graph).get("nodes")) {
                if (!(value instanceof Map)
                        || !"SPAWN_MOBS".equals(((Map<?, ?>) value).get("type"))) continue;
                Map<?, ?> node = (Map<?, ?>) value;
                if (!spatial) fail("Появление мобов требует отдельной локации");
                String group = String.valueOf(node.get("mob-group"));
                if (mobs.stream().noneMatch(mob -> SpawnGroups.key(mob).equals(group)))
                    fail("Группа появления не найдена: " + group);
            }
        if (mobs.size() > 32) fail("Не больше 32 типов мобов в одном черновике");
        Map<String, Object> mechanics =
                event.get("mechanics") instanceof Map
                        ? map((Map<?, ?>) event.get("mechanics"))
                        : new LinkedHashMap<>();
        if (!event.containsKey("mechanics")
                && "CUSTOM".equals(event.get("type"))
                && !mobs.isEmpty()) {
            mechanics.put("mob-spawning", "DUNGEON_RUN");
            event.put("mechanics", mechanics);
        }
        String spawnType = String.valueOf(mechanics.getOrDefault("mob-spawning", "INHERIT"));
        if (spawnType.equals("INHERIT")) spawnType = String.valueOf(event.get("type"));
        if (!global
                && !mobs.isEmpty()
                && !Arrays.asList("WAVE_SURVIVAL", "BOSS_FIGHT", "BOSS_RUSH", "DUNGEON_RUN")
                        .contains(spawnType))
            fail("Choose a spawning module for the configured mobs");
        if (Arrays.asList("WAVE_SURVIVAL", "BOSS_FIGHT", "BOSS_RUSH").contains(spawnType)
                && mobs.isEmpty()) fail("This spawning module requires mobs");
        boolean control =
                mechanics.containsKey("control")
                        ? Boolean.TRUE.equals(mechanics.get("control"))
                        : Arrays.asList("CAPTURE_POINT", "KING_OF_THE_HILL")
                                .contains(String.valueOf(event.get("type")));
        Object rawLoot = source.get("loot");
        if (rawLoot != null && !(rawLoot instanceof List)) fail("loot должен быть списком");
        if (rawLoot != null)
            for (Object entry : (List<?>) rawLoot) {
                if (!(entry instanceof Map)) fail("Неверная запись добычи");
                Map<String, Object> item = map((Map<?, ?>) entry);
                String material = String.valueOf(item.get("material"));
                try {
                    org.bukkit.Material.valueOf(material);
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("Неизвестный предмет: " + material);
                }
                int amount = integer(item.getOrDefault("amount", 1), 1, 64, "Количество добычи"),
                        weight = integer(item.getOrDefault("weight", 1), 0, 10000, "Вес добычи");
                if (amount < 1 || amount > 64 || weight < 0 || weight > 10000)
                    fail("Добыча: количество 1–64, вес 0–10000");
                item.put("amount", amount);
                item.put("weight", weight);
                if (item.containsKey("chance"))
                    me.reil.voidrift.loot.ChestProfile.number(
                            item.get("chance"), 0, 100, "Шанс предмета, %");
                if (item.containsKey("book")) {
                    me.reil.voidrift.loot.HintBook book =
                            new me.reil.voidrift.loot.HintBook(item.get("book"));
                    new me.reil.voidrift.loot.LootEntry(
                            org.bukkit.Material.valueOf(material), amount, 1, weight, "", book);
                }
                loot.add(item);
            }
        if (spatial) {
            points.put("arena_min", "Нижний угол границ арены");
            points.put("arena_max", "Верхний противоположный угол границ арены");
            points.put("entry", "Входной портал (может находиться вне арены)");
            points.put("arrival", "Место появления игрока внутри арены");
            if (!Boolean.FALSE.equals(event.get("exit-required")))
                points.put("exit", "Выходной портал внутри арены");
            for (Map<String, Object> mob : mobs)
                points.put(
                        "mob_" + SpawnGroups.key(mob),
                        (Boolean.TRUE.equals(mob.get("boss")) ? "Босс: " : "Мобы: ")
                                + SpawnGroups.label(mob)
                                + " — точка 1 из "
                                + SpawnGroups.points(mob));
            String type = String.valueOf(event.get("type"));
            if (control) points.put("control", "Центр точки удержания");
            if (type.equals("LOOT_HUNT") || type.equals("EXTRACTION"))
                points.put("loot", "Место сундука с добычей");
            if (type.equals("WAVE_SURVIVAL") && mobs.isEmpty())
                fail("Для волн добавь хотя бы одного моба");
        } else if (!mobs.isEmpty()) fail("Для GLOBAL не настраиваются спавны мобов");
        for (Map<String, Object> goal : goals(event)) {
            String type = String.valueOf(goal.get("type"));
            if (Arrays.asList("KILL_BOSS", "LAST_HIT_BOSS", "SPEED_KILL").contains(type)
                    && Arrays.asList("BOSS_FIGHT", "BOSS_RUSH").contains(spawnType)
                    && Boolean.FALSE.equals(arenaSettings.get("boss-on-start")))
                fail(
                        "Шаг 3 → включи автопоявление босса. Для босса на отдельном этапе выбери"
                                + " способ «Мобы и боссы по этапам».");
            if (Arrays.asList("CLEAR_WAVES", "REACH_WAVE").contains(type)
                    && !spawnType.equals("WAVE_SURVIVAL"))
                fail("Wave goals require mechanics.mob-spawning: WAVE_SURVIVAL");
            if (type.equals("KILL_ELITE")
                    && mobs.stream().noneMatch(m -> "ELITEMOBS".equals(m.get("provider"))))
                fail("KILL_ELITE requires an EliteMobs spawn");
            if (type.equals("REVIVE_PLAYER")
                    && (!(event.get("integrations") instanceof Map)
                            || !Boolean.TRUE.equals(
                                    ((Map<?, ?>) event.get("integrations")).get("revive"))))
                fail("REVIVE_PLAYER requires an external onRevive integration");
            if (type.equals("SCORE_TOP") && !"TIMER".equals(event.get("finish-mode")))
                fail("SCORE_TOP requires finish-mode: TIMER");
            if (type.equals("USE_PORTAL")
                    && "exit".equalsIgnoreCase(String.valueOf(goal.get("target")))
                    && Boolean.FALSE.equals(event.get("exit-required")))
                fail("Exit portal goal requires exit-required: true");
            String target = String.valueOf(goal.get("target"));
            if (!global && type.equals("COLLECT_FROM_CHEST"))
                points.put("loot", "Место сундука с добычей");
            if (type.equals("REACH_LOCATION") && target.startsWith("@")) {
                String name = target.substring(1);
                if (!name.matches("[a-z0-9_-]{1,32}"))
                    fail("Имя точки после @: латиница, цифры, _ или -");
                points.put("goal_" + name, "Дойти до точки: " + name);
            }
            if (global
                    && Arrays.asList(
                                    "KILL_BOSS",
                                    "KILL_ELITE",
                                    "LAST_HIT_BOSS",
                                    "SPEED_KILL",
                                    "USE_PORTAL",
                                    "ENTER_ZONE",
                                    "CLEAR_WAVES",
                                    "REACH_WAVE",
                                    "ALL_MOBS_DEAD",
                                    "COLLECT_FROM_CHEST",
                                    "COLLECT_FROM_MOB")
                            .contains(type))
                fail("Цель " + type + " требует арены; выбери обычную игровую цель");
            if (!global
                    && Arrays.asList(
                                    "KILL_MOBS",
                                    "KILL_BOSS",
                                    "KILL_ELITE",
                                    "LAST_HIT_BOSS",
                                    "SPEED_KILL",
                                    "KILL_STREAK")
                            .contains(type)
                    && mobs.isEmpty()) fail("Добавь мобов для боевой цели");
            if (!global
                    && Arrays.asList("KILL_BOSS", "LAST_HIT_BOSS", "SPEED_KILL").contains(type)
                    && mobs.stream().noneMatch(m -> Boolean.TRUE.equals(m.get("boss"))))
                fail("Добавь хотя бы одного моба с boss: true");
        }
        if (Boolean.FALSE.equals(chests.get("enabled"))) {
            boolean hasLootGoal =
                    goals(event).stream()
                            .anyMatch(goal -> "COLLECT_FROM_CHEST".equals(goal.get("type")));
            boolean stepChest =
                    graph instanceof Map
                            && !Boolean.FALSE.equals(((Map<?, ?>) graph).get("enabled"))
                            && ((Map<?, ?>) graph).get("nodes") instanceof List
                            && ((List<?>) ((Map<?, ?>) graph).get("nodes"))
                                    .stream()
                                            .anyMatch(
                                                    value ->
                                                            value instanceof Map
                                                                    && "REWARD"
                                                                            .equals(
                                                                                    ((Map<?, ?>)
                                                                                                    value)
                                                                                            .get(
                                                                                                    "type"))
                                                                    && ((Map<?, ?>) value)
                                                                                    .get("reward")
                                                                            instanceof Map
                                                                    && "CHEST"
                                                                            .equals(
                                                                                    ((Map<?, ?>)
                                                                                                    ((Map<
                                                                                                                            ?,
                                                                                                                            ?>)
                                                                                                                    value)
                                                                                                            .get(
                                                                                                                    "reward"))
                                                                                            .get(
                                                                                                    "delivery")));
            if (hasLootGoal && !stepChest)
                fail("Для цели добычи нужен сундук на арене или сундук шага сценария");
            if (stepChest) points.remove("loot");
        }
        if (!global && Boolean.TRUE.equals(chests.get("enabled"))) {
            if (!"DYNAMIC".equals(chests.get("mode"))) {
                Object rawPlacements = chests.get("placements");
                if (rawPlacements instanceof List && !((List<?>) rawPlacements).isEmpty()) {
                    points.remove("loot");
                    for (Object placement : (List<?>) rawPlacements)
                        points.put(
                                "loot_" + ((Map<?, ?>) placement).get("id"),
                                "Сундук: " + ((Map<?, ?>) placement).get("id"));
                } else if ("POINTS".equals(chests.get("mode")))
                    fail("Добавь хотя бы одну точку сундука");
                else points.put("loot", "Место существующего сундука");
            } else points.remove("loot");
        }
        if (!global && Boolean.TRUE.equals(boss.get("enabled"))) {
            if ("CHEST".equals(boss.get("mode")) && "POINT".equals(boss.get("location-mode")))
                points.put("boss_loot", "Место сундука после босса");
            if ("DROP".equals(boss.get("mode")) && "POINT".equals(boss.get("drop-location")))
                points.put("boss_drop", "Место дропа после босса");
        }
        if (event.get("quest-chain") instanceof List
                && !(event.get("graph") instanceof Map
                        && !Boolean.FALSE.equals(
                                ((Map<?, ?>) event.get("graph")).get("enabled")))) {
            List<?> chain = (List<?>) event.get("quest-chain");
            for (int i = 0; i < chain.size() - 1; i++)
                if (chain.get(i) instanceof Map) {
                    Map<String, Object> stage = new LinkedHashMap<>();
                    stage.put("objectives", ((Map<?, ?>) chain.get(i)).get("objectives"));
                    for (Map<String, Object> goal : goals(stage))
                        if ("SCORE_TOP".equals(goal.get("type")))
                            fail("SCORE_TOP can only be used in the final stage");
                }
        }
        if (points.containsKey("loot") && Boolean.FALSE.equals(chests.get("enabled")))
            fail("This scenario requires a chest: enable arena chests");
        if (Boolean.TRUE.equals(boss.get("enabled"))
                && (global || mobs.stream().noneMatch(m -> Boolean.TRUE.equals(m.get("boss")))))
            fail("Boss rewards require at least one arena boss");
        if (!global
                && Boolean.TRUE.equals(chests.get("enabled"))
                && loot.isEmpty()
                && !me.reil.voidrift.loot.ChestCatalog.usesTypes(chests))
            fail("Для сундука добавь хотя бы один предмет добычи");
        Map<String, List<String>> requiredGoals = new LinkedHashMap<>();
        requiredGoals.put(
                "WAVE_SURVIVAL", Arrays.asList("CLEAR_WAVES", "REACH_WAVE", "SURVIVE_TIME"));
        requiredGoals.put("BOSS_RUSH", Arrays.asList("KILL_BOSS"));
        requiredGoals.put(
                "RESOURCE_RACE", Arrays.asList("SCORE_POINTS", "MINE_BLOCK", "COLLECT_ITEM"));
        requiredGoals.put("CAPTURE_POINT", Arrays.asList("SCORE_POINTS"));
        requiredGoals.put("KING_OF_THE_HILL", Arrays.asList("SCORE_POINTS"));
        requiredGoals.put(
                "LOOT_HUNT", Arrays.asList("COLLECT_ITEM", "COLLECT_FROM_CHEST", "SCORE_POINTS"));
        requiredGoals.put(
                "EXTRACTION", Arrays.asList("COLLECT_ITEM", "COLLECT_FROM_CHEST", "SCORE_POINTS"));
        String eventType = String.valueOf(event.get("type"));
        Set<String> goalTypes = new HashSet<>();
        for (Map<String, Object> goal : goals(event))
            goalTypes.add(String.valueOf(goal.get("type")));
        if (!global
                && requiredGoals.containsKey(eventType)
                && Collections.disjoint(requiredGoals.get(eventType), goalTypes))
            fail(eventType + ": нужна цель " + String.join(" / ", requiredGoals.get(eventType)));
        if (eventType.equals("EXTRACTION") && !goalTypes.contains("USE_PORTAL"))
            fail("EXTRACTION: добавь цель USE_PORTAL");
        Object rawRewards = event.get("rewards");
        if (rawRewards instanceof Map) {
            Object commands = ((Map<?, ?>) rawRewards).get("commands");
            if (commands != null) {
                if (!(commands instanceof List) || ((List<?>) commands).size() > 64)
                    fail("Награда: не больше 64 команд");
                for (Object command : (List<?>) commands)
                    if (!(command instanceof String)
                            || ((String) command).trim().isEmpty()
                            || ((String) command).length() > 512
                            || ((String) command).contains("\n")
                            || ((String) command).startsWith("/"))
                        fail("Команда награды: одна строка до 512 символов, без /");
            }
        }
        YamlConfiguration wrapper = new YamlConfiguration();
        if (spatial) points.putAll(SpatialOptions.points(arenaOptions, mobs));
        points.putAll(rewardPoints);
        if (points.size() > 256) fail("Не более 256 точек привязки в одном событии");
        Map<String, Object> validation = map(event);
        if (!chestTypes.isEmpty()) validation.put("chest-types", map(chestTypes));
        for (Map<String, Object> goal : goals(validation))
            if ("REACH_LOCATION".equals(goal.get("type"))
                    && String.valueOf(goal.get("target")).startsWith("@"))
                goal.put("target", "pending,0,64,0,3");
        wrapper.createSection("events." + id, validation);
        EventSchema.validate(wrapper.getConfigurationSection("events"));
    }

    public Map<String, Object> toMap() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("event", event);
        result.put("mobs", mobs);
        result.put("loot", loot);
        result.put("boss", boss);
        result.put("chests", chests);
        if (!chestTypes.isEmpty()) result.put("chest-types", chestTypes);
        if (!arenaSettings.isEmpty()) result.put("arena-settings", arenaSettings);
        if (!arenaOptions.isEmpty()) result.put("arena-options", arenaOptions);
        return map(result);
    }

    public Map<String, Object> compileEvent(ConfigurationSection bindings) {
        Map<String, Object> result = map(event);
        if (!chestTypes.isEmpty()) result.put("chest-types", map(chestTypes));
        Object graph = result.get("graph");
        if (graph instanceof Map && ((Map<?, ?>) graph).get("nodes") instanceof List)
            for (Object value : (List<?>) ((Map<?, ?>) graph).get("nodes"))
                if (value instanceof Map && "REWARD".equals(((Map<?, ?>) value).get("type"))) {
                    Map<String, Object> node = (Map<String, Object>) value;
                    Map<String, Object> reward = (Map<String, Object>) node.get("reward");
                    String key = "reward_" + node.get("id");
                    reward.remove("location");
                    if (bindings.isConfigurationSection(key))
                        reward.put("location", plain(bindings.getConfigurationSection(key)));
                }
        result.put("enabled", false);
        result.put("draft-owner", id);
        if (spatial) result.put("arena", "vr_" + id);
        else result.remove("arena");
        for (Map<String, Object> goal : goals(result)) {
            if ("REACH_LOCATION".equals(goal.get("type"))
                    && String.valueOf(goal.get("target")).startsWith("@")) {
                String key = "goal_" + String.valueOf(goal.get("target")).substring(1);
                ConfigurationSection point = bindings.getConfigurationSection(key);
                goal.put(
                        "target",
                        point.getString("world")
                                + ","
                                + point.getDouble("x")
                                + ","
                                + point.getDouble("y")
                                + ","
                                + point.getDouble("z")
                                + ",3");
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> goals(Map<String, Object> event) {
        List<Map<String, Object>> result = new ArrayList<>();
        Object raw = event.get("objectives");
        if (raw instanceof List)
            for (Object goal : (List<?>) raw)
                if (goal instanceof Map) result.add((Map<String, Object>) goal);
        Object chain = event.get("quest-chain");
        if (chain instanceof List)
            for (Object stage : (List<?>) chain)
                if (stage instanceof Map) {
                    Object list = ((Map<?, ?>) stage).get("objectives");
                    if (list instanceof List)
                        for (Object goal : (List<?>) list)
                            if (goal instanceof Map) result.add((Map<String, Object>) goal);
                }
        return result;
    }

    @SuppressWarnings("unchecked")
    public static Object plain(Object value) {
        if (value instanceof ConfigurationSection)
            return map(((ConfigurationSection) value).getValues(false));
        if (value instanceof Map) return map((Map<?, ?>) value);
        if (value instanceof List) {
            List<Object> out = new ArrayList<>();
            for (Object entry : (List<?>) value) out.add(plain(entry));
            return out;
        }
        return value;
    }

    public static Map<String, Object> map(Map<?, ?> input) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : input.entrySet())
            out.put(String.valueOf(entry.getKey()), plain(entry.getValue()));
        return out;
    }

    public static String pointKey(String id) {
        return id.replace('.', '_');
    }

    private static void validateDelivery(Map<String, Object> value, boolean boss) {
        if (value.containsKey("enabled") && !(value.get("enabled") instanceof Boolean))
            fail("loot.enabled: true/false");
        String access = String.valueOf(value.getOrDefault("access", "SHARED"));
        if (!Arrays.asList("SHARED", "PERSONAL").contains(access))
            fail("loot.access: SHARED / PERSONAL");
        if (value.containsKey("rolls")) integer(value.get("rolls"), 1, 54, "Loot rolls");
        else if (value.containsKey("min-rolls") || value.containsKey("max-rolls")) {
            int min = integer(value.get("min-rolls"), 0, 54, "Минимум выборов"),
                    max = integer(value.get("max-rolls"), 0, 54, "Максимум выборов");
            if (min > max) fail("Минимум выборов больше максимума");
        }
        if (!boss) {
            if (!Arrays.asList("STATIC", "POINTS", "DYNAMIC")
                    .contains(String.valueOf(value.getOrDefault("mode", "STATIC"))))
                fail("chests.mode: STATIC / POINTS / DYNAMIC");
            if (value.containsKey("count"))
                integer(value.get("count"), 1, 64, "Число случайных сундуков");
            if (value.containsKey("roll-mode")
                    && !Arrays.asList("WEIGHTED", "CHANCE").contains(value.get("roll-mode")))
                fail("Выбор добычи: WEIGHTED / CHANCE");
            return;
        }
        String mode = String.valueOf(value.getOrDefault("mode", "CHEST"));
        String policy = String.valueOf(value.getOrDefault("recipients", "PARTICIPANTS"));
        if (!Arrays.asList("CHEST", "INVENTORY", "DROP", "NONE").contains(mode))
            fail("boss.mode: CHEST / INVENTORY / DROP / NONE");
        if (!Arrays.asList("KILLER", "TOP_DAMAGE", "CONTRIBUTORS", "PARTICIPANTS").contains(policy))
            fail("boss.recipients: KILLER / TOP_DAMAGE / CONTRIBUTORS / PARTICIPANTS");
        if (!Arrays.asList("DEATH", "RANDOM", "POINT")
                .contains(String.valueOf(value.getOrDefault("location-mode", "DEATH"))))
            fail("Место сундука босса: DEATH / RANDOM / POINT");
        if (!Arrays.asList("PUBLIC", "RECIPIENTS", "PERSONAL")
                .contains(String.valueOf(value.getOrDefault("drop-access", "PUBLIC"))))
            fail("Доступ к дропу: PUBLIC / RECIPIENTS / PERSONAL");
        if (!Arrays.asList("DEATH", "RANDOM", "POINT", "PLAYER")
                .contains(String.valueOf(value.getOrDefault("drop-location", "DEATH"))))
            fail("Место дропа: DEATH / RANDOM / POINT / PLAYER");
        if (mode.equals("DROP")
                && "PLAYER".equals(value.get("drop-location"))
                && !"PERSONAL".equals(value.get("drop-access")))
            fail("Дроп рядом с каждым получателем требует личного режима");
        if (!Arrays.asList("PLAYER", "DEATH")
                .contains(String.valueOf(value.getOrDefault("overflow-location", "PLAYER"))))
            fail("Лишние предметы: PLAYER / DEATH");
        if (value.containsKey("roll-mode")
                && !Arrays.asList("WEIGHTED", "CHANCE").contains(value.get("roll-mode")))
            fail("Выбор добычи: WEIGHTED / CHANCE");
        integer(value.getOrDefault("top-count", 1), 1, 1000, "Top damage count");
        double percent;
        try {
            percent =
                    Double.parseDouble(String.valueOf(value.getOrDefault("min-damage-percent", 0)));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid damage threshold");
        }
        if (!Double.isFinite(percent) || percent < 0 || percent > 100)
            fail("Damage threshold: 0..100");
        Object table = value.get("table");
        if (table != null) {
            if (!(table instanceof List) || ((List<?>) table).size() > 128)
                fail("boss.table: list, max 128 entries");
            for (Object entry : (List<?>) table) {
                if (!(entry instanceof Map)) fail("boss.table: item mapping");
                Map<?, ?> item = (Map<?, ?>) entry;
                org.bukkit.Material mat;
                try {
                    mat = org.bukkit.Material.valueOf(String.valueOf(item.get("material")));
                } catch (Exception ex) {
                    throw new IllegalArgumentException("Unknown boss loot material");
                }
                if (mat.isAir() || !mat.isItem()) fail("Boss loot must be an item");
                if (item.containsKey("chance"))
                    me.reil.voidrift.loot.ChestProfile.number(
                            item.get("chance"), 0, 100, "Шанс предмета, %");
                integer(
                        item.getOrDefault("amount", null) == null ? 1 : item.get("amount"),
                        1,
                        64,
                        "Boss loot amount");
                integer(
                        item.getOrDefault("weight", null) == null ? 1 : item.get("weight"),
                        0,
                        10000,
                        "Boss loot weight");
                ((Map) item).putIfAbsent("amount", 1);
                ((Map) item).putIfAbsent("weight", 1);
            }
        }
        if (Boolean.TRUE.equals(value.get("enabled"))
                && !mode.equals("NONE")
                && !(mode.equals("CHEST") && me.reil.voidrift.loot.ChestCatalog.hasPool(value))
                && (table == null || ((List<?>) table).isEmpty()))
            fail("Enabled boss loot needs items");
        Object rewards = value.get("rewards");
        if (rewards != null) {
            if (!(rewards instanceof Map)) fail("boss.rewards: mapping");
            YamlConfiguration wrapper = new YamlConfiguration();
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "CUSTOM");
            Map<String, Object> objective = new LinkedHashMap<>();
            objective.put("type", "CUSTOM");
            objective.put("target", "reward_validation");
            objective.put("amount", 1);
            event.put("objectives", Collections.singletonList(objective));
            event.put("rewards", rewards);
            wrapper.createSection("events.reward", event);
            EventSchema.validate(wrapper.getConfigurationSection("events"));
            Object commands = ((Map<?, ?>) rewards).get("commands");
            if (commands != null
                    && (!(commands instanceof List) || ((List<?>) commands).size() > 64))
                fail("boss rewards commands: max 64");
            if (commands instanceof List)
                for (Object command : (List<?>) commands)
                    if (!(command instanceof String)
                            || ((String) command).length() > 512
                            || ((String) command).contains("\n")
                            || ((String) command).contains("\r")
                            || ((String) command).startsWith("/"))
                        fail("Invalid boss reward command");
        }
    }

    private static void fail(String message) {
        throw new IllegalArgumentException(message);
    }

    private static int integer(Object value, int min, int max, String label) {
        try {
            int result = Integer.parseInt(String.valueOf(value));
            if (result < min || result > max) throw new NumberFormatException();
            return result;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(label + ": целое число " + min + ".." + max);
        }
    }
}
