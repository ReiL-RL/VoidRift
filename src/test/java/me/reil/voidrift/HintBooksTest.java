package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.loot.*;
import me.reil.voidrift.objective.*;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

import java.util.*;

public class HintBooksTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private MockedStatic<Bukkit> bukkit;
    private VoidRiftPlugin plugin;
    private HintBooks service;

    private Map<String, Object> document() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", "journal");
        data.put("title", "Склад");
        data.put("author", "Капитан");
        data.put("pages", Arrays.asList("Привет, {player}!", "Событие: {event}\nИщи маяк."));
        return data;
    }

    @Before
    public void setup() {
        bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS);
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getName()).thenReturn("VoidRift");
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        service = new HintBooks(plugin);
    }

    @After
    public void close() {
        service.close();
        bukkit.close();
    }

    @Test
    public void repeatKeysDistinguishPlayerRunAttemptAndPermanentClaimsSurviveRestart() {
        UUID player = UUID.randomUUID();
        String forever = HintBooks.claimKey("event", "journal", player, "FOREVER", 1, 1);
        assertEquals(forever, HintBooks.claimKey("event", "journal", player, "FOREVER", 2, 3));
        assertNotEquals(forever, HintBooks.claimKey("other", "journal", player, "FOREVER", 1, 1));
        assertNotEquals(
                forever,
                HintBooks.claimKey("event", "journal", UUID.randomUUID(), "FOREVER", 1, 1));
        assertEquals(
                HintBooks.claimKey("event", "journal", player, "RUN", 1, 1),
                HintBooks.claimKey("event", "journal", player, "RUN", 1, 2));
        assertNotEquals(
                HintBooks.claimKey("event", "journal", player, "PLAYTHROUGH", 1, 1),
                HintBooks.claimKey("event", "journal", player, "PLAYTHROUGH", 1, 2));
        assertTrue(service.reserve(forever, true));
        assertFalse(service.reserve(forever, true));
        assertTrue(service.reserve("temporary", false));
        service.close();
        service = new HintBooks(plugin);
        assertFalse(service.reserve(forever, true));
        assertTrue(service.reserve("temporary", false));
    }

    @Test
    public void malformedBooksAreRejectedBeforePublication() {
        Map<String, Object> data = document();
        new HintBook(data);
        data.put("pages", Collections.emptyList());
        try {
            new HintBook(data);
            fail();
        } catch (IllegalArgumentException expected) {
        }
        data = document();
        data.put("repeat", "EVERY_CLICK");
        try {
            new HintBook(data);
            fail();
        } catch (IllegalArgumentException expected) {
        }
        try {
            new LootEntry(Material.PAPER, 1, 1, 1, "", new HintBook(document()));
            fail();
        } catch (IllegalArgumentException expected) {
        }
        try {
            new LootEntry(Material.WRITTEN_BOOK, 2, 1, 1, "", new HintBook(document()));
            fail();
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void personalBookIsUnclaimedUntilTakenAndOpeningCountsOnlyDuringItsStage() {
        UUID playerId = UUID.randomUUID();
        Player player = mock(Player.class, RETURNS_DEEP_STUBS);
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.getName()).thenReturn("Alex");
        ActiveEvent active = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
        when(active.getDefinition().getId()).thenReturn("event");
        when(active.getDefinition().getDisplayName()).thenReturn("Экспедиция");
        when(active.getStartedAt()).thenReturn(123L);
        when(active.getEntries(playerId)).thenReturn(1);
        when(active.isParticipant(playerId)).thenReturn(true);
        when(plugin.getEventManager().getActiveEvent("event")).thenReturn(active);
        ItemStack item = mock(ItemStack.class);
        BookMeta meta = mock(BookMeta.class, RETURNS_DEEP_STUBS);
        when(item.getType()).thenReturn(Material.WRITTEN_BOOK);
        when(item.hasItemMeta()).thenReturn(true);
        when(item.getItemMeta()).thenReturn(meta);
        when(item.clone()).thenReturn(item);
        Map<NamespacedKey, String> values = new HashMap<>();
        org.bukkit.persistence.PersistentDataContainer container =
                meta.getPersistentDataContainer();
        doAnswer(
                        call -> {
                            values.put(call.getArgument(0), call.getArgument(2));
                            return null;
                        })
                .when(container)
                .set(any(NamespacedKey.class), eq(PersistentDataType.STRING), anyString());
        when(container.get(any(NamespacedKey.class), eq(PersistentDataType.STRING)))
                .thenAnswer(call -> values.get(call.getArgument(0)));
        HintBook book = new HintBook(document());
        assertNotNull(service.prepare(item, book, active, player));
        assertNotNull(service.prepare(item, book, active, player));
        verify(meta, atLeastOnce())
                .setPages(Arrays.asList("Привет, Alex!", "Событие: Экспедиция\nИщи маяк."));

        Inventory top = mock(Inventory.class);
        Location at = mock(Location.class);
        InventoryClickEvent click = mock(InventoryClickEvent.class, RETURNS_DEEP_STUBS);
        when(click.getWhoClicked()).thenReturn(player);
        when(click.getCurrentItem()).thenReturn(item);
        when(click.getClickedInventory()).thenReturn(top);
        when(click.getView().getTopInventory()).thenReturn(top);
        when(click.getAction()).thenReturn(InventoryAction.PICKUP_ALL);
        when(plugin.getLootChestManager().inventoryLocation(top)).thenReturn(at);
        when(plugin.getLootChestManager().isActiveLootChest("event", at)).thenReturn(true);
        when(player.getInventory().firstEmpty()).thenReturn(-1);
        service.take(click);
        verify(player.getInventory(), never()).setItem(anyInt(), any());
        assertNotNull(service.prepare(item, book, active, player));
        when(player.getInventory().firstEmpty()).thenReturn(0);
        service.take(click);
        verify(player.getInventory()).setItem(0, item);
        assertNull(service.prepare(item, book, active, player));
        service.take(click);
        verify(player.getInventory(), times(1)).setItem(0, item);

        PlayerInteractEvent open = mock(PlayerInteractEvent.class);
        when(open.getAction()).thenReturn(Action.RIGHT_CLICK_AIR);
        when(open.getItem()).thenReturn(item);
        when(open.getPlayer()).thenReturn(player);
        when(plugin.getObjectiveTracker().getCurrentObjectives(active, playerId))
                .thenReturn(Collections.emptyList());
        service.open(open);
        verify(plugin.getObjectiveTracker(), never()).onCustom(anyString(), any(), anyString());
        when(plugin.getObjectiveTracker().getCurrentObjectives(active, playerId))
                .thenReturn(
                        Collections.singletonList(
                                new Objective(ObjectiveType.CUSTOM, 1, "book:journal")));
        service.open(open);
        service.open(open);
        verify(plugin.getObjectiveTracker(), times(1)).onCustom("event", playerId, "book:journal");
        when(plugin.getObjectiveTracker().getCurrentObjectives(active, playerId))
                .thenReturn(
                        Collections.singletonList(
                                new Objective(ObjectiveType.CUSTOM, 1, "book:journal")));
        service.open(open);
        verify(plugin.getObjectiveTracker(), times(2)).onCustom("event", playerId, "book:journal");
    }
}
