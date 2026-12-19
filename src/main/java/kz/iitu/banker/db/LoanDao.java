package kz.iitu.banker.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Выданные кредиты и прежний журнал решений (history). С Этапа 3 решения и выданные кредиты пишет
 * {@link ApplicationDao#archive}; методы здесь остаются для совместимости и проверок.
 * Все обращения к базе синхронизированы по объекту {@link Database}.
 */
public final class LoanDao {
    private final Database db;

    public LoanDao(Database db) {
        this.db = db;
    }

    public void insert(String clientName, boolean vip, long amount, int day, long dueTick, boolean willRepay, String note) {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "INSERT INTO loan(client_name, vip, amount, day_issued, due_tick, will_repay, status, note) " +
                            "VALUES(?,?,?,?,?,?,'ACTIVE',?)")) {
                ps.setString(1, clientName);
                ps.setInt(2, vip ? 1 : 0);
                ps.setLong(3, amount);
                ps.setInt(4, day);
                ps.setLong(5, dueTick);
                ps.setInt(6, willRepay ? 1 : 0);
                ps.setString(7, note);
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Кредиты, у которых наступил срок. */
    public List<Loan> due(long tick) {
        return query("SELECT * FROM loan WHERE status = 'ACTIVE' AND due_tick <= ? ORDER BY due_tick", tick);
    }

    /** Все ещё не закрытые кредиты. */
    public List<Loan> active() {
        return query("SELECT * FROM loan WHERE status = 'ACTIVE' ORDER BY due_tick", null);
    }

    private List<Loan> query(String sql, Long param) {
        List<Loan> list = new ArrayList<>();
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(sql)) {
                if (param != null) ps.setLong(1, param);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new Loan(rs.getLong("id"), rs.getString("client_name"), rs.getInt("vip") == 1,
                                rs.getLong("amount"), rs.getInt("day_issued"), rs.getLong("due_tick"),
                                rs.getInt("will_repay") == 1, rs.getString("note")));
                    }
                }
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
        return list;
    }

    public void close(long id, boolean repaid) {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement("UPDATE loan SET status = ? WHERE id = ?")) {
                ps.setString(1, repaid ? "REPAID" : "DEFAULTED");
                ps.setLong(2, id);
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    public void addHistory(int day, String clientName, String product, long amount, boolean approved, boolean correct) {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "INSERT INTO history(day, client_name, product, amount, decision, correct) VALUES(?,?,?,?,?,?)")) {
                ps.setInt(1, day);
                ps.setString(2, clientName);
                ps.setString(3, product);
                ps.setLong(4, amount);
                ps.setString(5, approved ? "APPROVED" : "DENIED");
                ps.setInt(6, correct ? 1 : 0);
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    public int countHistory() {
        synchronized (db) {
            try (Statement st = db.connection().createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM history")) {
                return rs.next() ? rs.getInt(1) : 0;
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
