package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.draft.*;

import org.bukkit.*;
import org.bukkit.boss.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class DraftPositionWizardTest {
    @Test
    public void realItemsAndSelectedSlotAreRestoredAfterSetup() throws Exception {
        UnsafeValues unsafe = mock(UnsafeValues.class);
        bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
        when(unsafe.getDataVersion()).thenReturn(4671);
        when(Bukkit.getItemFactory().getItemMeta(Material.DIAMOND)).thenReturn(null);
        when(unsafe.getMaterial(anyString(), anyInt()))
                .thenAnswer(call -> Material.valueOf(call.getArgument(0)));
        ItemStack original = spy(new ItemStack(Material.DIAMOND, 3));
        doReturn(false).when(original).hasItemMeta();
        doReturn(null).when(original).getItemMeta();
        when(inventory.getItem(2)).thenReturn(original);
        slot.set(5);
        wizard.start(p, "abyss_awakening", null, null);
        clearInvocations(inventory);
        wizard.stop(p);
        org.mockito.ArgumentCaptor<ItemStack> restored =
                org.mockito.ArgumentCaptor.forClass(ItemStack.class);
        verify(inventory).setItem(eq(2), restored.capture());
        assertEquals(Material.DIAMOND, restored.getValue().getType());
        assertEquals(3, restored.getValue().getAmount());
        assertEquals(5, slot.get());
    }

    @Rule public TemporaryFolder temp = new TemporaryFolder();
    MockedStatic<Bukkit> bukkit;
    VoidRiftPlugin plugin;
    Player p;
    DraftRepository repo;
    DraftPositionWizard wizard;
    AtomicInteger slot = new AtomicInteger();
    PlayerInventory inventory;
    World world;

    @Before
    public void setup() throws Exception {
        bukkit = mockStatic(Bukkit.class);
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        p = mock(Player.class);
        when(p.getUniqueId()).thenReturn(UUID.randomUUID());
        when(p.hasPermission("voidrift.admin")).thenReturn(true);
        inventory = mock(PlayerInventory.class);
        when(p.getInventory()).thenReturn(inventory);
        when(inventory.getHeldItemSlot()).thenAnswer(x -> slot.get());
        doAnswer(
                        x -> {
                            slot.set(x.getArgument(0));
                            return null;
                        })
                .when(inventory)
                .setHeldItemSlot(anyInt());
        ItemFactory factory = mock(ItemFactory.class);
        bukkit.when(Bukkit::getItemFactory).thenReturn(factory);
        when(factory.getItemMeta(any(Material.class)))
                .thenAnswer(
                        x -> {
                            ItemMeta meta = mock(ItemMeta.class);
                            when(meta.clone()).thenReturn(meta);
                            return meta;
                        });
        when(factory.isApplicable(any(ItemMeta.class), any(Material.class))).thenReturn(true);
        when(factory.asMetaFor(any(ItemMeta.class), any(Material.class)))
                .thenAnswer(x -> x.getArgument(0));
        when(factory.updateMaterial(any(ItemMeta.class), any(Material.class)))
                .thenAnswer(x -> x.getArgument(1));
        bukkit.when(
                        () ->
                                Bukkit.createBossBar(
                                        anyString(), any(BarColor.class), any(BarStyle.class)))
                .thenReturn(mock(BossBar.class));
        world = mock(World.class);
        when(world.getName()).thenReturn("test");
        when(p.getLocation()).thenReturn(new Location(world, 0, 80, 0));
        repo = new DraftRepository(plugin);
        YamlConfiguration bundle = new YamlConfiguration();
        bundle.load(new File("src/main/resources/examples/abyss_awakening.json"));
        repo.importBundle(bundle, false);
        wizard = new DraftPositionWizard(plugin);
    }

    @After
    public void close() {
        bukkit.close();
    }

    private void click(int at) throws Exception {
        slot.set(at);
        PlayerInteractEvent event = mock(PlayerInteractEvent.class);
        when(event.getPlayer()).thenReturn(p);
        when(event.getHand()).thenReturn(EquipmentSlot.HAND);
        when(event.getAction()).thenReturn(Action.RIGHT_CLICK_AIR);
        wizard.interact(event);
        verify(event).setCancelled(true);
    }

    @Test
    public void savingAndPausingPersistsPointAndRestoresHotbar() throws Exception {
        int before = repo.pending("abyss_awakening").size();
        wizard.start(p, "abyss_awakening", null, null);
        assertTrue(wizard.active(p));
        click(0);
        assertEquals(before - 1, repo.pending("abyss_awakening").size());
        wizard.stop(p);
        assertFalse(wizard.active(p));
        verify(p).saveData();
        YamlConfiguration snapshot =
                YamlConfiguration.loadConfiguration(
                        new File(temp.getRoot(), "position-inventory/" + p.getUniqueId() + ".yml"));
        assertTrue(snapshot.getBoolean("restored"));
        wizard.start(p, "abyss_awakening", null, null);
        assertEquals(before - 1, repo.pending("abyss_awakening").size());
        wizard.stop(p);
    }

    @Test
    public void invalidGeometryDoesNotAdvanceAndPermissionLossRestoresInventory() throws Exception {
        repo.bindNext("abyss_awakening", "arena_min", new Location(world, 0, 80, 0));
        wizard.start(p, "abyss_awakening", null, null);
        int before = repo.pending("abyss_awakening").size();
        click(0);
        assertEquals(before, repo.pending("abyss_awakening").size());
        when(p.hasPermission("voidrift.admin")).thenReturn(false);
        wizard.stop(p);
        assertFalse(wizard.active(p));
    }

    @Test
    public void interruptedSessionRecoversSavedPanelOnJoin() throws Exception {
        wizard.start(p, "abyss_awakening", null, null);
        clearInvocations(inventory);
        DraftPositionWizard restarted = new DraftPositionWizard(plugin);
        PlayerJoinEvent event = mock(PlayerJoinEvent.class);
        when(event.getPlayer()).thenReturn(p);
        restarted.join(event);
        for (int i = 0; i < 9; i++) verify(inventory).setItem(i, null);
        verify(p).saveData();
        assertFalse(restarted.active(p));
    }

    @Test
    public void staleDraftCannotOverwritePositions() throws Exception {
        wizard.start(p, "abyss_awakening", null, null);
        repo.bindNext("abyss_awakening", "arena_min", new Location(world, 5, 80, 5));
        int pending = repo.pending("abyss_awakening").size();
        click(0);
        assertEquals(pending, repo.pending("abyss_awakening").size());
        assertTrue(repo.position("abyss_awakening", "arena_min").contains("5"));
        wizard.stop(p);
    }
}
