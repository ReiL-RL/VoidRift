package me.reil.voidrift.loot;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.objective.*;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

/** Durable per-player claims. Merely opening a chest never consumes a book entitlement. */
public final class HintBooks implements Listener, AutoCloseable {
    private final VoidRiftPlugin plugin;
    private final NamespacedKey id, owner, eventId, claim, permanent;
    private Connection connection;
    private final Map<Objective, Set<String>> readReceipts = new WeakHashMap<>();

    public HintBooks(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        id = new NamespacedKey(plugin, "hint_id");
        owner = new NamespacedKey(plugin, "hint_owner");
        eventId = new NamespacedKey(plugin, "hint_event");
        claim = new NamespacedKey(plugin, "hint_claim");
        permanent = new NamespacedKey(plugin, "hint_permanent");
        try {
            plugin.getDataFolder().mkdirs();
            connection =
                    DriverManager.getConnection(
                            "jdbc:sqlite:" + new File(plugin.getDataFolder(), "hint-books.db"));
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS claims (claim_key TEXT PRIMARY KEY, permanent"
                                + " INTEGER NOT NULL)");
                statement.executeUpdate("DELETE FROM claims WHERE permanent=0");
            }
        } catch (SQLException failure) {
            plugin.getLogger()
                    .severe(
                            "Hint book storage unavailable; hint claims are blocked: "
                                    + failure.getMessage());
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public static String claimKey(
            String event, String book, UUID player, String repeat, long run, int entry) {
        String scope =
                repeat.equals("FOREVER")
                        ? "forever"
                        : "run:" + run + (repeat.equals("PLAYTHROUGH") ? ":entry:" + entry : "");
        return UUID.nameUUIDFromBytes(
                        (event + "/" + book + "/" + player + "/" + scope)
                                .getBytes(StandardCharsets.UTF_8))
                .toString();
    }

    public ItemStack prepare(ItemStack item, HintBook book, ActiveEvent event, Player player) {
        String key =
                claimKey(
                        event.getDefinition().getId(),
                        book.id,
                        player.getUniqueId(),
                        book.repeat,
                        event.getStartedAt(),
                        event.getEntries(player.getUniqueId()));
        if (!Boolean.FALSE.equals(hasClaim(key))) return null;
        book.apply(item, player.getName(), event.getDefinition().getDisplayName());
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(id, PersistentDataType.STRING, book.id);
        meta.getPersistentDataContainer()
                .set(owner, PersistentDataType.STRING, player.getUniqueId().toString());
        meta.getPersistentDataContainer()
                .set(eventId, PersistentDataType.STRING, event.getDefinition().getId());
        meta.getPersistentDataContainer().set(claim, PersistentDataType.STRING, key);
        meta.getPersistentDataContainer()
                .set(permanent, PersistentDataType.INTEGER, book.repeat.equals("FOREVER") ? 1 : 0);
        item.setItemMeta(meta);
        return item;
    }

    private Boolean hasClaim(String key) {
        if (connection == null) return null;
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT 1 FROM claims WHERE claim_key=?")) {
            statement.setString(1, key);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        } catch (SQLException failure) {
            storageError(failure);
            return null;
        }
    }

    /** Returns false for an existing claim or unavailable storage; never duplicates a grant. */
    public boolean reserve(String key, boolean forever) {
        if (connection == null) return false;
        try (PreparedStatement statement =
                connection.prepareStatement(
                        "INSERT OR IGNORE INTO claims(claim_key,permanent) VALUES(?,?)")) {
            statement.setString(1, key);
            statement.setInt(2, forever ? 1 : 0);
            return statement.executeUpdate() == 1;
        } catch (SQLException failure) {
            storageError(failure);
            return false;
        }
    }

    public boolean isHint(ItemStack item) {
        return value(item, id) != null;
    }

