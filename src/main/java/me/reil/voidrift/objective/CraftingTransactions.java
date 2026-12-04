package me.reil.voidrift.objective;

import org.bukkit.Material;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.inventory.*;

import java.util.*;
import java.util.function.*;

/** Count committed recipe executions, including shift crafting and multi-item recipe output. */
public final class CraftingTransactions {
    private final Map<Inventory, Pending> pending = new IdentityHashMap<>();
    private final Consumer<Runnable> nextTick;

    public CraftingTransactions(Consumer<Runnable> nextTick) {
        this.nextTick = nextTick;
    }

    public void record(CraftItemEvent event, BiConsumer<ItemStack, Integer> accepted) {
        CraftingInventory inventory = event.getInventory();
        flush(inventory);
        InventoryAction action = event.getAction();
        if (event.isCancelled()
                || action == InventoryAction.NOTHING
                || action == InventoryAction.CLONE_STACK
                || action == InventoryAction.UNKNOWN) return;
        ItemStack result = inventory.getResult();
        if (empty(result)) return;
        ItemStack[] matrix = inventory.getMatrix();
        ItemStack[] before = new ItemStack[matrix.length];
        for (int i = 0; i < matrix.length; i++)
            before[i] = empty(matrix[i]) ? null : matrix[i].clone();
        Pending take = new Pending(event, before, result.clone(), accepted);
        pending.put(inventory, take);
        nextTick.accept(
                () -> {
                    if (pending.get(inventory) == take) flush(inventory);
                });
    }

    /** Settle before another click/drag or before closing returns ingredients to the player. */
    public void flush(Inventory inventory) {
        Pending take = pending.remove(inventory);
        if (take == null || take.event.isCancelled()) return;
        ItemStack[] after = ((CraftingInventory) inventory).getMatrix();
        int operations = Integer.MAX_VALUE;
        for (int i = 0; i < take.before.length; i++) {
            ItemStack ingredient = take.before[i];
            if (ingredient == null) continue;
            ItemStack remaining = i < after.length ? after[i] : null;
            int amount =
                    !empty(remaining) && ingredient.isSimilar(remaining)
                            ? remaining.getAmount()
                            : 0;
            int consumed = Math.max(0, ingredient.getAmount() - amount);
            // Special vanilla recipes may retain a source map/book/banner as a catalyst.
            if (consumed == 0 && take.event.getRecipe() instanceof ComplexRecipe) continue;
            operations = Math.min(operations, consumed);
        }
        if (operations == Integer.MAX_VALUE || operations == 0) return;
        if (!take.event.isShiftClick()) operations = Math.min(operations, 1);
        int amount = (int) Math.min(Integer.MAX_VALUE, (long) operations * take.result.getAmount());
        if (amount > 0) take.accepted.accept(take.result, amount);
    }

    private static boolean empty(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getAmount() <= 0;
    }

    private static final class Pending {
        final CraftItemEvent event;
        final ItemStack[] before;
        final ItemStack result;
        final BiConsumer<ItemStack, Integer> accepted;

        Pending(
                CraftItemEvent event,
                ItemStack[] before,
                ItemStack result,
                BiConsumer<ItemStack, Integer> accepted) {
            this.event = event;
            this.before = before;
            this.result = result;
            this.accepted = accepted;
        }
    }
}
