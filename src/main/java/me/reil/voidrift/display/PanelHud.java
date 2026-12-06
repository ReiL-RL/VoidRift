package me.reil.voidrift.display;

import me.reil.voidrift.config.StrictYaml;

import net.md_5.bungee.api.chat.*;
import net.md_5.bungee.chat.ComponentSerializer;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.scoreboard.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Custom artwork has zero layout width, so the vanilla sidebar backdrop stays under it. */
public final class PanelHud {
    private static String failureReason;
    private static final Map<Integer, Integer> ADVANCES = load();
    private static final int LEFT = 141, BACKGROUND = 155;
    private static Method prefix, title, deserialize;
    private static Object serializer;
    private static Method prefixValue, titleValue;
    private static final Map<String, Object> COMPONENTS =
            Collections.synchronizedMap(
                    new LinkedHashMap<String, Object>(128, .75f, true) {
                        protected boolean removeEldestEntry(Map.Entry<String, Object> entry) {
                            return size() > 512;
                        }
                    });

    static {
        try {
            Class<?> component = Class.forName("net.kyori.adventure.text.Component");
            Class<?> gson =
                    Class.forName(
                            "net.kyori.adventure.text.serializer.gson.GsonComponentSerializer");
            serializer = gson.getMethod("gson").invoke(null);
            deserialize =
                    Class.forName("net.kyori.adventure.text.serializer.ComponentSerializer")
                            .getMethod("deserialize", Object.class);
            prefix = Team.class.getMethod("prefix", component);
            prefixValue = Team.class.getMethod("prefix");
            title = org.bukkit.scoreboard.Objective.class.getMethod("displayName", component);
            titleValue = org.bukkit.scoreboard.Objective.class.getMethod("displayName");
            Class<?> numbers = Class.forName("io.papermc.paper.scoreboard.numbers.NumberFormat");
            org.bukkit.scoreboard.Objective.class.getMethod("numberFormat", numbers);
        } catch (ReflectiveOperationException | LinkageError unsupported) {
            serializer = null;
            failureReason = unsupported.toString();
        }
    }

    private PanelHud() {}

    public static boolean available() {
        return serializer != null && !ADVANCES.isEmpty();
    }

    public static String unavailableReason() {
        return failureReason;
    }

    public static void disable() {
        serializer = null;
        COMPONENTS.clear();
    }

    public static int advance(int cp) {
        return ADVANCES.getOrDefault(cp, 9);
    }

