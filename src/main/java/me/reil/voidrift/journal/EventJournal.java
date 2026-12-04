package me.reil.voidrift.journal;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;

import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.*;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.io.*;
import java.util.*;

/** Resource-pack book UI; only previously discovered entries may be rendered or completed. */
public final class EventJournal implements AutoCloseable {
    private final VoidRiftPlugin plugin;
    private JournalStore store;

    public EventJournal(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        try {
            store = new JournalStore(new File(plugin.getDataFolder(), "hint-books.db"));
        } catch (Exception ex) {
            plugin.getLogger().severe("Journal storage unavailable: " + ex.getMessage());
        }
    }

    public boolean discover(
            ActiveEvent event, Player player, String id, String title, List<String> pages) {
        if (store == null || !event.isParticipant(player.getUniqueId())) return false;
        try {
            store.discover(
                    player.getUniqueId(),
                    event.getDefinition().getId(),
                    event.getStartedAt(),
                    new JournalStore.Entry(id, title, pages));
            return true;
        } catch (Exception ex) {
            plugin.getLogger().warning("Cannot save journal entry: " + ex.getMessage());
            return false;
        }
    }

    public void command(Player player, String[] args) {
        try {
            String event = args.length > 1 ? args[1] : selected(player);
            open(
                    player,
                    event,
                    args.length > 2 ? args[2] : "",
                    args.length > 3 ? Integer.parseInt(args[3]) : 1);
        } catch (Exception ex) {
            player.sendMessage("§cНе удалось открыть дневник. Попробуй /event journal.");
            plugin.getLogger().fine("Journal: " + ex.getMessage());
        }
    }

    private String selected(Player player) throws Exception {
        for (ActiveEvent active : plugin.getEventManager().getActiveEvents())
            if (active.isParticipant(player.getUniqueId())) return active.getDefinition().getId();
        List<String> known =
                store == null ? Collections.emptyList() : store.events(player.getUniqueId());
        return known.isEmpty() ? "" : known.get(0);
    }

    public List<String> completions(Player player, String[] args) {
        if (store == null) return Collections.emptyList();
        try {
            if (args.length == 2) {
                List<String> events = new ArrayList<>(store.events(player.getUniqueId()));
                for (ActiveEvent active : plugin.getEventManager().getActiveEvents())
                    if (active.isParticipant(player.getUniqueId())
                            && !events.contains(active.getDefinition().getId()))
                        events.add(active.getDefinition().getId());
                return events;
            }
            if (args.length == 3) {
                List<String> ids = new ArrayList<>();
                for (JournalStore.Entry entry : entries(player, args[1])) ids.add(entry.id);
                return ids;
            }
        } catch (Exception ex) {
            plugin.getLogger().fine("Journal completion: " + ex.getMessage());
        }
        return Collections.emptyList();
    }

    private List<JournalStore.Entry> entries(Player player, String event) throws Exception {
        if (store == null) return Collections.emptyList();
        ActiveEvent active = plugin.getEventManager().getActiveEvent(event);
        long run =
                active != null && active.isParticipant(player.getUniqueId())
                        ? active.getStartedAt()
                        : store.latestRun(player.getUniqueId(), event);
        return store.entries(player.getUniqueId(), event, run);
    }

    public void open(Player player, String event, String entryId, int volume) {
        try {
            List<JournalStore.Entry> entries = entries(player, event);
            boolean packed = plugin.getLootChestManager().hasAcceptedVisualPack(player);
            List<BaseComponent[]> pages = new ArrayList<>();
            if (entryId.isEmpty()) {
                if (entries.isEmpty())
                    pages.add(
                            page(
                                    " Дневник находок\n\n"
                                            + " Пока нет записей.\n\n"
                                            + " Исследуй локацию и\n"
                                            + " открывай найденные\n"
                                            + " книги.",
                                    packed));
                for (int start = 0; start < entries.size(); start += 6) {
                    List<BaseComponent> content =
                            new ArrayList<>(Arrays.asList(page(" Дневник находок\n\n", packed)));
                    for (JournalStore.Entry entry :
                            entries.subList(start, Math.min(start + 6, entries.size()))) {
                        String title = org.bukkit.ChatColor.stripColor(entry.title);
                        if (title.length() > 16) title = title.substring(0, 15) + "…";
                        TextComponent link = new TextComponent(" • " + title + "\n\n");
                        link.setColor(ChatColor.DARK_BLUE);
                        link.setClickEvent(
                                new ClickEvent(
                                        ClickEvent.Action.RUN_COMMAND,
                                        "/event journal " + event + " " + entry.id));
                        content.add(link);
                    }
                    pages.add(content.toArray(new BaseComponent[0]));
                }
            } else {
                JournalStore.Entry chosen = null;
                for (JournalStore.Entry entry : entries)
                    if (entry.id.equals(entryId)) chosen = entry;
                if (chosen == null) {
                    player.sendMessage("§eЭта запись ещё не найдена.");
                    return;
                }
                List<String> body = JournalPages.paginate(chosen.title, chosen.pages);
                int from = (volume - 1) * 80;
                if (volume < 1 || from < 0 || from >= body.size()) {
                    player.sendMessage("§eТакого тома нет.");
                    return;
                }
                for (String text : body.subList(from, Math.min(from + 80, body.size())))
                    pages.add(page(text, packed));
                List<BaseComponent> links =
                        new ArrayList<>(Arrays.asList(page(" Навигация дневника\n\n", packed)));
                links.add(link(" К списку записей\n\n", "/event journal " + event));
                if (volume > 1)
                    links.add(
                            link(
                                    " Предыдущий том\n\n",
                                    "/event journal "
                                            + event
                                            + " "
                                            + entryId
                                            + " "
                                            + (volume - 1)));
                if (from + 80 < body.size())
                    links.add(
                            link(
                                    " Следующий том\n\n",
                                    "/event journal "
                                            + event
                                            + " "
                                            + entryId
                                            + " "
                                            + (volume + 1)));
                pages.add(links.toArray(new BaseComponent[0]));
            }
            ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
            BookMeta meta = (BookMeta) book.getItemMeta();
            meta.setTitle("Дневник находок");
            meta.setAuthor("VoidRift");
            meta.setGeneration(BookMeta.Generation.TATTERED);
            meta.spigot().setPages(pages.toArray(new BaseComponent[0][]));
            book.setItemMeta(meta);
            player.openBook(book);
            if (entryId.startsWith("book_"))
                plugin.getHintBooks()
                        .markRead(
                                plugin.getEventManager().getActiveEvent(event),
                                player.getUniqueId(),
                                entryId.substring(5));
        } catch (Exception ex) {
            plugin.getLogger().warning("Cannot open journal: " + ex.getMessage());
            player.sendMessage("§cДневник временно недоступен.");
        }
    }

    private static TextComponent link(String title, String command) {
        TextComponent text = new TextComponent(title);
        text.setColor(ChatColor.DARK_BLUE);
        text.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        return text;
    }

    private static BaseComponent[] page(String body, boolean packed) {
        TextComponent text = new TextComponent("\n" + body);
        text.setColor(ChatColor.of("#39291f"));
        text.setFont("minecraft:default");
        if (!packed) return new BaseComponent[] {text};
        TextComponent background = new TextComponent("\ue400\ue401");
        background.setFont("voidrift:journal");
        background.setColor(ChatColor.WHITE);
        return new BaseComponent[] {background, text};
    }

    public void close() {
        if (store != null)
            try {
                store.close();
            } catch (Exception ex) {
                plugin.getLogger().warning(ex.getMessage());
            }
    }
}
