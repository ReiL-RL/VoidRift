package me.reil.voidrift.display;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/** Signals actual task transitions, never individual counter increments or join/rejoin. */
public final class StageNotifications {
    private final VoidRiftPlugin plugin;
    private final Map<UUID, Pending> pending = new HashMap<>();

    private static final class Pending {
        final String event;
        BukkitTask task;

        Pending(String event) {
            this.event = event;
        }
    }

    public StageNotifications(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    public void clear(String event) {
        for (Iterator<Map.Entry<UUID, Pending>> it = pending.entrySet().iterator();
                it.hasNext(); ) {
            Pending p = it.next().getValue();
            if (p.event.equals(event)) {
                if (p.task != null) p.task.cancel();
                it.remove();
            }
        }
    }

    public void cancel(ActiveEvent event, UUID actor) {
        Set<UUID> members =
                event.getDefinition().isSharedQuest()
                        ? new HashSet<>(event.getParticipants())
                        : Collections.singleton(actor);
        for (UUID id : members) {
            Pending p = pending.get(id);
            if (p != null && p.event.equals(event.getDefinition().getId())) {
                pending.remove(id);
                if (p.task != null) p.task.cancel();
            }
        }
    }

    public void show(ActiveEvent event, UUID actor, boolean completed, String next, int remaining) {
        String mode = event.getDefinition().getStageNotification();
        if ("DEFAULT".equals(mode))
            mode = plugin.getConfig().getString("display.stage-notifications.mode", "BOTH");
        boolean title = "TITLE".equals(mode) || "BOTH".equals(mode);
        boolean sound = "SOUND".equals(mode) || "BOTH".equals(mode);
        Set<UUID> members =
                event.getDefinition().isSharedQuest()
                        ? new HashSet<>(event.getParticipants())
                        : Collections.singleton(actor);
        final String task = shortTask(next);
        int ticks =
                Math.max(
                        20,
                        Math.min(
                                200,
                                plugin.getConfig()
                                                .getInt(
                                                        "display.stage-notifications.duration-seconds",
                                                        2)
                                        * 20));
        for (UUID id : members) {
            Pending old = pending.remove(id);
            if (old != null && old.task != null) old.task.cancel();
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline() || !event.isParticipant(id)) continue;
            if (sound) {
                Sound cue;
                try {
                    cue =
                            Sound.valueOf(
                                    plugin.getConfig()
                                            .getString(
                                                    "display.stage-notifications.sound",
                                                    "BLOCK_NOTE_BLOCK_CHIME"));
                } catch (IllegalArgumentException invalid) {
                    cue = Sound.BLOCK_NOTE_BLOCK_CHIME;
                }
                player.playSound(
                        player.getLocation(),
                        cue,
                        (float)
                                Math.max(
                                        0,
                                        Math.min(
                                                2,
                                                plugin.getConfig()
                                                        .getDouble(
                                                                "display.stage-notifications.volume",
                                                                .7))),
                        (float)
                                Math.max(
                                        .5,
                                        Math.min(
                                                2,
                                                plugin.getConfig()
                                                        .getDouble(
                                                                "display.stage-notifications.pitch",
                                                                1.2))));
            }
            if (!title) continue;
            String completeTitle = color("completed-title", "&aЗадание выполнено");
            String nextTitle = color("new-title", "&6Новое задание");
            String subtitle = color("subtitle", "&f{task}").replace("{task}", task);
            if (completed && !task.isEmpty()) {
                int phase = ticks / 2;
                send(player, completeTitle, "", phase);
                final int entry = event.getEntries(id);
                final Pending state = new Pending(event.getDefinition().getId());
                pending.put(id, state);
                state.task =
                        Bukkit.getScheduler()
                                .runTaskLater(
                                        plugin,
                                        () -> {
                                            if (pending.get(id) != state) return;
                                            pending.remove(id);
                                            if (player.isOnline()
                                                    && event.isParticipant(id)
                                                    && !event.isFinished()
                                                    && event.getEntries(id) == entry)
                                                send(player, nextTitle, subtitle, ticks - phase);
                                        },
                                        phase);
            } else
                send(
                        player,
                        completed ? completeTitle : nextTitle,
                        !task.isEmpty()
                                ? subtitle
                                : remaining > 0 ? "§7Осталось заданий: " + remaining : "",
                        ticks);
        }
    }

    private String color(String key, String fallback) {
        return ChatColor.translateAlternateColorCodes(
                '&', plugin.getConfig().getString("display.stage-notifications." + key, fallback));
    }

    private static void send(Player player, String title, String subtitle, int ticks) {
        player.sendTitle(title, subtitle, 2, Math.max(1, ticks - 4), 2);
    }

    public static String shortTask(String message) {
        if (message == null) return "";
        String text =
                ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', message))
                        .replace('\r', ' ')
                        .replace('\n', ' ')
                        .replaceAll("\\s+", " ")
                        .trim();
        int[] points = text.codePoints().toArray();
        return points.length > 36 ? new String(points, 0, 35) + "…" : text;
    }
}
