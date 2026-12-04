package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.objective.CraftingTransactions;

import org.bukkit.Material;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.junit.Test;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public class CraftingTransactionsTest {
    private ItemStack stack(Material material, int amount) {
        ItemStack item = mock(ItemStack.class);
        when(item.getType()).thenReturn(material);
        when(item.getAmount()).thenReturn(amount);
        when(item.clone()).thenReturn(item);
        when(item.isSimilar(any(ItemStack.class)))
                .thenAnswer(call -> ((ItemStack) call.getArgument(0)).getType() == material);
        return item;
    }

    private final class Craft {
        final List<Runnable> tasks = new ArrayList<>();
        final List<Integer> amounts = new ArrayList<>();
        final CraftingTransactions transactions = new CraftingTransactions(tasks::add);
        final CraftingInventory inventory = mock(CraftingInventory.class);
        final AtomicReference<ItemStack[]> matrix = new AtomicReference<>();

        Craft(int available, int output) {
            matrix.set(
                    new ItemStack[] {
                        stack(Material.REDSTONE, available), stack(Material.STICK, available)
                    });
            when(inventory.getMatrix()).thenAnswer(call -> matrix.get());
            ItemStack result = stack(Material.REDSTONE_TORCH, output);
            when(inventory.getResult()).thenReturn(result);
        }

        CraftItemEvent take(boolean shift) {
            CraftItemEvent event = mock(CraftItemEvent.class);
            when(event.getInventory()).thenReturn(inventory);
            when(event.getAction())
                    .thenReturn(
                            shift
                                    ? InventoryAction.MOVE_TO_OTHER_INVENTORY
                                    : InventoryAction.PICKUP_ALL);
            when(event.isShiftClick()).thenReturn(shift);
            transactions.record(event, (item, amount) -> amounts.add(amount));
            return event;
        }

        void remaining(int count) {
            matrix.set(
                    count == 0
                            ? new ItemStack[2]
                            : new ItemStack[] {
                                stack(Material.REDSTONE, count), stack(Material.STICK, count)
                            });
        }

        void settle() {
            tasks.forEach(Runnable::run);
        }
    }

    @Test
    public void shiftCraftOfThreeCountsThreeItems() {
        Craft craft = new Craft(3, 1);
        craft.take(true);
        craft.remaining(0);
        assertTrue(craft.amounts.isEmpty());
        craft.settle();
        assertEquals(Collections.singletonList(3), craft.amounts);
    }

    @Test
    public void outputStackSizeMultipliesActualRecipeExecutions() {
        Craft craft = new Craft(8, 4);
        craft.take(true);
        craft.remaining(6);
        craft.settle();
        assertEquals(Collections.singletonList(8), craft.amounts);
    }

    @Test
    public void ordinaryCraftCountsTheWholeRecipeResult() {
        Craft craft = new Craft(8, 4);
        craft.take(false);
        craft.remaining(7);
        craft.settle();
        assertEquals(Collections.singletonList(4), craft.amounts);
    }

    @Test
    public void failedShiftIntoFullInventoryCountsNothing() {
        Craft craft = new Craft(64, 1);
        craft.take(true);
        craft.settle();
        assertTrue(craft.amounts.isEmpty());
    }

    @Test
    public void cancelledCraftNeverCountsEvenIfAnotherPluginChangesMatrix() {
        Craft craft = new Craft(3, 1);
        CraftItemEvent event = craft.take(true);
        when(event.isCancelled()).thenReturn(true);
        craft.remaining(0);
        craft.settle();
        assertTrue(craft.amounts.isEmpty());
    }

    @Test
    public void rapidClicksBeforeNextTickAreSettledExactlyOnce() {
        Craft craft = new Craft(3, 1);
        craft.take(false);
        craft.remaining(2);
        craft.take(true);
        craft.remaining(0);
        craft.settle();
        craft.settle();
        assertEquals(Arrays.asList(1, 2), craft.amounts);
    }

    @Test
    public void closingGridDoesNotCountReturnedIngredientsAsCraftedItems() {
        Craft craft = new Craft(64, 1);
        craft.take(true);
        craft.remaining(63);
        craft.transactions.flush(craft.inventory);
        craft.remaining(0);
        craft.settle();
        assertEquals(Collections.singletonList(1), craft.amounts);
    }

    @Test
    public void containerRemainderIsAnIngredientConsumedOnce() {
        Craft craft = new Craft(1, 1);
        craft.matrix.set(
                new ItemStack[] {stack(Material.MILK_BUCKET, 1), stack(Material.SUGAR, 4)});
        craft.take(true);
        craft.matrix.set(new ItemStack[] {stack(Material.BUCKET, 1), stack(Material.SUGAR, 3)});
        craft.settle();
        assertEquals(Collections.singletonList(1), craft.amounts);
    }

    @Test
    public void changingOnlyOneIngredientDoesNotConfirmARecipe() {
        Craft craft = new Craft(3, 1);
        craft.take(true);
        craft.matrix.set(new ItemStack[] {null, stack(Material.STICK, 3)});
        craft.settle();
        assertTrue(craft.amounts.isEmpty());
    }

    @Test
    public void specialRecipeCanRetainItsSourceItem() {
        Craft craft = new Craft(3, 1);
        CraftItemEvent event = craft.take(true);
        when(event.getRecipe()).thenReturn(mock(ComplexRecipe.class));
        craft.matrix.set(new ItemStack[] {null, stack(Material.STICK, 3)});
        craft.settle();
        assertEquals(Collections.singletonList(3), craft.amounts);
    }
}
