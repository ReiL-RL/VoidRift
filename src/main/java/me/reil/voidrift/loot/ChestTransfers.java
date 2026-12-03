package me.reil.voidrift.loot;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.function.*;

/** Count confirmed removals, not clicks, drops, creative clones or failed shift transfers. */
public final class ChestTransfers {
    private final Map<Inventory, Map<Integer, Take>> pending = new IdentityHashMap<>();
    private final Consumer<Runnable> nextTick;

    public ChestTransfers(Consumer<Runnable> nextTick) {
        this.nextTick = nextTick;
    }

    public void record(Inventory inventory, int slot, BiConsumer<ItemStack, Integer> accepted) {
        Map<Integer, Take> slots = pending.get(inventory);
        Take previous = slots == null ? null : slots.get(slot);
        // A second click sees the first click's committed result. Settle it before
        // capturing another baseline, including when two players share a chest.
        if (previous != null) settle(inventory, slot, previous);
        ItemStack current = inventory.getItem(slot);
        if (current == null || current.getType() == Material.AIR) return;
        Take take = new Take(current.clone(), accepted);
        pending.computeIfAbsent(inventory, key -> new HashMap<>()).put(slot, take);
        nextTick.accept(() -> settle(inventory, slot, take));
    }

    private void settle(Inventory inventory, int slot, Take take) {
        Map<Integer, Take> slots = pending.get(inventory);
        if (slots == null || slots.get(slot) != take) return;
        slots.remove(slot);
        if (slots.isEmpty()) pending.remove(inventory);
        ItemStack after = inventory.getItem(slot);
        int remaining = after != null && take.before.isSimilar(after) ? after.getAmount() : 0;
        int removed = Math.max(0, take.before.getAmount() - remaining);
        if (removed > 0) take.accepted.accept(take.before, removed);
    }

    private static final class Take {
        final ItemStack before;
        final BiConsumer<ItemStack, Integer> accepted;

        Take(ItemStack before, BiConsumer<ItemStack, Integer> accepted) {
            this.before = before;
            this.accepted = accepted;
        }
    }
}
