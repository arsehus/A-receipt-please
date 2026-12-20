package kz.iitu.banker.db;

import kz.iitu.banker.model.Client;
import kz.iitu.banker.logic.StatementReport;
import kz.iitu.banker.model.ClientTruth;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.stream.Collectors;

/**
 * Архив заявок. После решения (или конца смены) в одной транзакции: снимок заявки попадает в {@code application},
 * запись о решении дублируется в прежнюю таблицу {@code history} (совместимость), выданный кредит записывается в
 * {@code loan}, а временные строки {@code client}/{@code txn} удаляются. История не теряется.
 */
public final class ApplicationDao {
    /** Данные об исходе заявки, которых нет в самом клиенте. */
    public record ArchiveInfo(int day, int seq, int shownMinute, int decidedMinute, String status,
                              Boolean approved, Boolean correct, boolean willRepay, long dueTick, String loanNote) {
        public static final String DECIDED = "DECIDED";
        public static final String EXPIRED = "EXPIRED";
    }

    private final Database db;

    public ApplicationDao(Database db) {
        this.db = db;
    }

    public void archive(Client c, ArchiveInfo info) {
        ClientTruth t = c.getTruth();
        boolean decided = ArchiveInfo.DECIDED.equals(info.status());
        boolean approved = decided && Boolean.TRUE.equals(info.approved());
        db.transaction(conn -> {
            String sql = "INSERT INTO application(id, day, seq, shown_minute, decided_minute, status, full_name, female, age, birth_date," +
                    "profession, employer, fin_state, reason, life_situation, vip, avatar_seed, product, amount, term, payment," +
                    "actual_income, declared_income, existing_debt_payment, balance, stmt_avg_income, penalty_count," +
                    "suspicious_count, overdue, casino, violated_rules, violations, correct_decision, risk_score, risk_category," +
                    "repay_probability, player_decision, correct, outcome, will_repay, due_tick, outcome_day, " +
                    "forged_field, checked_fields, detected, estimate, monthly_free, pti) " +
                    "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                int i = 1;
                ps.setLong(i++, c.getId());
                ps.setInt(i++, info.day());
                ps.setInt(i++, info.seq());
                ps.setInt(i++, info.shownMinute());
                ps.setInt(i++, info.decidedMinute());
                ps.setString(i++, info.status());
                ps.setString(i++, c.getFullName());
                ps.setInt(i++, c.isFemale() ? 1 : 0);
                ps.setInt(i++, c.getAge());
                ps.setString(i++, c.getBirthDate());
                ps.setString(i++, c.getProfession());
                ps.setString(i++, c.getEmployer());
                ps.setString(i++, c.getFinancialState());
                ps.setString(i++, c.getReason());
                ps.setString(i++, c.getLifeSituation());
                ps.setInt(i++, c.isVip() ? 1 : 0);
                ps.setInt(i++, c.getAvatarSeed());
                ps.setString(i++, c.getProduct().name());
                ps.setLong(i++, c.getAmount());
                ps.setInt(i++, c.getTermMonths());
                ps.setLong(i++, c.monthlyPayment());
                ps.setLong(i++, c.getMonthlyIncome());
                ps.setLong(i++, c.getCertIncome());
                ps.setLong(i++, c.getExistingDebtPayment());
                ps.setLong(i++, c.getBalance());
                ps.setLong(i++, c.avgMonthlyIncome());
                ps.setInt(i++, c.penaltyCount());
                ps.setInt(i++, c.suspiciousCount());
                ps.setInt(i++, c.getOverdueCount());
                ps.setInt(i++, c.getCasinoCount());
                ps.setString(i++, t == null ? "" : t.violatedRuleIds().stream().map(String::valueOf).collect(Collectors.joining(",")));
                ps.setString(i++, t == null ? "" : String.join("; ", t.violations()));
                ps.setString(i++, t == null ? null : (t.shouldApprove() ? "APPROVE" : "DENY"));
                if (t == null) ps.setNull(i++, Types.INTEGER); else ps.setInt(i++, t.riskScore());
                ps.setString(i++, t == null ? null : t.riskCategory().name());
                if (t == null) ps.setNull(i++, Types.REAL); else ps.setDouble(i++, t.repayProbability());
                if (decided) ps.setString(i++, approved ? "APPROVE" : "DENY"); else ps.setNull(i++, Types.VARCHAR);
                if (decided && info.correct() != null) ps.setInt(i++, info.correct() ? 1 : 0); else ps.setNull(i++, Types.INTEGER);
                ps.setString(i++, approved ? "PENDING" : "NONE");
                if (approved) ps.setInt(i++, info.willRepay() ? 1 : 0); else ps.setNull(i++, Types.INTEGER);
                if (approved) ps.setLong(i++, info.dueTick()); else ps.setNull(i++, Types.INTEGER);
                ps.setNull(i++, Types.INTEGER);
                var inspection = c.inspection();
                ps.setString(i++, inspection.forgery() == null ? null : inspection.forgery().name());
                ps.setString(i++, inspection.progress());
                ps.setBoolean(i++, inspection.detected());
                StatementReport analysis = StatementReport.of(c);
                ps.setInt(i++, analysis.chance());
                ps.setLong(i++, analysis.free());
                ps.setDouble(i, analysis.pti());
                ps.executeUpdate();
            }
            if (decided) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO history(day, client_name, product, amount, decision, correct) VALUES(?,?,?,?,?,?)")) {
                    ps.setInt(1, info.day());
                    ps.setString(2, c.getFullName());
                    ps.setString(3, c.getProduct().label());
                    ps.setLong(4, c.getAmount());
                    ps.setString(5, approved ? "APPROVED" : "DENIED");
                    ps.setInt(6, Boolean.TRUE.equals(info.correct()) ? 1 : 0);
                    ps.executeUpdate();
                }
            }
            if (approved) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO loan(client_name, vip, amount, day_issued, due_tick, will_repay, status, note, application_id) " +
                                "VALUES(?,?,?,?,?,?,'ACTIVE',?,?)")) {
                    ps.setString(1, c.getFullName());
                    ps.setInt(2, c.isVip() ? 1 : 0);
                    ps.setLong(3, c.getAmount());
                    ps.setInt(4, info.day());
                    ps.setLong(5, info.dueTick());
                    ps.setInt(6, info.willRepay() ? 1 : 0);
                    ps.setString(7, info.loanNote());
                    ps.setLong(8, c.getId());
                    ps.executeUpdate();
                }
            }
            try (PreparedStatement a = conn.prepareStatement("DELETE FROM txn WHERE client_id = ?");
                 PreparedStatement b = conn.prepareStatement("DELETE FROM client WHERE id = ?")) {
                a.setLong(1, c.getId());
                a.executeUpdate();
                b.setLong(1, c.getId());
                b.executeUpdate();
            }
            return null;
        });
    }

    /** Исход выданного кредита: вернул / не вернул. Обновляет архив и таблицу кредитов. */
    public void setOutcome(long applicationId, boolean repaid, int day) {
        db.transaction(conn -> {
            try (PreparedStatement a = conn.prepareStatement("UPDATE application SET outcome = ?, outcome_day = ? WHERE id = ?");
                 PreparedStatement b = conn.prepareStatement("UPDATE loan SET status = ? WHERE application_id = ?")) {
                a.setString(1, repaid ? "REPAID" : "DEFAULTED");
                a.setInt(2, day);
                a.setLong(3, applicationId);
                a.executeUpdate();
                b.setString(1, repaid ? "REPAID" : "DEFAULTED");
                b.setLong(2, applicationId);
                b.executeUpdate();
            }
            return null;
        });
    }

    public void addReputationEvent(int day, int minute, int delta, String reason, Long applicationId) {
        db.transaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO reputation_event(day, minute, delta, reason, application_id) VALUES(?,?,?,?,?)")) {
                ps.setInt(1, day);
                ps.setInt(2, minute);
                ps.setInt(3, delta);
                ps.setString(4, reason);
                if (applicationId == null) ps.setNull(5, Types.INTEGER); else ps.setLong(5, applicationId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public int count() {
        return scalar("SELECT COUNT(*) FROM application");
    }

    public int countByDay(int day) {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement("SELECT COUNT(*) FROM application WHERE day = ?")) {
                ps.setInt(1, day);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private int scalar(String sql) {
        synchronized (db) {
            try (Statement st = db.connection().createStatement(); ResultSet rs = st.executeQuery(sql)) {
                return rs.next() ? rs.getInt(1) : 0;
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
