package me.reil.voidrift.graph;

import java.util.*;
import java.util.function.DoubleSupplier;

/** Bounded, data-only predicates shared by conditional transitions and admission rules. */
public final class ConditionRule {
    public interface Facts {
        Object get(String fact, String key);
    }

    public static final List<String> FACTS =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "score",
                            "participants",
                            "elapsed",
                            "remaining",
                            "health",
                            "level",
                            "world",
                            "permission",
                            "variable",
                            "chance"));
    public static final List<String> COMPARISONS =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "EQ", "NE", "GT", "GTE", "LT", "LTE", "CONTAINS", "IN", "EXISTS"));
    public final String operator, fact, key, comparison;
    public final Object value;
    public final List<ConditionRule> children;

    private ConditionRule(Map<?, ?> input, int depth, int[] count) {
        if (depth > 5 || ++count[0] > 64) fail("Условия: максимум 5 уровней и 64 правила");
        operator = text(input, "operator", "");
        fact = text(input, "fact", "");
        key = text(input, "key", "");
        comparison = text(input, "compare", "EQ");
        Object rawValue = input.get("value");
        if (rawValue instanceof List) {
            List<Object> copy = new ArrayList<>();
            for (Object v : (List<?>) rawValue) {
                scalar(v);
                copy.add(v);
            }
            value = Collections.unmodifiableList(copy);
        } else {
            scalar(rawValue);
            value = rawValue;
        }
        List<ConditionRule> rules = new ArrayList<>();
        if (!operator.isEmpty()) {
            if (!Arrays.asList("ALL", "ANY", "NOT").contains(operator))
                fail("Условия: выбери «Все», «Любое» или «Не»");
            Object raw = input.get("rules");
            if (!(raw instanceof List)
                    || ((List<?>) raw).isEmpty()
                    || ((List<?>) raw).size() > 32
                    || operator.equals("NOT") && ((List<?>) raw).size() != 1)
                fail("Группа условий должна содержать правила; «Не» — ровно одно");
            for (Object entry : (List<?>) raw) {
                if (!(entry instanceof Map)) fail("Условия: неверная запись правила");
                rules.add(new ConditionRule((Map<?, ?>) entry, depth + 1, count));
            }
        } else {
            if (!FACTS.contains(fact) || !COMPARISONS.contains(comparison))
                fail("Условия: неизвестный показатель или сравнение");
            if ((fact.equals("permission") || fact.equals("variable"))
                    && (key.isEmpty()
                            || key.length() > 160
                            || !key.matches("[A-Za-z0-9_.:*\\-]+")
                            || Arrays.asList(key.split("\\.")).stream()
                                    .anyMatch(
                                            x ->
                                                    Arrays.asList(
                                                                    "__proto__",
                                                                    "constructor",
                                                                    "prototype")
                                                            .contains(x))))
                fail("Условия: укажи корректный ключ права или переменной");
            if (fact.equals("chance")) {
                if (!(value instanceof Number)
                        || ((Number) value).doubleValue() < 0
                        || ((Number) value).doubleValue() > 100)
                    fail("Случайный шанс: от 0 до 100 процентов");
            } else if (Arrays.asList("GT", "GTE", "LT", "LTE").contains(comparison)
                    && !(value instanceof Number)) fail("Для сравнения больше/меньше нужно число");
            else if (comparison.equals("IN") && !(value instanceof List))
                fail("Для «в списке» укажи список значений");
            else if (!comparison.equals("EXISTS") && value == null) fail("Укажи значение условия");
        }
        children = Collections.unmodifiableList(rules);
    }

    public static ConditionRule read(Object raw) {
        if (!(raw instanceof Map))
            throw new IllegalArgumentException("Условия должны быть разделом");
        return new ConditionRule((Map<?, ?>) raw, 0, new int[] {0});
    }

    public static ConditionRule legacy(String type, double amount) {
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put(
                "fact",
                type.equals("CHANCE")
                        ? "chance"
                        : type.equals("PARTICIPANTS") ? "participants" : "score");
        rule.put("compare", "GTE");
        rule.put("value", amount);
        return read(rule);
    }

    public boolean test(Facts facts, DoubleSupplier random) {
        if (operator.equals("ALL")) {
            for (ConditionRule rule : children) if (!rule.test(facts, random)) return false;
            return true;
        }
        if (operator.equals("ANY")) {
            for (ConditionRule rule : children) if (rule.test(facts, random)) return true;
            return false;
        }
        if (operator.equals("NOT")) return !children.get(0).test(facts, random);
        if (fact.equals("chance")) {
            double percent = ((Number) value).doubleValue();
            return percent >= 100 || percent > 0 && random.getAsDouble() * 100 < percent;
        }
        Object actual = facts.get(fact, key);
        if (comparison.equals("EXISTS")) return actual != null;
        if (actual == null) return false;
        switch (comparison) {
            case "EQ":
                return equal(actual, value);
            case "NE":
                return !equal(actual, value);
            case "GT":
            case "GTE":
            case "LT":
            case "LTE":
                if (!(actual instanceof Number)) return false;
                double left = ((Number) actual).doubleValue(),
                        right = ((Number) value).doubleValue();
                if (!Double.isFinite(left)) return false;
                return comparison.equals("GT")
                        ? left > right
                        : comparison.equals("GTE")
                                ? left >= right
                                : comparison.equals("LT") ? left < right : left <= right;
            case "CONTAINS":
                if (actual instanceof Collection) {
                    for (Object item : (Collection<?>) actual) if (equal(item, value)) return true;
                    return false;
                }
                return actual instanceof String
                        && value instanceof String
                        && ((String) actual).contains((String) value);
            case "IN":
                for (Object item : (List<?>) value) if (equal(actual, item)) return true;
                return false;
            default:
                return false;
        }
    }

    private static boolean equal(Object a, Object b) {
        if (a instanceof Number && b instanceof Number)
            return Double.compare(((Number) a).doubleValue(), ((Number) b).doubleValue()) == 0;
        return Objects.equals(a, b);
    }

    private static String text(Map<?, ?> map, String key, String fallback) {
        Object v = map.get(key);
        return v == null ? fallback : String.valueOf(v);
    }

    private static void scalar(Object value) {
        if (value == null) return;
        if (!(value instanceof String) && !(value instanceof Boolean) && !(value instanceof Number))
            fail("Условие принимает строку, число, переключатель или список");
        if (value instanceof Number && !Double.isFinite(((Number) value).doubleValue()))
            fail("Условие: нужно конечное число");
        if (value instanceof String && ((String) value).length() > 1024)
            fail("Значение условия: до 1024 символов");
    }

    private static void fail(String text) {
        throw new IllegalArgumentException(text);
    }
}
