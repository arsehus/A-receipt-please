package kz.iitu.banker.db;

import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.Transaction;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Клиенты в очереди. Когда заявка обработана — запись и её выписка полностью удаляются. */
public final class ClientDao {
    private final Database db;

    public ClientDao(Database db) {
        this.db = db;
    }

    public void insert(Client c) {
        String sql = "INSERT INTO client(full_name, female, age, birth_date, profession, employer, fin_state, reason," +
                "life_situation, income, balance, product, amount, term, vip, avatar_seed, overdue, casino," +
                "cert_income, cert_employer, id_name, id_birth, id_number, id_expiry) " +
                "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try {
            db.connection().setAutoCommit(false);
            try (PreparedStatement ps = db.connection().prepareStatement(sql)) {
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
                ps.executeUpdate();
            }
            try (Statement st = db.connection().createStatement();
                 ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                if (rs.next()) c.setId(rs.getLong(1));
            }
            try (PreparedStatement ps = db.connection().prepareStatement(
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
            db.connection().commit();
        } catch (SQLException e) {
            try {
                db.connection().rollback();
            } catch (SQLException ignored) {
                // ничего не поделать
            }
            throw new IllegalStateException(e);
        } finally {
            try {
                db.connection().setAutoCommit(true);
            } catch (SQLException ignored) {
                // ничего не поделать
            }
        }
    }

    /** «Обнуление» данных клиента после обработки заявки. */
    public void delete(long id) {
        try (PreparedStatement a = db.connection().prepareStatement("DELETE FROM txn WHERE client_id = ?");
             PreparedStatement b = db.connection().prepareStatement("DELETE FROM client WHERE id = ?")) {
            a.setLong(1, id);
            a.executeUpdate();
            b.setLong(1, id);
            b.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public void deleteAll() {
        try (Statement st = db.connection().createStatement()) {
            st.execute("DELETE FROM txn");
            st.execute("DELETE FROM client");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public int count() {
        try (Statement st = db.connection().createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM client")) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
