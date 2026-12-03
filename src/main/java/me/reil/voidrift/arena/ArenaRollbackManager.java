package me.reil.voidrift.arena;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Records block changes inside active arenas and restores them when the event ends.
 *
 * This is intentionally event-scoped, not permanent-world scoped:
 * - only blocks inside the arena bounds of an active event are recorded;
 * - only the first state of each block is saved;
 * - restoration happens when that event stops.
 */
public final class ArenaRollbackManager {

    private final VoidRiftPlugin plugin;
    private final Map<String, LinkedHashMap<BlockKey, BlockState>> snapshots = new LinkedHashMap<String, LinkedHashMap<BlockKey, BlockState>>();
    private final File journalDirectory;

    public ArenaRollbackManager(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        this.journalDirectory = new File(plugin.getDataFolder(), "rollback");
    }

    public void recordBlock(Block block) {
        if (block == null) return;
        recordState(block.getState());
    }

    public void recordState(BlockState state) {
        if (state == null || state.getWorld() == null) return;
        if (!plugin.getConfig().getBoolean("arena-protection.rollback.enabled", true)) return;

        Location location = state.getLocation();
        for (ActiveEvent event : plugin.getEventManager().getActiveEvents()) {
            ArenaDefinition arena = plugin.getArenaManager().getArena(event.getDefinition().getArenaId());
            if (arena == null || !arena.isInside(location)) continue;
            recordForEvent(event.getDefinition().getId(), state);
        }
    }

    private void recordForEvent(String eventId, BlockState state) {
        LinkedHashMap<BlockKey, BlockState> eventSnapshots = snapshots.get(eventId);
        if (eventSnapshots == null) {
            eventSnapshots = new LinkedHashMap<BlockKey, BlockState>();
            snapshots.put(eventId, eventSnapshots);
        }

        BlockKey key = BlockKey.of(state.getLocation());
        if (eventSnapshots.containsKey(key)) return;

        int max = plugin.getConfig().getInt("arena-protection.rollback.max-blocks-per-event", 50000);
        if (max > 0 && eventSnapshots.size() >= max) {
            if (eventSnapshots.size() == max) {
                plugin.getLogger().warning("Arena rollback for event '" + eventId + "' reached max-blocks-per-event=" + max
                        + ". Further block changes will not be recorded.");
            }
            return;
        }

        eventSnapshots.put(key, state);
        appendJournal(eventId, state);
    }

    public void restore(ActiveEvent event) {
        if (event == null || event.getDefinition() == null) return;
        restore(event.getDefinition().getId());
    }

    public void restore(String eventId) {
        LinkedHashMap<BlockKey, BlockState> eventSnapshots = snapshots.remove(eventId);
        if (eventSnapshots == null || eventSnapshots.isEmpty()) return;

        List<BlockState> states = new ArrayList<BlockState>(eventSnapshots.values());
        int restored = 0;
        for (int i = states.size() - 1; i >= 0; i--) {
            BlockState state = states.get(i);
            try {
                if (state.update(true, false)) restored++;
            } catch (Exception ex) {
                plugin.getLogger().warning("Failed to restore arena block for event '" + eventId + "' at "
                        + format(state.getLocation()) + ": " + ex.getMessage());
            }
        }

        if (plugin.getConfig().getBoolean("arena-protection.rollback.log", true)) {
            plugin.getLogger().info("Arena rollback restored " + restored + "/" + states.size()
                    + " block(s) for event '" + eventId + "'.");
        }

        deleteJournal(eventId);
    }

    public void restorePendingJournals() {
        if (!plugin.getConfig().getBoolean("arena-protection.rollback.enabled", true)) return;
        if (!plugin.getConfig().getBoolean("arena-protection.rollback.persist", true)) return;
        if (!journalDirectory.exists() || !journalDirectory.isDirectory()) return;

        File[] files = journalDirectory.listFiles();
        if (files == null || files.length == 0) return;

        for (File file : files) {
            if (file == null || !file.isFile() || !file.getName().endsWith(".log")) continue;
            restoreJournal(file);
        }
    }

    public void shutdown() {
        for (String eventId : new ArrayList<String>(snapshots.keySet())) {
            restore(eventId);
        }
        snapshots.clear();
    }

    private String format(Location location) {
        if (location == null || location.getWorld() == null) return "unknown";
        return location.getWorld().getName() + " "
                + location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ();
    }

