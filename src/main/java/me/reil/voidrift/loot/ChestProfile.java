package me.reil.voidrift.loot;

import org.bukkit.Material;

import java.util.*;

/**
 * An immutable chest variant. Chance percentages and selection weights are deliberately separate.
 */
public final class ChestProfile {
    public final String id, name, visual, model, rollMode;
    public final int rolls;
    public final int minRolls, maxRolls;
    public final double money;
    public final List<String> commands;
    private final List<LootEntry> table;
    private final Map<String, Object> document;

    private ChestProfile(String id, Map<String, Object> source) {
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}"))
            fail("ID типа сундука: строчная латиница, цифры, _ и -");
        this.id = id;
        document = source;
        name = text(source, "name", id);
        if (name.isEmpty() || name.length() > 100) fail("Название типа сундука: 1..100 символов");
        visual = text(source, "visual", "VANILLA");
        if (!Arrays.asList("VANILLA", "FANTASY", "MODEL", "SOP_CUSTOM_BLOCKS").contains(visual))
            fail("Внешний вид: VANILLA / FANTASY / MODEL / SOP_CUSTOM_BLOCKS");
        model = text(source, "model", "");
        if (visual.equals("MODEL") && !model.matches("[a-z0-9][a-z0-9_-]{0,63}")
                || visual.equals("SOP_CUSTOM_BLOCKS")
                        && !model.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,95}"))
            fail("Укажи ID модели или блока SopCustomBlocks");
        rollMode = text(source, "roll-mode", "WEIGHTED");
        if (!Arrays.asList("WEIGHTED", "CHANCE").contains(rollMode))
            fail("Добыча: WEIGHTED или CHANCE");
        minRolls =
                integer(
                        source.containsKey("rolls")
                                ? source.get("rolls")
                                : source.getOrDefault("min-rolls", 2),
                        source.containsKey("rolls") ? 1 : 0,
                        54,
                        "Минимум выборов добычи");
        maxRolls =
                integer(
                        source.containsKey("rolls")
                                ? source.get("rolls")
                                : source.getOrDefault("max-rolls", minRolls),
                        source.containsKey("rolls") ? 1 : 0,
                        54,
                        "Максимум выборов добычи");
        if (minRolls > maxRolls) fail("Минимум выборов больше максимума");
        rolls = minRolls;
        Object raw = source.getOrDefault("table", Collections.emptyList());
        if (!(raw instanceof List) || ((List<?>) raw).size() > 128)
            fail("Таблица типа сундука: до 128 предметов");
        table = new ArrayList<>();
        for (Object value : (List<?>) raw) {
            if (!(value instanceof Map)) fail("Неверная запись предмета");
            Map<?, ?> item = (Map<?, ?>) value;
            Material mat = Material.matchMaterial(text(item, "material", ""));
            if (mat == null || mat.isAir() || !mat.isItem())
                fail("Неизвестный предмет: " + item.get("material"));
            int amount = integer(value(item, "amount", 1), 1, 64, "Количество предмета"),
                    weight = integer(value(item, "weight", 1), 0, 10000, "Вес предмета");
            double chance = number(value(item, "chance", 100), 0, 100, "Шанс предмета, %");
            table.add(
                    new LootEntry(
                            mat,
                            amount,
                            chance / 100.0,
                            weight,
                            text(item, "display-name", text(item, "name", "")),
                            item.containsKey("book") ? new HintBook(item.get("book")) : null));
        }
        if (rollMode.equals("CHANCE")
                && table.stream().filter(entry -> entry.getBook() != null).count() > 54)
            fail("В одном сундуке помещается максимум 54 книги-подсказки");
        Object rewards = source.getOrDefault("rewards", Collections.emptyMap());
        if (!(rewards instanceof Map)) fail("Награды типа сундука должны быть разделом");
        Map<?, ?> r = (Map<?, ?>) rewards;
        money = number(value(r, "money", 0), 0, 1000000000, "Деньги за открытие сундука");
        Object rawCommands = value(r, "commands", Collections.emptyList());
        if (!(rawCommands instanceof List) || ((List<?>) rawCommands).size() > 32)
            fail("Команды сундука: до 32 строк");
        List<String> list = new ArrayList<>();
        for (Object command : (List<?>) rawCommands) {
            if (!(command instanceof String)
                    || ((String) command).length() > 1024
                    || ((String) command).contains("\n")
                    || ((String) command).trim().isEmpty())
                fail("Команда награды должна быть непустой строкой");
            list.add((String) command);
        }
        commands = Collections.unmodifiableList(list);
        if (table.isEmpty() && money == 0 && commands.isEmpty())
            fail("Тип сундука " + id + ": добавь предметы, деньги или команды");
    }

    public boolean containsHintBook(String id) {
        for (LootEntry item : table)
            if (item.getBook() != null && item.getBook().id.equals(id)) return true;
        return false;
    }

    public boolean hasHintBooks() {
        for (LootEntry item : table) if (item.getBook() != null) return true;
        return false;
    }

    public boolean hasExtraRewards() {
        return money > 0 || !commands.isEmpty();
    }

    public List<LootEntry> roll(Random random) {
        List<LootEntry> result = new ArrayList<>();
        if (rollMode.equals("CHANCE")) {
            for (LootEntry item : table)
                if (item.getChance() > 0 && random.nextDouble() < item.getChance())
                    result.add(item);
            return result;
        }
        int total = 0;
        for (LootEntry item : table) total += item.getWeight();
        if (total == 0) return result;
        int count =
                minRolls == maxRolls
                        ? minRolls
                        : minRolls + random.nextInt(maxRolls - minRolls + 1);
        for (int i = 0; i < count; i++) {
            int pick = random.nextInt(total);
            for (LootEntry item : table) {
                pick -= item.getWeight();
                if (pick < 0) {
                    result.add(item);
                    break;
                }
            }
        }
        return result;
    }

    public Map<String, Object> toMap() {
        return copy(document);
    }

    public static ChestProfile read(String id, Map<?, ?> source) {
        return new ChestProfile(id, copy(source));
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> copy(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : source.entrySet())
            result.put(String.valueOf(e.getKey()), deep(e.getValue()));
        return result;
    }

    private static Object deep(Object value) {
        if (value instanceof Map) return copy((Map<?, ?>) value);
        if (value instanceof List) {
            List<Object> out = new ArrayList<>();
            for (Object v : (List<?>) value) out.add(deep(v));
            return out;
        }
        return value;
    }

    private static Object value(Map<?, ?> map, String key, Object fallback) {
        Object v = map.get(key);
        return v == null ? fallback : v;
    }

    private static String text(Map<?, ?> map, String key, String fallback) {
        return String.valueOf(value(map, key, fallback));
    }

    public static int integer(Object value, int min, int max, String label) {
        double n = number(value, min, max, label);
        if (n != Math.rint(n)) fail(label + ": нужно целое число");
        return (int) n;
    }

    public static double number(Object value, double min, double max, String label) {
        if (!(value instanceof Number)) fail(label + ": нужно число");
        double n = ((Number) value).doubleValue();
        if (!Double.isFinite(n) || n < min || n > max) fail(label + ": от " + min + " до " + max);
        return n;
    }

    private static void fail(String message) {
        throw new IllegalArgumentException(message);
    }
}
