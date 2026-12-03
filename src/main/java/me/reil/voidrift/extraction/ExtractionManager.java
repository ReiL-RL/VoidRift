package me.reil.voidrift.extraction;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.EventDefinition;
import org.bukkit.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * Creates and validates extraction artifacts.
 */
public final class ExtractionManager {

    private final VoidRiftPlugin plugin;
    private final NamespacedKey artifactKey;
    private final NamespacedKey eventKey;

    public ExtractionManager(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        this.artifactKey = new NamespacedKey(plugin, "extraction_artifact");
        this.eventKey = new NamespacedKey(plugin, "extraction_event");
    }

    public ItemStack createArtifact(EventDefinition def) {
        ItemStack item = new ItemStack(def.getExtractionArtifactMaterial(), 1);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(def.getExtractionArtifactName()));
            List<String> lore = new ArrayList<String>();
            if (def.getExtractionArtifactLore().isEmpty()) {
                lore.add(color("&7Предмет эвакуации события."));
                lore.add(color("&7Выйди через портал выхода, чтобы завершить цель."));
            } else {
                for (String line : def.getExtractionArtifactLore()) {
                    lore.add(color(line));
                }
            }
            lore.add(color("&8VoidRift Artifact: " + def.getId()));
            meta.setLore(lore);

            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(artifactKey, PersistentDataType.STRING, def.getExtractionArtifactTarget());
            pdc.set(eventKey, PersistentDataType.STRING, def.getId());
            item.setItemMeta(meta);
        }
        return item;
    }

    public boolean isArtifact(ItemStack item, EventDefinition def) {
        if (item == null || def == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String eventId = pdc.get(eventKey, PersistentDataType.STRING);
        String target = pdc.get(artifactKey, PersistentDataType.STRING);
        return def.getId().equals(eventId) && def.getExtractionArtifactTarget().equalsIgnoreCase(target);
    }

    public String artifactTarget(EventDefinition def) {
        return def == null ? "artifact" : def.getExtractionArtifactTarget();
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }
}
