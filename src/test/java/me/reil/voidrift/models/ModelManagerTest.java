package me.reil.voidrift.models;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import me.reil.voidrift.VoidRiftPlugin;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

public class ModelManagerTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private MockedStatic<Bukkit> bukkit;private VoidRiftPlugin plugin;private ModelManager manager;
    @Before public void setup()throws Exception {
        bukkit=mockStatic(Bukkit.class);bukkit.when(Bukkit::getPluginManager).thenReturn(mock(org.bukkit.plugin.PluginManager.class));bukkit.when(Bukkit::getWorlds).thenReturn(Collections.emptyList());
        ItemFactory factory=mock(ItemFactory.class);bukkit.when(Bukkit::getItemFactory).thenReturn(factory);
        when(factory.getItemMeta(any(Material.class))).thenAnswer(a->{ItemMeta meta=mock(ItemMeta.class);when(meta.clone()).thenReturn(meta);return meta;});
        when(factory.isApplicable(any(ItemMeta.class),any(Material.class))).thenReturn(true);
        when(factory.asMetaFor(any(ItemMeta.class),any(Material.class))).thenAnswer(a->a.getArgument(0));
        when(factory.updateMaterial(any(ItemMeta.class),any(Material.class))).thenAnswer(a->a.getArgument(1));
        plugin=mock(VoidRiftPlugin.class);when(plugin.getDataFolder()).thenReturn(temp.getRoot());when(plugin.getName()).thenReturn("SopCustomBlocks");when(plugin.isEnabled()).thenReturn(true);when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
        Files.write(temp.getRoot().toPath().resolve("models.yml"),"models:\n  test:\n    name: Test chest\n    parts:\n      body:\n        material: CHEST\n".getBytes(StandardCharsets.UTF_8));
        manager=new ModelManager(plugin);
    }
    @After public void close(){if(manager!=null)manager.close();bukkit.close();}
    @Test public void invalidChangesLeaveTheWorkingFileAndDefinitionsUntouched()throws Exception {
        Path file=temp.getRoot().toPath().resolve("models.yml");byte[] before=Files.readAllBytes(file);
        assertThrows(IllegalArgumentException.class,()->manager.update("test","parts.body.closed.scale-x",Double.NaN));
        assertArrayEquals(before,Files.readAllBytes(file));assertEquals(1,manager.definition("test").parts.size());
        assertEquals(1,Objects.requireNonNull(temp.getRoot().list()).length);
    }
    @Test public void externalChangesRequireReloadRatherThanOverwritingTheAdministrator()throws Exception {
        Path file=temp.getRoot().toPath().resolve("models.yml");String changed=new String(Files.readAllBytes(file),StandardCharsets.UTF_8).replace("Test chest","External name");Files.write(file,changed.getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class,()->manager.update("test","name","GUI name"));
        assertEquals(changed,new String(Files.readAllBytes(file),StandardCharsets.UTF_8));
        manager.reload();assertEquals("External name",manager.name("test"));manager.update("test","name","Confirmed name");assertEquals("Confirmed name",manager.name("test"));
    }
    @Test public void newPartsAndOpeningPosesSurviveReloadWithoutAnyWorldChanges()throws Exception {
        manager.create("rare");manager.addPart("rare","lid");manager.update("rare","parts.lid.open.rotation-x",95);
        manager.reload();assertTrue(manager.ids().contains("rare"));assertEquals(95,manager.definition("rare").parts.get(1).open.rx,0);
        assertThrows(IllegalArgumentException.class,()->manager.create("rare"));manager.removePart("rare","lid");assertThrows(IllegalArgumentException.class,()->manager.removePart("rare","body"));
        assertFalse(Files.exists(temp.getRoot().toPath().resolve("models-placed.yml")));
    }
    @Test public void copiedModelsHaveIndependentPartsAndTheOriginalIsPreserved()throws Exception {
        manager.copy("test","legendary");manager.update("legendary","parts.body.open.rotation-x",90);
        assertEquals(0,manager.definition("test").parts.get(0).open.rx,0);
        assertEquals(90,manager.definition("legendary").parts.get(0).open.rx,0);
        manager.reload();assertEquals(90,manager.definition("legendary").parts.get(0).open.rx,0);
    }
    @Test public void modelMenuIsPrivateAndShiftClicksCannotTakeItsItems() {
        Inventory inventory=mock(Inventory.class);final InventoryHolder[] holder={null};
        bukkit.when(()->Bukkit.createInventory(any(InventoryHolder.class),eq(54),anyString())).thenAnswer(a->{holder[0]=a.getArgument(0);return inventory;});when(inventory.getHolder()).thenAnswer(a->holder[0]);
        Player player=mock(Player.class);when(player.getUniqueId()).thenReturn(UUID.randomUUID());when(player.hasPermission("voidrift.admin")).thenReturn(true);
        ModelEditor editor=new ModelEditor(plugin,manager);editor.home(player);verify(player).openInventory(inventory);verify(player,never()).getInventory();
        InventoryView view=mock(InventoryView.class);when(view.getTopInventory()).thenReturn(inventory);InventoryClickEvent click=mock(InventoryClickEvent.class);when(click.getView()).thenReturn(view);when(click.getWhoClicked()).thenReturn(player);when(click.getClick()).thenReturn(ClickType.SHIFT_LEFT);editor.click(click);verify(click).setCancelled(true);
    }
}
