package me.reil.voidrift.draft;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.config.YamlFiles;

import org.bukkit.*;
import org.bukkit.boss.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.*;
import java.util.*;

/** Resumable world binding. Every successful point is persisted by DraftRepository. */
public final class DraftPositionWizard implements Listener {
    private final VoidRiftPlugin plugin;
    private final DraftRepository repository;
    private final Map<UUID, Session> sessions = new HashMap<>();

    private static final class Session {
        String id, key, revision;
        Runnable finish;
        BossBar bar;
        long lastClick;

        Session(String id, String key, String revision, Runnable finish) {
            this.id = id;
            this.key = key;
            this.revision = revision;
            this.finish = finish;
        }
    }

    public DraftPositionWizard(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        repository = new DraftRepository(plugin);
    }

    public boolean active(Player p) {
        return sessions.containsKey(p.getUniqueId());
    }

    private File file(Player p) {
        return new File(plugin.getDataFolder(), "position-inventory/" + p.getUniqueId() + ".yml");
    }

    private void snapshot(Player p) throws IOException {
        restore(p);
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("version", 1);
        cfg.set("restored", false);
        for (int i = 0; i < 9; i++) cfg.set("slots." + i, p.getInventory().getItem(i));
        cfg.set("held", p.getInventory().getHeldItemSlot());
        YamlFiles.save(file(p), cfg);
    }

    private void restore(Player p) throws IOException {
        File f = file(p);
        if (!f.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
        if (cfg.getInt("version") != 1) throw new IOException("Invalid saved inventory format");
        if (cfg.getBoolean("restored")) return;
        for (int i = 0; i < 9; i++) p.getInventory().setItem(i, cfg.getItemStack("slots." + i));
        p.getInventory().setHeldItemSlot(cfg.getInt("held", 0));
        p.saveData();
        cfg.set("restored", true);
        YamlFiles.save(f, cfg);
    }

    public void start(Player p, String id, String preferred, Runnable finish) {
        if (!p.hasPermission("voidrift.admin"))
            throw new IllegalArgumentException("Нужно право voidrift.admin.");
        if (plugin.getSetupWizard().isInWizard(p.getUniqueId())
                || plugin.getArenaWizard().isInWizard(p.getUniqueId())
                || plugin.getEventWizard().isInWizard(p.getUniqueId()))
            throw new IllegalArgumentException("Сначала заверши другой мастер настройки.");
        DraftSpec spec = repository.get(id);
        if (preferred != null && !spec.points.containsKey(preferred))
            throw new IllegalArgumentException("Неизвестная точка.");
        if (active(p)) stop(p);
        p.closeInventory();
        try {
            snapshot(p);
        } catch (IOException ex) {
            throw new IllegalArgumentException(
                    "Не удалось сохранить панель инвентаря. Мастер не запущен.", ex);
        }
        Session s = new Session(id, preferred, repository.revision(id), finish);
        s.bar = Bukkit.createBossBar("Привязка события", BarColor.BLUE, BarStyle.SEGMENTED_10);
        s.bar.addPlayer(p);
        sessions.put(p.getUniqueId(), s);
        p.closeInventory();
        show(p, s);
    }

    private ItemStack item(Material material, String title, String lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + title);
        meta.setLore(Arrays.asList(ChatColor.GRAY + lore));
        stack.setItemMeta(meta);
        return stack;
    }

    private void show(Player p, Session s) {
        DraftSpec spec = repository.get(s.id);
        List<String> pending = repository.pending(s.id);
        if (s.key == null || !spec.points.containsKey(s.key))
            s.key = pending.isEmpty() ? null : pending.get(0);
        int done = spec.points.size() - pending.size();
        for (int i = 0; i < 9; i++) p.getInventory().setItem(i, null);
        boolean ready = s.key == null;
        p.getInventory()
                .setItem(
                        0,
                        item(
                                ready ? Material.LIME_CONCRETE : Material.LIME_DYE,
                                ready ? "Завершить привязку" : "Сохранить моё положение",
                                "ПКМ: "
                                        + (ready
                                                ? "вернуться к проверке"
                                                : "положение ног и направление взгляда")));
        p.getInventory()
                .setItem(
                        3,
                        item(
                                Material.ARROW,
                                "Назад: исправить точку",
                                "ПКМ: вернуться к предыдущей позиции"));
        p.getInventory()
                .setItem(
                        6,
                        item(
                                Material.BOOK,
                                "Что сделать на этом шаге",
                                "ПКМ: повторить подробную подсказку"));
        p.getInventory()
                .setItem(
                        8,
                        item(
                                Material.BARRIER,
                                "Выйти и продолжить позже",
                                "Сохранённые точки останутся"));
        p.getInventory().setHeldItemSlot(0);
        s.bar.setTitle(
                "Привязка "
                        + done
                        + "/"
                        + spec.points.size()
                        + " · "
                        + (ready ? "Готово — ПКМ для проверки" : spec.points.get(s.key)));
        s.bar.setProgress(spec.points.isEmpty() ? 1 : (double) done / spec.points.size());
        hint(p, s);
    }

