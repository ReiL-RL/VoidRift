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
    private static Method prefixValue;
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
        Object cached = COMPONENTS.get(text);
        if (cached != null) return cached;
        TextComponent root = new TextComponent();
        root.setFont("voidrift:panel_hud");
        for (BaseComponent part : TextComponent.fromLegacyText(text)) {
            part.setFont("voidrift:panel_hud");
            part.setBold(part.isBold());
            part.setItalic(part.isItalic());
            root.addExtra(part);
        }
        Object value = deserialize.invoke(serializer, ComponentSerializer.toString(root));
        COMPONENTS.put(text, value);
        return value;
    }

    public static void title(org.bukkit.scoreboard.Objective objective, String text)
            throws ReflectiveOperationException {
        title.invoke(
                objective,
                component(row("§6§l" + crop(StagePanel.crop(text, 22), 110), 0xe460, 8)));
    }

    public static void row(Team team, String text, int sprite) throws ReflectiveOperationException {
        Object value = component(row(text, sprite, 0));
        if (!value.equals(prefixValue.invoke(team))) prefix.invoke(team, value);
    }
}