    private void appendJournal(String eventId, BlockState state) {
        if (!plugin.getConfig().getBoolean("arena-protection.rollback.persist", true)) return;
        if (state == null || state.getWorld() == null) return;

        if (!journalDirectory.exists() && !journalDirectory.mkdirs()) {
            plugin.getLogger().warning("Arena rollback could not create journal folder: " + journalDirectory.getAbsolutePath());
            return;
        }

        File file = journalFile(eventId);
        String line = encode(state.getWorld().getName())
                + "|" + state.getX()
                + "|" + state.getY()
                + "|" + state.getZ()
                + "|" + encode(state.getBlockData().getAsString());

        PrintWriter writer = null;
        try {
            writer = new PrintWriter(new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8));
            writer.println(line);
        } catch (Exception ex) {
            plugin.getLogger().warning("Arena rollback failed to write journal for event '" + eventId + "': " + ex.getMessage());
        } finally {
            if (writer != null) writer.close();
        }
    }

    private void restoreJournal(File file) {
        List<JournalEntry> entries = readJournal(file);
        if (entries.isEmpty()) {
            if (!file.delete()) {
                plugin.getLogger().warning("Arena rollback could not delete empty journal: " + file.getName());
            }
            return;
        }

        int restored = 0;
        int failed = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            JournalEntry entry = entries.get(i);
            try {
                World world = Bukkit.getWorld(entry.world);
                if (world == null) {
                    failed++;
                    continue;
                }
                Block block = world.getBlockAt(entry.x, entry.y, entry.z);
                if (!block.getChunk().isLoaded()) block.getChunk().load();
                BlockData data = Bukkit.createBlockData(entry.blockData);
                block.setBlockData(data, false);
                restored++;
            } catch (Exception ex) {
                failed++;
                plugin.getLogger().warning("Arena rollback failed to restore journal block from " + file.getName()
                        + " at " + entry.world + " " + entry.x + "," + entry.y + "," + entry.z
                        + ": " + ex.getMessage());
            }
        }

        if (failed == 0) {
            if (!file.delete()) {
                plugin.getLogger().warning("Arena rollback restored journal but could not delete: " + file.getName());
            }
        }

        plugin.getLogger().info("Arena rollback recovered " + restored + "/" + entries.size()
                + " block(s) from crash journal " + file.getName()
                + (failed > 0 ? " (" + failed + " failed; journal kept)." : "."));
    }

    private List<JournalEntry> readJournal(File file) {
        List<JournalEntry> entries = new ArrayList<JournalEntry>();
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\\|", 5);
                if (parts.length != 5) continue;
                entries.add(new JournalEntry(
                        decode(parts[0]),
                        Integer.parseInt(parts[1]),
                        Integer.parseInt(parts[2]),
                        Integer.parseInt(parts[3]),
                        decode(parts[4])));
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("Arena rollback failed to read journal " + file.getName() + ": " + ex.getMessage());
        } finally {
            try {
                if (reader != null) reader.close();
            } catch (Exception ignored) {
            }
        }
        return entries;
    }

    private File journalFile(String eventId) {
        return new File(journalDirectory, safeFileName(eventId) + ".log");
    }

    private void deleteJournal(String eventId) {
        if (!plugin.getConfig().getBoolean("arena-protection.rollback.persist", true)) return;
        File file = journalFile(eventId);
        if (file.exists() && !file.delete()) {
            plugin.getLogger().warning("Arena rollback could not delete journal for event '" + eventId + "': " + file.getAbsolutePath());
        }
    }

    private String safeFileName(String eventId) {
        if (eventId == null || eventId.trim().isEmpty()) return "unknown";
        return eventId.replaceAll("[^a-zA-Z0-9_.-]", "_");
    }

    private String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private String decode(String value) {
        return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
    }

    private static final class JournalEntry {
        private final String world;
        private final int x;
        private final int y;
        private final int z;
        private final String blockData;

        private JournalEntry(String world, int x, int y, int z, String blockData) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.blockData = blockData;
        }
    }

    private static final class BlockKey {
        private final String world;
        private final int x;
        private final int y;
        private final int z;

        private BlockKey(String world, int x, int y, int z) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        private static BlockKey of(Location location) {
            return new BlockKey(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BlockKey)) return false;
            BlockKey blockKey = (BlockKey) o;
            return x == blockKey.x
                    && y == blockKey.y
                    && z == blockKey.z
                    && world.equals(blockKey.world);
        }

        @Override
        public int hashCode() {
            int result = world.hashCode();
            result = 31 * result + x;
            result = 31 * result + y;
            result = 31 * result + z;
            return result;
        }
    }
}
