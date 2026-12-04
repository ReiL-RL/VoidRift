package me.reil.voidrift.config;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Restores bundled explanations after Bukkit serializes editable configuration files. */
public final class ConfigDocumentation {
    private static final Set<String> FILES =
            new HashSet<>(
                    Arrays.asList(
                            "config.yml",
                            "events.yml",
                            "arenas.yml",
                            "portals.yml",
                            "zones.yml",
                            "lang.yml",
                            "models.yml"));
    private static final Pattern KEY = Pattern.compile("^( *)([A-Za-z0-9_-]+):(?:\\s.*)?$");

    private ConfigDocumentation() {}

    public static String annotate(String name, String text) throws IOException {
        if (!FILES.contains(name)) return text;
        String template;
        try (InputStream input = ConfigDocumentation.class.getResourceAsStream("/" + name)) {
            if (input == null) return text;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            template = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
        Map<String, String> comments = new LinkedHashMap<>();
        // Commented examples double as a documentation template for arbitrary registry IDs.
        StringBuilder examples = new StringBuilder();
        for (String line : template.split("\\r?\\n"))
            examples.append(line.startsWith("# ") ? line.substring(2) : "").append('\n');
        collect(examples.toString(), comments, true, null);
        collect(template, comments, false, null);
        StringBuilder result = new StringBuilder();
        collect(text, comments, false, result);
        String documented = result.toString();
        if (!values(text).equals(values(documented)))
            throw new IOException("Documentation changed YAML values: " + name);
        return documented;
    }

    private static Map<String, Object> values(String text) {
        Map<String, Object> values = new LinkedHashMap<>(StrictYaml.parse(text).getValues(true));
        values.values()
                .removeIf(value -> value instanceof org.bukkit.configuration.ConfigurationSection);
        return values;
    }

    private static void collect(
            String text, Map<String, String> comments, boolean wildcard, StringBuilder output) {
        TreeMap<Integer, String> parents = new TreeMap<>();
        List<String> pending = new ArrayList<>();
        int scalarIndent = -1;
        for (String line : text.split("\\r?\\n", -1)) {
            if (scalarIndent >= 0) {
                int indent = line.length() - line.replaceFirst("^ +", "").length();
                if (line.trim().isEmpty() || indent > scalarIndent) {
                    if (output != null) output.append(line).append('\n');
                    continue;
                }
                scalarIndent = -1;
            }
            if (line.trim().startsWith("#") || line.trim().isEmpty()) {
                pending.add(line);
                continue;
            }
            Matcher match = KEY.matcher(line);
            if (match.matches()) {
                int indent = match.group(1).length();
                parents.tailMap(indent, true).clear();
                parents.put(indent, match.group(2));
                String path = String.join(".", parents.values());
                String generic =
                        path.replaceFirst("^(events|arenas|models)\\.[^.]+", "$1.*")
                                .replaceFirst("^portals\\.[^.]+\\.[^.]+", "portals.*.*");
                if (output == null) {
                    if (!pending.isEmpty())
                        comments.put(wildcard ? generic : path, String.join("\n", pending));
                } else {
                    String help = comments.get(path);
                    if (help == null) help = comments.get(generic);
                    if (help != null) {
                        for (String comment : help.split("\n")) output.append(comment).append('\n');
                    } else for (String comment : pending) output.append(comment).append('\n');
                }
                if (line.substring(line.indexOf(':') + 1)
                        .trim()
                        .matches("[|>][+-]?[1-9]?(?:\\s+#.*)?")) scalarIndent = indent;
            } else if (output != null) {
                for (String comment : pending) output.append(comment).append('\n');
            }
            pending.clear();
            if (output != null) output.append(line).append('\n');
        }
    }
}
