package kz.iitu.banker.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Настройки игрока (тема, анимации, раскладка клавиш) хранятся в таблице setting. */
public final class SettingsDao {
    private final Database db;

    public SettingsDao(Database db) {
        this.db = db;
    }

    public String get(String key, String def) {
        synchronized (db) {
            return getLocked(key, def);
        }
    }

    private String getLocked(String key, String def) {
        try (PreparedStatement ps = db.connection().prepareStatement("SELECT v FROM setting WHERE k = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : def;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean getBool(String key, boolean def) {
        return Boolean.parseBoolean(get(key, Boolean.toString(def)));
    }

    public void put(String key, String value) {
        synchronized (db) {
            putLocked(key, value);
        }
    }

    private void putLocked(String key, String value) {
        try (PreparedStatement ps = db.connection().prepareStatement(
                "INSERT INTO setting(k, v) VALUES(?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v")) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
