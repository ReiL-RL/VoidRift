package me.reil.voidrift.loot;

import me.reil.voidrift.event.ActiveEvent;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/** Finite receipts bind mob drops to a run; re-dropping an item cannot mint more mob loot. */
public final class LootOrigins {
    private final NamespacedKey key = new NamespacedKey("voidrift", "mob_drop_receipt");
    private final Map<String, Receipt> remaining = new HashMap<>();

    public void mark(ItemStack item, ActiveEvent event) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || item.getAmount() <= 0) return;
        String id = UUID.randomUUID().toString();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        remaining.put(id, new Receipt(event, item.getAmount()));
    }

    public int collect(ItemStack item, ActiveEvent event, int amount) {
        if (amount <= 0 || !item.hasItemMeta()) return 0;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return 0;
        String id = meta.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        Receipt receipt = remaining.get(id);
        if (receipt == null || receipt.event != event) return 0;
        int n = Math.min(amount, receipt.amount);
        receipt.amount -= n;
        if (receipt.amount == 0) remaining.remove(id);
        return n;
    }

    public void end(ActiveEvent event) {
        remaining.values().removeIf(receipt -> receipt.event == event);
    }

    private static final class Receipt {
        final ActiveEvent event;
        int amount;

        Receipt(ActiveEvent event, int amount) {
            this.event = event;
            this.amount = amount;
        }
    }
}
