package me.reil.voidrift.loot;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.util.*;

/** Validated plain-text hint book; no commands or executable text components. */
public final class HintBook {
    public final String id, title, author, repeat;
    public final List<String> pages;

    public HintBook(Object raw) {
        if (!(raw instanceof Map))
            throw new IllegalArgumentException("Книга: ожидается раздел book");
        Map<?, ?> data = (Map<?, ?>) raw;
        id = text(data, "id", "");
        title = text(data, "title", "Подсказка");
        author = text(data, "author", "Неизвестный автор");
        repeat = text(data, "repeat", "RUN");
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}"))
            fail("ID книги: латиница, цифры, _ и -, до 48 символов");
        if (title.trim().isEmpty() || title.length() > 32) fail("Название книги: 1–32 символа");
        if (author.trim().isEmpty() || author.length() > 64) fail("Автор книги: 1–64 символа");
        if (!Arrays.asList("PLAYTHROUGH", "RUN", "FOREVER").contains(repeat))
            fail("Повтор книги: PLAYTHROUGH / RUN / FOREVER");
        Object list = data.get("pages");
        if (!(list instanceof List) || ((List<?>) list).isEmpty() || ((List<?>) list).size() > 50)
            fail("Книга: добавь 1–50 страниц");
        List<String> copy = new ArrayList<>();
        for (Object page : (List<?>) list) {
            if (!(page instanceof String) || ((String) page).length() > 2048)
                fail("Страница книги: текст до 2048 символов");
            copy.add((String) page);
        }
        pages = Collections.unmodifiableList(copy);
    }

    public void apply(ItemStack item, String player, String event) {
        if (item.getType() != Material.WRITTEN_BOOK) fail("Подсказка должна быть WRITTEN_BOOK");
        BookMeta meta = (BookMeta) item.getItemMeta();
        if (meta == null) throw new IllegalStateException("Сервер не создал BookMeta");
        meta.setGeneration(BookMeta.Generation.TATTERED);
        meta.setTitle(expand(title, player, event, 32));
        meta.setAuthor(expand(author, player, event, 64));
        List<String> content = new ArrayList<>();
        for (String page : pages) content.add(expand(page, player, event, 2048));
        meta.setPages(content);
        item.setItemMeta(meta);
    }

    private static String expand(String text, String player, String event, int limit) {
        String value =
                ChatColor.translateAlternateColorCodes(
                        '&', text.replace("{player}", player).replace("{event}", event));
        return value.length() > limit ? value.substring(0, limit) : value;
    }

    private static String text(Map<?, ?> data, String key, String fallback) {
        Object value = data.get(key);
        if (value == null) return fallback;
        if (!(value instanceof String)) fail("Книга: " + key + " должен быть текстом");
        return (String) value;
    }

    private static void fail(String message) {
        throw new IllegalArgumentException(message);
    }
}