    private String value(ItemStack item, NamespacedKey key) {
        return item == null || !item.hasItemMeta()
                ? null
                : item.getItemMeta()
                        .getPersistentDataContainer()
                        .get(key, PersistentDataType.STRING);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void take(InventoryClickEvent click) {
        if (!(click.getWhoClicked() instanceof Player)
                || click.getClickedInventory() != click.getView().getTopInventory()) return;
        ItemStack item = click.getCurrentItem();
        String token = value(item, claim);
        if (token == null) return;
        Player player = (Player) click.getWhoClicked();
        // Only our active loot inventories can issue a personal copy.
        String event = value(item, eventId);
        Location at =
                plugin.getLootChestManager().inventoryLocation(click.getView().getTopInventory());
        if (!plugin.getLootChestManager().isActiveLootChest(event, at)) return;
        click.setCancelled(true);
        if (!player.getUniqueId().toString().equals(value(item, owner))) return;
        switch (click.getAction()) {
            case PICKUP_ALL:
            case PICKUP_HALF:
            case PICKUP_ONE:
            case PICKUP_SOME:
            case MOVE_TO_OTHER_INVENTORY:
                break;
            default:
                return;
        }
        int slot = player.getInventory().firstEmpty();
        if (slot < 0) {
            player.sendMessage("§eОсвободите один слот для книги-подсказки.");
            return;
        }
        Integer durable =
                item.getItemMeta()
                        .getPersistentDataContainer()
                        .get(permanent, PersistentDataType.INTEGER);
        if (!reserve(token, Integer.valueOf(1).equals(durable))) {
            if (Boolean.TRUE.equals(hasClaim(token))) click.setCurrentItem(null);
            player.sendMessage("§eЭта книга уже получена либо хранилище временно недоступно.");
            return;
        }
        player.getInventory().setItem(slot, item.clone());
        click.setCurrentItem(null);
        plugin.getObjectiveTracker()
                .onChestItemCollect(event, player.getUniqueId(), "WRITTEN_BOOK", 1);
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1, 1);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void journalOpen(PlayerInteractEvent action) {
        handleOpen(action, true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void open(PlayerInteractEvent action) {
        handleOpen(action, false);
    }

    private void handleOpen(PlayerInteractEvent action, boolean intercept) {
        if (action.getAction() != Action.RIGHT_CLICK_AIR
                && action.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (action.useItemInHand() == Event.Result.DENY) return;
        ItemStack item = action.getItem();
        String book = value(item, id), event = value(item, eventId);
        if (book == null
                || event == null
                || !action.getPlayer().getUniqueId().toString().equals(value(item, owner))) return;
        ActiveEvent active = plugin.getEventManager().getActiveEvent(event);
        UUID player = action.getPlayer().getUniqueId();
        if (active == null || active.isFinished() || !active.isParticipant(player)) return;
        String display = active.getDefinition().getHintDisplay();
        if ((intercept ? "JOURNAL".equals(display) : "BOTH".equals(display))
                && item.getItemMeta() instanceof org.bukkit.inventory.meta.BookMeta) {
            org.bukkit.inventory.meta.BookMeta meta =
                    (org.bukkit.inventory.meta.BookMeta) item.getItemMeta();
            boolean saved =
                    plugin.getJournal()
                            .discover(
                                    active,
                                    action.getPlayer(),
                                    "book_" + book,
                                    meta.getTitle() == null ? "Найденная запись" : meta.getTitle(),
                                    meta.getPages());
            if (saved && intercept) {
                action.setUseItemInHand(Event.Result.DENY);
                action.setUseInteractedBlock(Event.Result.DENY);
                Bukkit.getScheduler()
                        .runTask(
                                plugin,
                                () -> {
                                    if (action.getPlayer().isOnline())
                                        plugin.getJournal()
                                                .open(action.getPlayer(), event, "book_" + book, 1);
                                });
                return;
            }
        }
        if (!intercept) markRead(active, player, book);
    }

    public void markRead(ActiveEvent active, UUID player, String book) {
        if (active == null || active.isFinished() || !active.isParticipant(player)) return;
        String event = active.getDefinition().getId();
        String target = "book:" + book;
        boolean fresh = false;
        String receipt =
                claimKey(
                        event,
                        book,
                        player,
                        "PLAYTHROUGH",
                        active.getStartedAt(),
                        active.getEntries(player));
        for (Objective goal : plugin.getObjectiveTracker().getCurrentObjectives(active, player))
            if (goal.getType() == ObjectiveType.CUSTOM
                    && target.equals(goal.getTarget())
                    && readReceipts.computeIfAbsent(goal, key -> new HashSet<>()).add(receipt))
                fresh = true;
        // Each goal can count this book once; later stages may ask to reopen the same book.
        if (fresh) plugin.getObjectiveTracker().onCustom(event, player, target);
    }

    private void storageError(SQLException failure) {
        plugin.getLogger().warning("Hint book claim failed: " + failure.getMessage());
    }

    @Override
    public void close() {
        if (connection != null)
            try {
                connection.close();
            } catch (SQLException failure) {
                storageError(failure);
            }
    }
}
