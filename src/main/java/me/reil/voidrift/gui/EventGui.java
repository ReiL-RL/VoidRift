package me.reil.voidrift.gui;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.event.EventDefinition;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * GUI menu showing all event definitions.
 * Info menu: display is configurable in config.yml.
 */
public final class EventGui implements Listener {

    private final VoidRiftPlugin plugin;
    private String guiTitle;

    public EventGui(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        this.guiTitle = plugin.getConfig().getString("gui.title", plugin.getLang().msg("messages.gui.title"));
    }

    public void open(Player player) {
        this.guiTitle = plugin.getConfig().getString("gui.title", plugin.getLang().msg("messages.gui.title"));
        Collection<EventDefinition> defs = plugin.getEventManager().getDefinitions();
        int configuredSize = plugin.getConfig().getInt("gui.size", 0);
        int size = configuredSize > 0 ? configuredSize : Math.max(9, ((defs.size() / 9) + 1) * 9);
        size = Math.max(9, Math.min(54, ((size + 8) / 9) * 9));
        if (size > 54) size = 54;

        Inventory inv = Bukkit.createInventory(null, size, guiTitle);

        int slot = plugin.getConfig().getInt("gui.first-slot", 0);
        for (EventDefinition def : defs) {
            if (!def.isEnabled()) continue;
            if (slot >= size) break;
            ActiveEvent active = plugin.getEventManager().getActiveEvent(def.getId());
            boolean isActive = active != null && !active.isFinished();

            Material mat = parseMaterial(isActive
                    ? plugin.getConfig().getString("gui.items.active.material", "ENDER_EYE")
                    : plugin.getConfig().getString("gui.items.inactive.material", "ENDER_PEARL"),
                    isActive ? Material.ENDER_EYE : Material.ENDER_PEARL);
            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                Map<String, String> vars = buildPlaceholders(def, active, isActive);
                String nameFormat = plugin.getConfig().getString(isActive
                        ? "gui.items.active.name"
                        : "gui.items.inactive.name", "{name}");
                meta.setDisplayName(color(apply(nameFormat, vars)));

                List<String> configuredLore = plugin.getConfig().getStringList(isActive
                        ? "gui.items.active.lore"
                        : "gui.items.inactive.lore");
                List<String> lore = new ArrayList<String>();
                if (!configuredLore.isEmpty()) {
                    for (String line : configuredLore) {
                        lore.add(color(apply(line, vars)));
                    }
                } else {
                    lore.add(ChatColor.GRAY + def.getDescription());
                    lore.add("");
                    lore.add(vars.get("status"));
                    if (isActive) {
                        lore.add(plugin.getLang().msg("messages.gui.players", vars));
                        lore.add(plugin.getLang().msg("messages.gui.time-remaining", vars));
                    }
                    lore.add("");
                    lore.add(vars.get("hint"));
                }
                /*
                if (isActive) {
                    lore.add(plugin.getLang().msg("messages.gui.status-active"));
                    Map<String, String> pv = new HashMap<String, String>();
                    pv.put("count", active.getParticipants().size() + "/" + def.getMaxPlayers());
                    lore.add(plugin.getLang().msg("messages.gui.players", pv));
                    Map<String, String> tv = new HashMap<String, String>();
                    tv.put("time", formatTime(active.getRemainingSeconds()));
                    lore.add(plugin.getLang().msg("messages.gui.time-remaining", tv));
                } else {
                    lore.add(plugin.getLang().msg("messages.gui.status-inactive"));
                }
                lore.add("");
                String hintKey = plugin.getConfig().getBoolean("commands.join-enabled", true)
                        ? "messages.gui.enter-active"
                        : "messages.gui.enter-via-portal";
                lore.add(plugin.getLang().msg(hintKey));
                */
                meta.setLore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(slot, item);
            slot++;
        }

        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getView().getTitle().equals(guiTitle)) {
            event.setCancelled(true);
        }
    }

    private String formatTime(long seconds) {
        long m = seconds / 60;
        long s = seconds % 60;
        return String.format("%d:%02d", m, s);
    }

    private Material parseMaterial(String value, Material fallback) {
        if (value == null || value.trim().isEmpty()) return fallback;
        try {
            return Material.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private Map<String, String> buildPlaceholders(EventDefinition def, ActiveEvent active, boolean activeNow) {
        Map<String, String> vars = new HashMap<String, String>();
        vars.put("id", def.getId());
        vars.put("name", def.getDisplayName());
        vars.put("description", def.getDescription() == null ? "" : def.getDescription());
        vars.put("type", def.getType().name());
        vars.put("arena", def.getArenaId() == null ? "-" : def.getArenaId());
        vars.put("max_players", String.valueOf(def.getMaxPlayers()));
        vars.put("players", activeNow ? (active.getParticipants().size() + "/" + def.getMaxPlayers()) : "0/" + def.getMaxPlayers());
        vars.put("time", activeNow ? formatTime(active.getRemainingSeconds()) : "-");
        vars.put("status", activeNow
                ? plugin.getLang().msg("messages.gui.status-active")
                : plugin.getLang().msg("messages.gui.status-inactive"));
        String exitKey;
        if (!def.isExitRequired()) {
            exitKey = "messages.gui.exit-hard";
        } else if (def.isExitOpensOnComplete()) {
            exitKey = "messages.gui.exit-after-objective";
        } else {
            exitKey = "messages.gui.exit-open";
        }
        vars.put("exit", plugin.getLang().msg(exitKey));
        String hintKey = plugin.getConfig().getBoolean("commands.join-enabled", true)
                ? "messages.gui.enter-active"
                : "messages.gui.enter-via-portal";
        vars.put("hint", plugin.getLang().msg(hintKey));
        return vars;
    }

    private String apply(String text, Map<String, String> vars) {
        String result = text == null ? "" : text;
        for (Map.Entry<String, String> entry : vars.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return result;
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }
}
