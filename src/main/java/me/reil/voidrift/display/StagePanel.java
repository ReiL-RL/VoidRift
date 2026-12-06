package me.reil.voidrift.display;

import org.bukkit.ChatColor;

import java.util.*;

/** Fixed-width sidebar page. Long instructions rotate in full, never truncate at 38 chars. */
public final class StagePanel {
    private StagePanel() {}

    public static List<String> wrap(String text, int width) {
        String plain =
                ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', text))
                        .replace("\r", "");
        List<String> lines = new ArrayList<>();
        for (String paragraph : plain.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (int cp : paragraph.codePoints().toArray()) {
                if (Character.isISOControl(cp)) continue;
                if (line.codePointCount(0, line.length()) >= width
                        || pixels(line) + glyphWidth(cp) > width * 6) {
                    int space = line.lastIndexOf(" ");
                    if (space > 0) {
                        lines.add(line.substring(0, space));
                        String rest = line.substring(space + 1);
                        line.setLength(0);
                        line.append(rest);
                    } else {
                        lines.add(line.toString());
                        line.setLength(0);
                    }
                    if (pixels(line) + glyphWidth(cp) > width * 6) {
                        lines.add(line.toString());
                        line.setLength(0);
                    }
                }
                line.appendCodePoint(cp);
            }
            lines.add(line.toString());
        }
        return lines;
    }

    private static int glyphWidth(int cp) {
        return PanelHud.advance(cp);
    }

    private static int pixels(CharSequence text) {
        return text.toString().codePoints().map(StagePanel::glyphWidth).sum();
    }

    public static List<List<String>> pages(List<String> messages, int maxLines) {
        maxLines = Math.max(1, Math.min(13, maxLines));
        List<List<String>> pages = new ArrayList<>();
        List<List<String>> groups = new ArrayList<>();
        int total = 0;
        for (String message : messages) {
            List<String> lines = wrap(message, 22);
            while (!lines.isEmpty() && lines.get(0).trim().isEmpty()) lines.remove(0);
            while (!lines.isEmpty() && lines.get(lines.size() - 1).trim().isEmpty())
                lines.remove(lines.size() - 1);
            if (lines.isEmpty()) continue;
            groups.add(lines);
            total += lines.size();
        }
        // Decorative paragraph gaps must never force otherwise fitting instructions onto a page.
        if (total <= maxLines) {
            List<String> single = new ArrayList<>();
            int gaps = maxLines - total;
            for (List<String> group : groups) {
                if (!single.isEmpty() && gaps > 0) {
                    single.add("");
                    gaps--;
                }
                single.addAll(group);
            }
            pages.add(single.isEmpty() ? Collections.singletonList("") : single);
            return pages;
        }
        List<String> current = new ArrayList<>();
        for (List<String> lines : groups) {
            // Keep a task together when it fits; a side quest starts its own page if necessary.
            if (!current.isEmpty() && current.size() + lines.size() > maxLines) {
                pages.add(current);
                current = new ArrayList<>();
            }
            if (!current.isEmpty() && current.size() + lines.size() < maxLines) current.add("");
            for (String line : lines) {
                if (current.size() == maxLines) {
                    pages.add(current);
                    current = new ArrayList<>();
                }
                current.add(line);
            }
        }
        if (!current.isEmpty()) pages.add(current);
        if (pages.isEmpty()) pages.add(Collections.singletonList(""));
        return pages;
    }

    /** Reserve only rows which are actually present; the custom header is not a score row. */
    public static int capacity(int progressLines, boolean lives, boolean seamless) {
        return 15 - (seamless ? 2 : 4) - Math.max(0, Math.min(2, progressLines)) - (lives ? 1 : 0);
    }

    public static int readingSeconds(List<String> page, int minimum, boolean adaptive) {
        minimum = Math.max(3, Math.min(120, minimum));
        if (!adaptive) return minimum;
        int characters = 0;
        for (String line : page) characters += line.codePointCount(0, line.length());
        // Comfortable reading time plus a short pause to notice the page change.
        return Math.max(minimum, Math.min(120, 3 + (characters + 11) / 12));
    }

    public static int pageIndex(
            List<List<String>> pages, long elapsedMillis, int minimum, boolean adaptive) {
        long cycle = 0;
        for (List<String> page : pages) cycle += readingSeconds(page, minimum, adaptive) * 1000L;
        if (cycle == 0) return 0;
        long position = Math.max(0, elapsedMillis) % cycle;
        for (int i = 0; i < pages.size(); i++) {
            long duration = readingSeconds(pages.get(i), minimum, adaptive) * 1000L;
            if (position < duration) return i;
            position -= duration;
        }
        return 0;
    }

    public static List<String> rows(
            List<List<String>> pages,
            int index,
            List<String> progress,
            String footer,
            boolean packed) {
        return rows(pages, index, progress, footer, packed, null);
    }

    public static List<String> rows(
            List<List<String>> pages,
            int index,
            List<String> progress,
            String footer,
            boolean packed,
            Integer lives) {
        return rows(pages, index, progress, footer, packed, lives, false);
    }

    public static List<String> rows(
            List<List<String>> pages,
            int index,
            List<String> progress,
            String footer,
            boolean packed,
            Integer lives,
            boolean seamless) {
        int height = pages.stream().mapToInt(List::size).max().orElse(1);
        int padding =
                Math.max(
                        0,
                        Math.min(2, capacity(progress.size(), lives != null, seamless) - height));
        List<String> rows = new ArrayList<>();
        rows.add(packed ? "§f\ue460" : "§8──────────────────────────────");
        rows.add(
                body(
                        "§6§lЗАДАНИЕ"
                                + (pages.size() > 1
                                        ? " · " + (index + 1) + "/" + pages.size()
                                        : ""),
                        packed));
        if (padding == 2) rows.add(body("", packed));
        for (String line : pages.get(index)) rows.add(body(line, packed));
        for (int i = pages.get(index).size(); i < height; i++) rows.add(body("", packed));
        if (padding >= 1) rows.add(body("", packed));
        for (String line : progress.subList(0, Math.min(2, progress.size())))
            rows.add(body("§a" + crop(line, 22), packed));
        rows.add(body("§7" + crop(footer, 22), packed));
        if (lives != null) rows.add(body("§fЖизни: " + Math.max(0, lives), packed));
        rows.add(packed ? "§f\ue462" : "§8──────────────────────────────");
        return seamless ? new ArrayList<>(rows.subList(2, rows.size())) : rows;
    }

    private static String body(String text, boolean packed) {
        return (packed ? "§f\ue461\ue463§f  " : "§f  ") + text;
    }

    public static String crop(String text, int count) {
        String plain = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', text));
        int[] points = plain.codePoints().toArray();
        return points.length <= count ? plain : new String(points, 0, Math.max(1, count - 1)) + "…";
    }

    public static void hideNumbers(org.bukkit.scoreboard.Objective objective) {
        try {
            Class<?> type = Class.forName("io.papermc.paper.scoreboard.numbers.NumberFormat");
            org.bukkit.scoreboard.Objective.class
                    .getMethod("numberFormat", type)
                    .invoke(objective, type.getMethod("blank").invoke(null));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            /* Older servers keep their native score column. */
        }
    }
}
