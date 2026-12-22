package kz.iitu.banker.db;

import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.Transaction;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Активная заявка (одна строка client и её выписка txn). После решения строки удаляются, а снимок уходит в архив application. */
public final class ClientDao {
    private final Database db;

    public ClientDao(Database db) {
        this.db = db;
    }

    public void insert(Client c) {
        String sql = "INSERT INTO client(full_name, female, age, birth_date, profession, employer, fin_state, reason," +
                "life_situation, income, balance, product, amount, term, vip, avatar_seed, overdue, casino," +
                "cert_income, cert_employer, id_name, id_birth, id_number, id_expiry, forged_field) " +
                "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        db.transaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                int i = 1;
                ps.setString(i++, c.getFullName());
                ps.setInt(i++, c.isFemale() ? 1 : 0);
                ps.setInt(i++, c.getAge());
                ps.setString(i++, c.getBirthDate());
                ps.setString(i++, c.getProfession());
                ps.setString(i++, c.getEmployer());
                ps.setString(i++, c.getFinancialState());
                ps.setString(i++, c.getReason());
                ps.setString(i++, c.getLifeSituation());
                ps.setLong(i++, c.getMonthlyIncome());
                ps.setLong(i++, c.getBalance());
                ps.setString(i++, c.getProduct().name());
                ps.setLong(i++, c.getAmount());
                ps.setInt(i++, c.getTermMonths());
                ps.setInt(i++, c.isVip() ? 1 : 0);
                ps.setInt(i++, c.getAvatarSeed());
                ps.setInt(i++, c.getOverdueCount());
                ps.setInt(i++, c.getCasinoCount());
                ps.setLong(i++, c.getCertIncome());
                ps.setString(i++, c.getCertEmployer());
                ps.setString(i++, c.getIdName());
                ps.setString(i++, c.getIdBirthDate());
                ps.setString(i++, c.getIdNumber());
                ps.setString(i++, c.getIdExpiry().toString());
                ps.setString(i, c.inspection().forgery() == null ? null : c.inspection().forgery().name());
                ps.executeUpdate();
            }
            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                if (rs.next()) c.setId(rs.getLong(1));
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO txn(client_id, seq, tx_date, descr, amount, balance_after, kind) VALUES(?,?,?,?,?,?,?)")) {
                int seq = 0;
                for (Transaction t : c.getStatement()) {
                    ps.setLong(1, c.getId());
                    ps.setInt(2, seq++);
                    ps.setString(3, t.date());
                    ps.setString(4, t.description());
                    ps.setLong(5, t.amount());
                    ps.setLong(6, t.balanceAfter());
                    ps.setString(7, t.kind().name());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    /** «Обнуление» данных клиента после обработки заявки. */
    public void delete(long id) {
        db.transaction(conn -> {
            try (PreparedStatement a = conn.prepareStatement("DELETE FROM txn WHERE client_id = ?");
                 PreparedStatement b = conn.prepareStatement("DELETE FROM client WHERE id = ?")) {
                a.setLong(1, id);
                a.executeUpdate();
                b.setLong(1, id);
                b.executeUpdate();
            }
            return null;
        });
    }

    public void deleteAll() {
        db.transaction(conn -> {
            try (Statement st = conn.createStatement()) {
                st.execute("DELETE FROM txn");
                st.execute("DELETE FROM client");
            }
            return null;
        });
    }

    public int count() {
        synchronized (db) {
            try (Statement st = db.connection().createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM client")) {
                return rs.next() ? rs.getInt(1) : 0;
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
