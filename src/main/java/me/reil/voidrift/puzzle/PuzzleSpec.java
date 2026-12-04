package me.reil.voidrift.puzzle;

import java.text.Normalizer;
import java.util.*;

/** Data-only riddles. Accepted answers never execute commands or change world blocks. */
public final class PuzzleSpec {
    public final String id, question, hint, success, wrong;
    public final int cooldown;
    private final Set<String> answers;

    private PuzzleSpec(String id, Map<?, ?> data) {
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}")) fail("ID головоломки: латиница, цифры, _ и -");
        this.id = id;
        question = text(data, "question", "", 500);
        hint = text(data, "hint", "", 1000);
        success = text(data, "success-message", "Верно. Механизм откликнулся.", 256);
        wrong = text(data, "wrong-message", "Неверный ответ. Проверьте найденные подсказки.", 256);
        if (question.trim().isEmpty()) fail("Добавь вопрос головоломки " + id);
        Object wait = data.get("cooldown-seconds");
        if (wait != null
                && (!(wait instanceof Number)
                        || ((Number) wait).doubleValue() != ((Number) wait).intValue()))
            fail("Пауза ответа: целое число");
        cooldown = wait == null ? 5 : ((Number) wait).intValue();
        if (cooldown < 1 || cooldown > 60) fail("Пауза ответа: 1–60 секунд");
        Object raw = data.get("answers");
        if (!(raw instanceof List) || ((List<?>) raw).isEmpty() || ((List<?>) raw).size() > 16)
            fail("Головоломка: 1–16 допустимых ответов");
        Set<String> values = new HashSet<>();
        for (Object value : (List<?>) raw) {
            if (!(value instanceof String)
                    || ((String) value).length() > 128
                    || normalize((String) value).isEmpty())
                fail("Ответ: непустой текст до 128 символов");
            values.add(normalize((String) value));
        }
        answers = Collections.unmodifiableSet(values);
    }

    public boolean accepts(String answer) {
        return answer != null && answers.contains(normalize(answer));
    }

    public static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .trim()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT)
                .replace('ё', 'е');
    }

    public static Map<String, PuzzleSpec> readAll(Object raw) {
        if (raw == null) return Collections.emptyMap();
        if (!(raw instanceof Map) || ((Map<?, ?>) raw).size() > 32)
            fail("Головоломки: раздел до 32 записей");
        Map<String, PuzzleSpec> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
            if (!(entry.getKey() instanceof String) || !(entry.getValue() instanceof Map))
                fail("Неверная запись головоломки");
            result.put(
                    (String) entry.getKey(),
                    new PuzzleSpec((String) entry.getKey(), (Map<?, ?>) entry.getValue()));
        }
        return Collections.unmodifiableMap(result);
    }

    private static String text(Map<?, ?> data, String key, String fallback, int max) {
        Object value = data.get(key);
        if (value == null) return fallback;
        if (!(value instanceof String) || ((String) value).length() > max)
            fail("Головоломка: " + key + " — текст до " + max + " символов");
        return (String) value;
    }

    private static void fail(String message) {
        throw new IllegalArgumentException(message);
    }
}
