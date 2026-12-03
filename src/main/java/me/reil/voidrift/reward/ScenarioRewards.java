package me.reil.voidrift.reward;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.*;
import me.reil.voidrift.graph.*;
import me.reil.voidrift.loot.*;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** Step rewards are issued once per recipient and event, including parallel/personal paths. */
public final class ScenarioRewards {
    private final VoidRiftPlugin plugin;
    private final Map<ActiveEvent, Map<String, Set<UUID>>> issued = new WeakHashMap<>();
    private final Map<ActiveEvent, Map<String, Set<UUID>>> allocated = new WeakHashMap<>();
    private final Random random = new Random();

    public ScenarioRewards(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    public void clear(String eventId) {
        issued.keySet().removeIf(e -> e.getDefinition().getId().equals(eventId));
        allocated.keySet().removeIf(e -> e.getDefinition().getId().equals(eventId));
    }

    public void grant(ActiveEvent event, UUID actor, ScenarioGraph.Node node) {
        StepReward reward = node.reward;
        Set<UUID> members = new LinkedHashSet<>();
        if (reward.recipients.equals("CURRENT") && !event.getDefinition().isSharedQuest())
            members.add(actor);
        else if (reward.recipients.equals("TOP_SCORE")) {
            for (Map.Entry<UUID, Integer> row : event.getTopPlayers(reward.topCount))
                if (event.isParticipant(row.getKey())) members.add(row.getKey());
        } else {
            members.addAll(event.getParticipants());
        }
        if (members.isEmpty()) return;
        Set<UUID> paid =
                issued.computeIfAbsent(event, e -> new LinkedHashMap<>())
                        .computeIfAbsent(node.id, id -> new HashSet<>());
        ChestProfile profile =
                reward.delivery.equals("CHEST")
                        ? event.getDefinition().getChestCatalog().choose(reward.types, random)
                        : reward.items;
        if (profile == null) profile = reward.items;
        Location at =
                reward.delivery.equals("CHEST") || reward.delivery.equals("DROP")
                        ? location(event, actor, reward)
                        : null;
        boolean chest = reward.delivery.equals("CHEST");
        Set<UUID> received =
                allocated
                        .computeIfAbsent(event, e -> new LinkedHashMap<>())
                        .computeIfAbsent(node.id, id -> new HashSet<>());
        Set<UUID> fresh = new LinkedHashSet<>(members);
        fresh.removeAll(received);
        if (chest && !fresh.isEmpty()) {
            if (profile == null)
                throw new IllegalArgumentException("У сундука шага нет набора наград");
            if (!plugin.getLootChestManager()
                    .createScenarioChest(
                            event, at, profile, fresh, reward.access.equals("PERSONAL")))
                throw new IllegalStateException(
                        "Для сундука шага не найдено свободное безопасное место");
            received.addAll(fresh);
        }
        for (UUID id : members) {
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline() || !paid.add(id)) continue;
            if (!chest && !reward.delivery.equals("NONE") && profile != null)
                for (LootEntry item : profile.roll(random)) {
                    ItemStack stack = plugin.getLootChestManager().scenarioItem(item);
                    plugin.getLootOrigins().mark(stack, event);
                    if (reward.delivery.equals("DROP"))
                        plugin.getLootChestManager()
                                .dropScenarioItem(at, stack, Collections.singleton(id));
                    else
                        for (ItemStack overflow : player.getInventory().addItem(stack).values())
                            plugin.getLootChestManager()
                                    .dropScenarioItem(
                                            player.getLocation(),
                                            overflow,
                                            Collections.singleton(id));
                }
            if (reward.money > 0 || !reward.commands.isEmpty())
                plugin.getRewardManager()
                        .giveStepReward(
                                player,
                                event,
                                new EventDefinition.RewardSet(reward.money, 0, reward.commands));
        }
    }

    private Location location(ActiveEvent event, UUID actor, StepReward reward) {
        if (reward.locationMode.equals("POINT")) {
            String world = String.valueOf(reward.location.getOrDefault("world", ""));
            World selected = Bukkit.getWorld(world);
            if (selected == null)
                throw new IllegalArgumentException("Отметь доступную точку награды шага");
            return new Location(
                    selected,
                    number(reward.location, "x"),
                    number(reward.location, "y"),
                    number(reward.location, "z"));
        }
        if (reward.locationMode.equals("RANDOM")) {
            Location at = plugin.getLootChestManager().randomScenarioLocation(event);
            if (at == null)
                throw new IllegalArgumentException(
                        "Для случайной награды не найдено место на арене");
            return at;
        }
        Player player = Bukkit.getPlayer(actor);
        if (player == null)
            throw new IllegalArgumentException("Игрок, завершивший шаг, недоступен");
        return player.getLocation();
    }

    private double number(Map<String, Object> map, String key) {
        Object n = map.get(key);
        if (!(n instanceof Number) || !Double.isFinite(((Number) n).doubleValue()))
            throw new IllegalArgumentException("Неверная координата награды: " + key);
        return ((Number) n).doubleValue();
    }
}