    private void hint(Player p, Session s) {
        p.sendMessage(ChatColor.GOLD + "Привязка «" + s.id + "»");
        if (s.key == null)
            p.sendMessage(
                    ChatColor.GREEN
                            + "Все точки сохранены. ПКМ зелёным предметом — итоговая проверка."
                            + " Событие не запускается.");
        else {
            p.sendMessage(ChatColor.YELLOW + repository.get(s.id).points.get(s.key));
            p.sendMessage(ChatColor.GRAY + DraftCommands.pointHelp(s.key));
            p.sendMessage(
                    ChatColor.AQUA
                            + "Встань на место → ПКМ зелёным предметом. 4 — назад, 7 — подсказка, 9"
                            + " — выход.");
        }
    }

    public void stop(Player p) {
        Session s = sessions.get(p.getUniqueId());
        try {
            restore(p);
        } catch (IOException ex) {
            plugin.getLogger()
                    .severe(
                            "Cannot restore setup hotbar for "
                                    + p.getUniqueId()
                                    + ": "
                                    + ex.getMessage());
            p.sendMessage(
                    ChatColor.RED
                            + "Не удалось восстановить панель. Данные сохранены; обратись к"
                            + " администратору.");
            return;
        }
        sessions.remove(p.getUniqueId());
        if (s != null) s.bar.removeAll();
    }

    public void recoverOnline() {
        for (Player p : plugin.getServer().getOnlinePlayers())
            try {
                restore(p);
            } catch (IOException ex) {
                plugin.getLogger().severe("Cannot recover setup hotbar: " + ex.getMessage());
            }
    }

    public void close() {
        for (Player p : plugin.getServer().getOnlinePlayers()) if (active(p)) stop(p);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void interact(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND
                || (e.getAction() != Action.RIGHT_CLICK_AIR
                        && e.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        if (!p.hasPermission("voidrift.admin")) {
            stop(p);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - s.lastClick < 350) return;
        s.lastClick = now;
        int slot = p.getInventory().getHeldItemSlot();
        if (slot == 8) {
            stop(p);
            p.sendMessage(
                    ChatColor.GRAY
                            + "Привязка приостановлена. Продолжить: /riftadmin draft setup "
                            + s.id);
            return;
        }
        if (slot == 6) {
            hint(p, s);
            return;
        }
        try {
            if (!s.revision.equals(repository.revision(s.id)))
                throw new IllegalArgumentException(
                        "Шаблон изменён другим редактором. Выйди и открой его заново.");
            if (slot == 3) {
                List<String> keys = new ArrayList<>(repository.get(s.id).points.keySet());
                int at = s.key == null ? keys.size() : keys.indexOf(s.key);
                if (at > 0) {
                    s.key = keys.get(at - 1);
                    show(p, s);
                }
                return;
            }
            if (slot != 0) return;
            if (s.key == null) {
                Runnable finish = s.finish;
                stop(p);
                if (!active(p)) {
                    if (finish != null) finish.run();
                    else plugin.getNativeEditor().editDraft(p, s.id);
                }
                return;
            }
            repository.bindNext(s.id, s.key, p.getLocation());
            s.key = null;
            s.revision = repository.revision(s.id);
            p.sendMessage(ChatColor.GREEN + "Позиция сохранена.");
            show(p, s);
        } catch (IOException | IllegalArgumentException ex) {
            p.sendMessage(ChatColor.RED + "Позиция не сохранена: " + ex.getMessage());
        }
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player && active((Player) e.getWhoClicked()))
            e.setCancelled(true);
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player && active((Player) e.getWhoClicked()))
            e.setCancelled(true);
    }

    @EventHandler
    public void drop(PlayerDropItemEvent e) {
        if (active(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void swap(PlayerSwapHandItemsEvent e) {
        if (active(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void pickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player && active((Player) e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void damage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player && active((Player) e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void death(PlayerDeathEvent e) {
        if (active(e.getEntity())) {
            stop(e.getEntity());
            e.setKeepInventory(true);
            e.getDrops().clear();
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        stop(e.getPlayer());
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        try {
            restore(e.getPlayer());
        } catch (IOException ex) {
            plugin.getLogger().severe("Cannot recover setup hotbar: " + ex.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void command(PlayerCommandPreprocessEvent e) {
        if (active(e.getPlayer())
                && e.getMessage()
                        .toLowerCase(Locale.ROOT)
                        .matches("/(riftadmin|vradmin|eventadmin)( |$).*")) {
            e.setCancelled(true);
            e.getPlayer()
                    .sendMessage(
                            ChatColor.YELLOW + "Сначала выйди из привязки предметом в слоте 9.");
        }
    }
}