    private static Map<Integer, Integer> load() {
        try (InputStream input =
                PanelHud.class.getResourceAsStream("/ui/panel-font-metrics.json")) {
            if (input == null) return Collections.emptyMap();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = input.read(buffer)) != -1) out.write(buffer, 0, n);
            ConfigurationSection section =
                    StrictYaml.parse(new String(out.toByteArray(), StandardCharsets.UTF_8))
                            .getConfigurationSection("advances");
            Map<Integer, Integer> result = new HashMap<>();
            for (String key : section.getKeys(false))
                result.put(Integer.parseInt(key), section.getInt(key));
            return result;
        } catch (Exception | LinkageError failure) {
            failureReason = failure.toString();
            return Collections.emptyMap();
        }
    }

    public static String space(int amount) {
        if (Math.abs(amount) > 1023)
            throw new IllegalArgumentException("HUD shift outside glyph range");
        StringBuilder text = new StringBuilder();
        int value = Math.abs(amount), base = amount < 0 ? 0xe510 : 0xe500;
        for (int bit = 9; bit >= 0; bit--)
            if ((value & (1 << bit)) != 0) text.append((char) (base + bit));
        return text.toString();
    }

    public static int width(String text) {
        int width = 0;
        boolean bold = false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '§' && i < text.length()) {
                char code = Character.toLowerCase(text.charAt(i++));
                if (code == 'l') bold = true;
                else if (code == 'r' || "0123456789abcdef".indexOf(code) >= 0) bold = false;
                continue;
            }
            int advance = advance(cp);
            width += advance + (bold && advance > 0 ? 1 : 0);
        }
        return width;
    }

    public static String row(String text, int sprite, int finalWidth) {
        int content = width(text);
        return "§r"
                + space(-LEFT)
                + "§f"
                + (char) sprite
                + "§r"
                + space(-BACKGROUND)
                + "§f  "
                + text
                + "§r"
                + space(LEFT - 8 - content + finalWidth);
    }

    /** Dark inks retain the color meaning of old formatting codes on a light paper surface. */
    public static String paperText(String text) {
        String[] inks = {
            "18130e", "1b2c48", "214025", "1c4545", "5f281f", "4b314d", "573a18", "4a3e31",
            "3a2e22", "233f5a", "264728", "1d4847", "6b2c23", "563656", "5c471e", "231b16"
        };
        StringBuilder out =
                new StringBuilder(net.md_5.bungee.api.ChatColor.of("#30261e").toString());
        for (int i = 0; i < text.length(); i++) {
            char cp = text.charAt(i);
            if (cp == '§' && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(++i));
                int color = "0123456789abcdef".indexOf(code);
                // Preserve an explicit hex color as a unit rather than rewriting its six digits.
                if (code == 'x' && i + 12 < text.length()) {
                    out.append('§').append(code).append(text, i + 1, i + 13);
                    i += 12;
                } else if (color >= 0)
                    out.append(net.md_5.bungee.api.ChatColor.of("#" + inks[color]));
                else if (code == 'r')
                    out.append("§r").append(net.md_5.bungee.api.ChatColor.of("#30261e"));
                else out.append('§').append(code);
            } else out.append(cp);
        }
        return out.toString();
    }

    public static String crop(String text, int maxWidth) {
        String plain =
                org.bukkit.ChatColor.stripColor(
                        org.bukkit.ChatColor.translateAlternateColorCodes('&', text));
        StringBuilder line = new StringBuilder();
        for (int cp : plain.codePoints().toArray()) {
            if (Character.isISOControl(cp)) cp = ' ';
            String next = new String(Character.toChars(cp));
            if (width(line + next) > maxWidth) {
                if (width(line + "…") <= maxWidth) line.append('…');
                break;
            }
            line.append(next);
        }
        return line.toString();
    }

    private static Object component(String text) throws ReflectiveOperationException {
        return component(text, false);
    }

    private static Object component(String text, boolean paper)
            throws ReflectiveOperationException {
        String font = paper ? "voidrift:panel_hud_paper" : "voidrift:panel_hud";
        String key = font + ":" + text;
        Object cached = COMPONENTS.get(key);
        if (cached != null) return cached;
        TextComponent root = new TextComponent();
        root.setFont(font);
        for (BaseComponent part : TextComponent.fromLegacyText(text)) {
            part.setFont(font);
            part.setBold(part.isBold());
            part.setItalic(part.isItalic());
            root.addExtra(part);
        }
        Object value = deserialize.invoke(serializer, ComponentSerializer.toString(root));
        COMPONENTS.put(key, value);
        return value;
    }

    public static void title(org.bukkit.scoreboard.Objective objective, String text)
            throws ReflectiveOperationException {
        title(objective, text, false);
    }

    public static void title(org.bukkit.scoreboard.Objective objective, String text, boolean paper)
            throws ReflectiveOperationException {
        title(objective, text, paper, 0, 1);
    }

    public static void title(
            org.bukkit.scoreboard.Objective objective,
            String text,
            boolean paper,
            int page,
            int total)
            throws ReflectiveOperationException {
        String ink = caption(text, page, total);
        Object value = component(row(paper ? paperText(ink) : ink, 0xe460, 8), paper);
        if (!value.equals(titleValue.invoke(objective))) title.invoke(objective, value);
    }

    public static String caption(String text, int page, int total) {
        String suffix = total > 1 ? "§r§7 " + (page + 1) + "/" + total : "";
        int available = 132 - width(suffix), budget = available;
        String label = crop(StagePanel.crop(text, 22), budget);
        while (width("§6§l" + label) > available && budget > 0) label = crop(text, --budget);
        return "§6§l" + label + suffix;
    }

    public static void row(Team team, String text, int sprite) throws ReflectiveOperationException {
        row(team, text, sprite, false);
    }

    public static void row(Team team, String text, int sprite, boolean paper)
            throws ReflectiveOperationException {
        Object value = component(row(paper ? paperText(text) : text, sprite, 0), paper);
        if (!value.equals(prefixValue.invoke(team))) prefix.invoke(team, value);
    }
}
