package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.config.*;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.journal.*;
import me.reil.voidrift.navigation.NavigationRibbon;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

import javax.imageio.ImageIO;

public class JournalNavigationTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void actualJournalOnlyOpensAnOwnedFoundRecordAndCountsItsReadGoal() throws Exception {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
            when(plugin.getDataFolder()).thenReturn(temp.getRoot());
            Player player = mock(Player.class);
            UUID id = UUID.randomUUID();
            when(player.getUniqueId()).thenReturn(id);
            ActiveEvent active = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
            when(active.getDefinition().getId()).thenReturn("city");
            when(active.getStartedAt()).thenReturn(10L);
            when(active.isParticipant(id)).thenReturn(true);
            when(plugin.getEventManager().getActiveEvent("city")).thenReturn(active);
            BookMeta meta = mock(BookMeta.class, RETURNS_DEEP_STUBS);
            try (EventJournal journal = new EventJournal(plugin);
                    MockedConstruction<ItemStack> items =
                            mockConstruction(
                                    ItemStack.class,
                                    (item, context) -> when(item.getItemMeta()).thenReturn(meta))) {
                assertTrue(
                        journal.discover(
                                active,
                                player,
                                "book_note",
                                "Записка",
                                Collections.singletonList("Найденная подсказка")));
                journal.open(player, "city", "book_note", 1);
                verify(player).openBook(any(ItemStack.class));
                verify(plugin.getHintBooks()).markRead(active, id, "note");
                journal.open(player, "city", "book_unseen", 1);
                verify(player, times(1)).openBook(any(ItemStack.class));
                Player stranger = mock(Player.class);
                when(stranger.getUniqueId()).thenReturn(UUID.randomUUID());
                journal.open(stranger, "city", "book_note", 1);
                verify(stranger, never()).openBook(any(ItemStack.class));
            }
        }
    }

    @Test
    public void notesArePrivateRunScopedDurableAndNeverRevealUnfoundIds() throws Exception {
        File file = new File(temp.getRoot(), "hints.db");
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        try (JournalStore store = new JournalStore(file)) {
            assertTrue(store.entries(first, "city", 100).isEmpty());
            store.discover(
                    first,
                    "city",
                    100,
                    new JournalStore.Entry(
                            "book_journal",
                            "Журнал",
                            Arrays.asList("Первая страница", "Вторая страница")));
            assertEquals(1, store.entries(first, "city", 100).size());
            assertTrue(store.entries(second, "city", 100).isEmpty());
            assertTrue(store.entries(first, "city", 101).isEmpty());
            assertTrue(store.entries(first, "port", 100).isEmpty());
            store.discover(
                    first,
                    "city",
                    100,
                    new JournalStore.Entry(
                            "book_journal", "Журнал", Arrays.asList("Уточнённая подсказка")));
            assertEquals(1, store.entries(first, "city", 100).size());
        }
        try (JournalStore store = new JournalStore(file)) {
            assertEquals(
                    "Уточнённая подсказка", store.entries(first, "city", 100).get(0).pages.get(0));
            assertEquals(100, store.latestRun(first, "city"));
            assertEquals(Collections.singletonList("city"), store.events(first));
            assertTrue(store.events(second).isEmpty());
        }
    }

    @Test
    public void longCyrillicHintsAndSupplementaryCharactersArePaginatedWithoutClipping() {
        String text = String.join("", Collections.nCopies(100, "Длиннаяподсказка😀"));
        List<String> pages = JournalPages.paginate("Заголовок", Collections.singletonList(text));
        assertTrue(pages.size() > 1);
        for (String page : pages) assertTrue(page.split("\n", -1).length <= 13);
        String joined = String.join("", pages).replace(" ", "").replace("\n", "");
        assertEquals("Заголовок" + text, joined);
    }

    @Test
    public void directionIsRelativeToViewAndWrapsAtNorthAndSupportsPlainFallback() {
        assertEquals(0, NavigationRibbon.relative(0, 0, 10), 0.001);
        assertEquals(-90, NavigationRibbon.relative(0, 10, 0), 0.001);
        assertEquals(90, NavigationRibbon.relative(0, -10, 0), 0.001);
        assertEquals(0, NavigationRibbon.relative(180, 0, -10), 0.001);
        assertEquals(1, NavigationRibbon.relative(359, 0, 10), 0.001);
        String packed = NavigationRibbon.title(0, 0, 0, 10, true);
        assertTrue(packed.contains("\ue423"));
        assertTrue(packed.endsWith("10 м"));
        String plain = NavigationRibbon.title(0, 0, 0, 10, false);
        assertFalse(plain.contains("\ue423"));
        assertTrue(plain.contains("◆"));
        assertTrue(NavigationRibbon.title(0, 0, 0, -10, true).contains("\ue425"));
    }

    @Test
    public void malformedEditorModesAreRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> EventOptions.validate(StrictYaml.parse("navigation-mode: TELEPATHY\n")));
        assertThrows(
                IllegalArgumentException.class,
                () -> EventOptions.validate(StrictYaml.parse("hint-display: EVERYTHING\n")));
        EventOptions.validate(StrictYaml.parse("navigation-mode: HUD\nhint-display: JOURNAL\n"));
    }

    @Test
    public void packHasDedicatedUiFontsAndDoesNotReplaceGlobalBookTextures() throws Exception {
        try (ZipFile pack = new ZipFile("src/main/resources/models-resourcepack.zip")) {
            assertNotNull(pack.getEntry("assets/voidrift/font/journal.json"));
            assertNotNull(pack.getEntry("assets/voidrift/font/navigation.json"));
            assertEquals(
                    112,
                    ImageIO.read(
                                    pack.getInputStream(
                                            pack.getEntry(
                                                    "assets/voidrift/textures/gui/journal_page.png")))
                            .getWidth());
            String json =
                    new String(
                            read(
                                    pack.getInputStream(
                                            pack.getEntry("assets/voidrift/font/journal.json"))),
                            StandardCharsets.UTF_8);
            assertTrue(json.contains("-113"));
            assertNull(pack.getEntry("assets/minecraft/textures/gui/book.png"));
        }
    }

    private byte[] read(InputStream input) throws Exception {
        try (InputStream in = input;
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }
}
