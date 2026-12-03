package me.reil.voidrift.wizard;

import me.reil.voidrift.VoidRiftPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.entity.Player;

/**
 * Listens for right-click on wizard items and chat input for setup wizards.
 */
public final class WizardListener implements Listener {

    private final VoidRiftPlugin plugin;

    public WizardListener(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        int slot = player.getInventory().getHeldItemSlot();

        // Portal setup wizard
        if (plugin.getSetupWizard().isInWizard(player.getUniqueId())) {
            boolean handled = plugin.getSetupWizard().handleInteract(player, slot);
            if (handled) event.setCancelled(true);
            return;
        }

        // Rift setup wizard
        if (plugin.getArenaWizard().isInWizard(player.getUniqueId())) {
            boolean handled = plugin.getArenaWizard().handleInteract(player, slot);
            if (handled) event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();

        // Event wizard chat input
        if (plugin.getEventWizard().isInWizard(player.getUniqueId())) {
            event.setCancelled(true);
            final String message = event.getMessage();
            plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    plugin.getEventWizard().handleChat(player, message);
                }
            });
            return;
        }

        // Rift wizard chat input
        if (plugin.getArenaWizard().isAwaitingChat(player.getUniqueId())) {
            event.setCancelled(true);
            final String message = event.getMessage();
            // Run on main thread
            plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    plugin.getArenaWizard().handleChat(player, message);
                }
            });
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (plugin.getSetupWizard().isInWizard(player.getUniqueId())) {
            plugin.getSetupWizard().cancel(player);
        }
        if (plugin.getArenaWizard().isInWizard(player.getUniqueId())) {
            plugin.getArenaWizard().cancel(player);
        }
        if (plugin.getEventWizard().isInWizard(player.getUniqueId())) {
            plugin.getEventWizard().cancel(player);
        }
    }
}
