package me.reil.voidrift.journal;

import org.bukkit.ChatColor;

import java.util.*;

/** Wrap all text into readable vanilla book pages instead of silently clipping long hints. */
public final class JournalPages {
    private JournalPages() {}

    private static int width(int c) {
        if (c == ' ') return 4;
        if ("!.,:;|i'".indexOf(c) >= 0) return 2;
        if ("l`".indexOf(c) >= 0) return 3;
        if ("It[]".indexOf(c) >= 0) return 4;
        if ("fk(){}\"*<>".indexOf(c) >= 0) return 5;
        return 6;
    }

    public static List<String> paginate(String title, List<String> paragraphs) {
        List<String> lines = new ArrayList<>();
        List<String> text = new ArrayList<>();
        text.add(title);
        text.add("");
        for (String paragraph : paragraphs) {
            text.add(paragraph);
            text.add("");
        }
        for (String block : text)
            for (String raw : ChatColor.stripColor(block).replace("\r", "").split("\n", -1)) {
                StringBuilder line = new StringBuilder();
                int pixels = 0;
                for (int offset = 0; offset < raw.length(); ) {
                    int cp = raw.codePointAt(offset);
                    offset += Character.charCount(cp);
                    if (Character.isISOControl(cp)) continue;
                    int w = width(cp);
                    if (pixels + w > 104) {
                        int space = line.lastIndexOf(" ");
                        if (space > 0) {
                            lines.add(line.substring(0, space));
                            String remainder = line.substring(space + 1);
                            line.setLength(0);
                            line.append(remainder);
                            pixels = 0;
                            for (int c : remainder.codePoints().toArray()) pixels += width(c);
                        } else {
                            lines.add(line.toString());
                            line.setLength(0);
                            pixels = 0;
                        }
                        if (pixels + w > 104) {
                            lines.add(line.toString());
                            line.setLength(0);
                            pixels = 0;
                        }
                    }
                    line.appendCodePoint(cp);
                    pixels += w;
                }
                lines.add(line.toString());
            }
        List<String> pages = new ArrayList<>();
        for (int i = 0; i < lines.size(); i += 13)
            pages.add(" " + String.join("\n ", lines.subList(i, Math.min(i + 13, lines.size()))));
        return pages;
    }
}
