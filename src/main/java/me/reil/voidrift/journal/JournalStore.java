package me.reil.voidrift.journal;

import me.reil.voidrift.config.StrictYaml;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.sql.*;
import java.util.*;

/** Private discoveries only. An active run never imports another run's unseen notes. */
public final class JournalStore implements AutoCloseable {
    private final Connection connection;

    public static final class Entry {
        public final String id, title;
        public final List<String> pages;

        public Entry(String id, String title, List<String> pages) {
            if (id == null
                    || !id.matches("[A-Za-z0-9_.:-]{1,96}")
                    || title == null
                    || title.length() > 100
                    || pages == null
                    || pages.isEmpty()
                    || pages.size() > 50)
                throw new IllegalArgumentException("Invalid journal entry");
            for (String page : pages)
                if (page == null || page.length() > 2048)
                    throw new IllegalArgumentException("Journal page limit: 2048 characters");
            this.id = id;
            this.title = title;
            this.pages = Collections.unmodifiableList(new ArrayList<>(pages));
        }
    }

    public JournalStore(File file) throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + file);
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS journal_notes (player TEXT NOT NULL, event TEXT NOT"
                        + " NULL, run INTEGER NOT NULL, id TEXT NOT NULL, payload TEXT NOT NULL,"
                        + " found INTEGER NOT NULL, PRIMARY KEY(player,event,run,id))");
        }
    }

    public void discover(UUID player, String event, long run, Entry entry) throws SQLException {
        try (PreparedStatement count =
                connection.prepareStatement(
                        "SELECT COUNT(*),SUM(CASE WHEN id=? THEN 1 ELSE 0 END) FROM journal_notes"
                            + " WHERE player=? AND event=? AND run=?")) {
            count.setString(1, entry.id);
            count.setString(2, player.toString());
            count.setString(3, event);
            count.setLong(4, run);
            try (ResultSet rows = count.executeQuery()) {
                if (rows.next() && rows.getInt(1) >= 256 && rows.getInt(2) == 0)
                    throw new SQLException("Journal limit: 256 entries per player and event run");
            }
        }
        YamlConfiguration data = new YamlConfiguration();
        data.set("title", entry.title);
        data.set("pages", entry.pages);
        try (PreparedStatement insert =
                connection.prepareStatement(
                        "INSERT INTO journal_notes(player,event,run,id,payload,found)"
                            + " VALUES(?,?,?,?,?,?) ON CONFLICT(player,event,run,id) DO UPDATE SET"
                            + " payload=excluded.payload")) {
            insert.setString(1, player.toString());
            insert.setString(2, event);
            insert.setLong(3, run);
            insert.setString(4, entry.id);
            insert.setString(5, data.saveToString());
            insert.setLong(6, System.currentTimeMillis());
            insert.executeUpdate();
        }
    }

    public List<Entry> entries(UUID player, String event, long run) throws SQLException {
        List<Entry> result = new ArrayList<>();
        try (PreparedStatement select =
                connection.prepareStatement(
                        "SELECT id,payload FROM journal_notes WHERE player=? AND event=? AND run=?"
                            + " ORDER BY found,id LIMIT 256")) {
            select.setString(1, player.toString());
            select.setString(2, event);
            select.setLong(3, run);
            try (ResultSet rows = select.executeQuery()) {
                while (rows.next()) {
                    YamlConfiguration data = StrictYaml.parse(rows.getString(2));
                    result.add(
                            new Entry(
                                    rows.getString(1),
                                    data.getString("title", "Запись"),
                                    data.getStringList("pages")));
                }
            }
        }
        return result;
    }

    public long latestRun(UUID player, String event) throws SQLException {
        try (PreparedStatement query =
                connection.prepareStatement(
                        "SELECT MAX(run) FROM journal_notes WHERE player=? AND event=?")) {
            query.setString(1, player.toString());
            query.setString(2, event);
            try (ResultSet rows = query.executeQuery()) {
                return rows.next() ? rows.getLong(1) : 0;
            }
        }
    }

    public List<String> events(UUID player) throws SQLException {
        List<String> result = new ArrayList<>();
        try (PreparedStatement query =
                connection.prepareStatement(
                        "SELECT event FROM journal_notes WHERE player=? GROUP BY event ORDER BY"
                            + " MAX(found) DESC")) {
            query.setString(1, player.toString());
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) result.add(rows.getString(1));
            }
        }
        return result;
    }

    public void close() throws SQLException {
        connection.close();
    }
}
