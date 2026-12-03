package me.reil.voidrift.wizard;

import me.reil.voidrift.config.*;
import me.reil.voidrift.draft.DraftSpec;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.util.*;

/** Unfinished native drafts are isolated from published events and from other administrators. */
public final class NativeDraftLibrary {
    private final File file;

    public NativeDraftLibrary(File folder) {
        file = new File(folder, "native-drafts.yml");
    }

    private YamlConfiguration read() {
        return file.exists() ? StrictYaml.load(file) : new YamlConfiguration();
    }

    private String path(UUID owner, String id) {
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}"))
            throw new IllegalArgumentException(
                    "ID: до 48 символов, строчная латиница, цифры, _ и -.");
        return "workspaces." + owner + ".drafts." + id;
    }

    public Set<String> ids(UUID owner) {
        org.bukkit.configuration.ConfigurationSection section =
                read().getConfigurationSection("workspaces." + owner + ".drafts");
        return section == null
                ? Collections.emptySet()
                : new LinkedHashSet<>(section.getKeys(false));
    }

    public Map<String, Object> load(UUID owner, String id) {
        org.bukkit.configuration.ConfigurationSection section =
                read().getConfigurationSection(path(owner, id));
        if (section == null) throw new IllegalArgumentException("Заготовка не найдена.");
        Map<String, Object> document = DraftSpec.map((Map<?, ?>) DraftSpec.plain(section));
        if (!(document.get("draft") instanceof Map)
                || !(((Map<?, ?>) document.get("draft")).get("event") instanceof Map))
            throw new IllegalArgumentException(
                    "Повреждена заготовка " + id + ". Файл сохранён без изменений.");
        return document;
    }

    public void save(UUID owner, String oldId, String id, Map<String, Object> document)
            throws IOException {
        YamlConfiguration data = read();
        String target = path(owner, id);
        if (oldId == null && data.contains(target))
            throw new IllegalArgumentException("У тебя уже есть заготовка с таким ID.");
        if (oldId != null && !oldId.equals(id) && data.contains(target))
            throw new IllegalArgumentException("У тебя уже есть заготовка с таким ID.");
        boolean replacesOwn = oldId != null && data.contains(path(owner, oldId));
        if (!data.contains(target) && !replacesOwn && ids(owner).size() >= 64)
            throw new IllegalArgumentException(
                    "Сохранено 64 заготовки. Удали ненужную через мастер.");
        data.set(target, document);
        if (oldId != null && !oldId.equals(id)) data.set(path(owner, oldId), null);
        data.set("workspaces." + owner + ".selected", id);
        if (data.saveToString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                > 2 * 1024 * 1024)
            throw new IllegalArgumentException(
                    "Библиотека заготовок превышает 2 МБ. Уменьши размер заготовок перед"
                            + " сохранением.");
        YamlFiles.save(file, data);
    }

    public void delete(UUID owner, String id) throws IOException {
        YamlConfiguration data = read();
        String target = path(owner, id);
        if (!data.contains(target)) throw new IllegalArgumentException("Заготовка не найдена.");
        data.set(target, null);
        String root = "workspaces." + owner;
        if (id.equals(data.getString(root + ".selected"))) data.set(root + ".selected", null);
        YamlFiles.save(file, data);
    }

    public String selected(UUID owner) {
        return read().getString("workspaces." + owner + ".selected", "");
    }
}
