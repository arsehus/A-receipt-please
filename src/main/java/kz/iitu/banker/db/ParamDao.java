package kz.iitu.banker.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Доступ к справочнику параметров и к «памяти» недавно выданных значений. */
public final class ParamDao {
    private static final int KEEP_RECENT = 30;
    private final Database db;

    public ParamDao(Database db) {
        this.db = db;
    }

    public List<Param> all(String category) {
        List<Param> list = new ArrayList<>();
        synchronized (db) {
            queryAll(category, list);
        }
        return list;
    }

    private void queryAll(String category, List<Param> list) {
        try (PreparedStatement ps = db.connection().prepareStatement(
                "SELECT category, value, num1, num2, tag FROM param WHERE category = ? ORDER BY id")) {
            ps.setString(1, category);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Param(rs.getString(1), rs.getString(2), rs.getDouble(3), rs.getDouble(4), rs.getString(5)));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Значения, которые выпадали у последних клиентов. */
    public Set<String> recent(String category, int limit) {
        Set<String> set = new HashSet<>();
        synchronized (db) {
            queryRecent(category, limit, set);
        }
        return set;
    }

    private void queryRecent(String category, int limit, Set<String> set) {
        try (PreparedStatement ps = db.connection().prepareStatement(
                "SELECT value FROM recent_param WHERE category = ? ORDER BY id DESC LIMIT ?")) {
            ps.setString(1, category);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) set.add(rs.getString(1));
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Случайный параметр, которого не было у последних {@code window} клиентов. */
    public Param pickFresh(String category, int window, Random rnd) {
        List<Param> pool = all(category);
        Set<String> recent = recent(category, window);
        List<Param> fresh = new ArrayList<>();
        for (Param p : pool) if (!recent.contains(p.value())) fresh.add(p);
        List<Param> source = fresh.isEmpty() ? pool : fresh;
        return source.get(rnd.nextInt(source.size()));
    }

    public void markUsed(String category, String value) {
        synchronized (db) {
            markUsedLocked(category, value);
        }
    }

    private void markUsedLocked(String category, String value) {
        try (PreparedStatement ins = db.connection().prepareStatement(
                "INSERT INTO recent_param(category, value) VALUES(?, ?)");
             PreparedStatement trim = db.connection().prepareStatement(
                     "DELETE FROM recent_param WHERE category = ? AND id NOT IN " +
                             "(SELECT id FROM recent_param WHERE category = ? ORDER BY id DESC LIMIT ?)")) {
            ins.setString(1, category);
            ins.setString(2, value);
            ins.executeUpdate();
            trim.setString(1, category);
            trim.setString(2, category);
            trim.setInt(3, KEEP_RECENT);
            trim.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
