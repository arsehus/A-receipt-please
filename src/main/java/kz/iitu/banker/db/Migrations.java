package kz.iitu.banker.db;

import java.io.File;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Версионированные миграции SQLite (docs/DB_MIGRATIONS.md).
 * <ul>
 *   <li>v1 - прежняя схема игры (baseline). База без таблицы schema_migrations, но с таблицей param, считается версией 1.</li>
 *   <li>v2 - Этап 3: архив заявок application, события репутации reputation_event, loan.application_id.</li>
 * </ul>
 * Каждая миграция идёт в отдельной транзакции. Перед миграцией существующей базы делается копия «файл.bak-vN».
 * Данные пользователя и существующие таблицы не удаляются.
 */
final class Migrations {
    private Migrations() {}

    @FunctionalInterface
    interface Step {
        void apply(Statement st) throws SQLException;
    }

    record Migration(int version, String name, Step step) {}

    static final List<Migration> ALL = List.of(
            new Migration(1, "baseline: исходная схема игры", Migrations::v1),
            new Migration(2, "архив заявок, события репутации, loan.application_id", Migrations::v2),
            new Migration(3, "сверка выписок и финансовый анализ", Migrations::v3),
            new Migration(4, "сохранения игры", Migrations::v4));

    private static void v4(Statement st) throws SQLException {
        st.execute("""
                CREATE TABLE game_save(
                    id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    day INTEGER NOT NULL, minute INTEGER NOT NULL, reputation INTEGER NOT NULL,
                    state TEXT NOT NULL)
                """);
        for (String table : SaveDao.TABLES) {
            st.execute("CREATE TABLE saved_" + table + " AS SELECT 0 AS save_id, * FROM " + table + " WHERE 0");
            st.execute("CREATE INDEX idx_saved_" + table + " ON saved_" + table + "(save_id)");
        }
    }

    private static void v3(Statement st) throws SQLException {
        st.execute("ALTER TABLE client ADD COLUMN forged_field TEXT");
        st.execute("ALTER TABLE application ADD COLUMN forged_field TEXT");
        st.execute("ALTER TABLE application ADD COLUMN checked_fields TEXT");
        st.execute("ALTER TABLE application ADD COLUMN detected INTEGER");
        st.execute("ALTER TABLE application ADD COLUMN estimate INTEGER");
        st.execute("ALTER TABLE application ADD COLUMN monthly_free INTEGER");
        st.execute("ALTER TABLE application ADD COLUMN pti REAL");
    }

    static final int LATEST = ALL.get(ALL.size() - 1).version();

    static void migrate(Database db, String path) throws SQLException {
        Connection c = db.connection();
        int current = currentVersion(c);
        if (current > LATEST) {
            throw new IllegalStateException("База данных создана более новой версией игры (схема v" + current
                    + ", эта версия знает v" + LATEST + "). Обновите игру или используйте другой файл базы.");
        }
        if (current == LATEST) return;
        if (current >= 1) backup(c, path, current);

        try (Statement st = c.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS schema_migrations(version INTEGER PRIMARY KEY, name TEXT NOT NULL, applied_at TEXT NOT NULL)");
        }
        // пустая база: нужен baseline; база прежней версии: baseline только записывается (шаг идемпотентен)
        boolean needBaseline = current == 0 || !hasVersionRow(c, 1);
        for (Migration m : ALL) {
            boolean run = m.version() > current || (m.version() == 1 && needBaseline);
            if (!run) continue;
            db.transaction(conn -> {
                try (Statement st = conn.createStatement()) {
                    m.step().apply(st);
                    st.executeUpdate("INSERT OR IGNORE INTO schema_migrations(version, name, applied_at) VALUES(" + m.version()
                            + ", '" + m.name().replace("'", "''") + "', datetime('now'))");
                }
                return null;
            });
        }
    }

    /** 0 - пустая база; 1 - база прежней версии без таблицы миграций; иначе максимальная записанная версия. */
    static int currentVersion(Connection c) throws SQLException {
        if (tableExists(c, "schema_migrations")) {
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_migrations")) {
                int v = rs.next() ? rs.getInt(1) : 0;
                if (v > 0) return v;
            }
        }
        return tableExists(c, "param") ? 1 : 0;
    }

    private static boolean hasVersionRow(Connection c, int version) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT 1 FROM schema_migrations WHERE version = " + version)) {
            return rs.next();
        }
    }

    private static boolean tableExists(Connection c, String name) throws SQLException {
        try (var ps = c.prepareStatement("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Копия базы перед миграцией (VACUUM INTO). Существующая копия не перезаписывается. */
    private static void backup(Connection c, String path, int fromVersion) throws SQLException {
        if (path == null || path.isBlank() || path.equals(":memory:") || path.startsWith("file::memory:")) return;
        File target = new File(path + ".bak-v" + fromVersion);
        if (target.exists()) return;
        try (Statement st = c.createStatement()) {
            st.execute("VACUUM INTO '" + target.getPath().replace("'", "''") + "'");
        }
    }

    // ------------------------------------------------------------------ шаги

    private static void v1(Statement st) throws SQLException {
        // справочник: профессии, состояния, причины, жизненные ситуации (по 15-20 вариантов)
        st.execute("CREATE TABLE IF NOT EXISTS param(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL, value TEXT NOT NULL," +
                "num1 REAL NOT NULL DEFAULT 0, num2 REAL NOT NULL DEFAULT 0, tag TEXT NOT NULL DEFAULT ''," +
                "UNIQUE(category, value))");
        // последние использованные параметры: чтобы клиенты не повторялись
        st.execute("CREATE TABLE IF NOT EXISTS recent_param(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL, value TEXT NOT NULL)");
        // активная заявка (после решения строка переносится в архив application и удаляется)
        st.execute("CREATE TABLE IF NOT EXISTS client(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, full_name TEXT, female INTEGER, age INTEGER, birth_date TEXT," +
                "profession TEXT, employer TEXT, fin_state TEXT, reason TEXT, life_situation TEXT," +
                "income INTEGER, balance INTEGER, product TEXT, amount INTEGER, term INTEGER, vip INTEGER," +
                "avatar_seed INTEGER, overdue INTEGER, casino INTEGER, cert_income INTEGER, cert_employer TEXT," +
                "id_name TEXT, id_birth TEXT, id_number TEXT, id_expiry TEXT)");
        st.execute("CREATE TABLE IF NOT EXISTS txn(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, client_id INTEGER NOT NULL REFERENCES client(id) ON DELETE CASCADE," +
                "seq INTEGER, tx_date TEXT, descr TEXT, amount INTEGER, balance_after INTEGER, kind TEXT)");
        // выданные кредиты, которые ещё предстоит вернуть (или не вернуть)
        st.execute("CREATE TABLE IF NOT EXISTS loan(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, client_name TEXT, vip INTEGER, amount INTEGER," +
                "day_issued INTEGER, due_tick INTEGER, will_repay INTEGER, status TEXT, note TEXT)");
        st.execute("CREATE TABLE IF NOT EXISTS history(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, day INTEGER, client_name TEXT, product TEXT," +
                "amount INTEGER, decision TEXT, correct INTEGER)");
        st.execute("CREATE TABLE IF NOT EXISTS setting(k TEXT PRIMARY KEY, v TEXT)");
    }

    private static void v2(Statement st) throws SQLException {
        // Архив завершённых заявок: снимок анкеты и финансов, скрытая правда, решение игрока, корректность и исход.
        st.execute("CREATE TABLE IF NOT EXISTS application(" +
                "id INTEGER PRIMARY KEY," +                       // совпадает с client.id, уникален за всё время (AUTOINCREMENT)
                "day INTEGER NOT NULL, seq INTEGER NOT NULL, shown_minute INTEGER, decided_minute INTEGER," +
                "status TEXT NOT NULL," +                         // DECIDED | EXPIRED (смена закончилась до решения)
                "full_name TEXT, female INTEGER, age INTEGER, birth_date TEXT, profession TEXT, employer TEXT," +
                "fin_state TEXT, reason TEXT, life_situation TEXT, vip INTEGER, avatar_seed INTEGER," +
                "product TEXT, amount INTEGER, term INTEGER, payment INTEGER," +
                "actual_income INTEGER, declared_income INTEGER, existing_debt_payment INTEGER, balance INTEGER," +
                "stmt_avg_income INTEGER, penalty_count INTEGER, suspicious_count INTEGER, overdue INTEGER, casino INTEGER," +
                "violated_rules TEXT, violations TEXT, correct_decision TEXT," +
                "risk_score INTEGER, risk_category TEXT, repay_probability REAL," +
                "player_decision TEXT, correct INTEGER," +        // NULL, если заявка не была решена
                "outcome TEXT NOT NULL DEFAULT 'NONE'," +         // NONE | PENDING | REPAID | DEFAULTED
                "will_repay INTEGER, due_tick INTEGER, outcome_day INTEGER," +
                "created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
        st.execute("CREATE INDEX IF NOT EXISTS idx_application_day ON application(day)");
        st.execute("CREATE INDEX IF NOT EXISTS idx_application_outcome ON application(outcome)");
        st.execute("CREATE TABLE IF NOT EXISTS reputation_event(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, day INTEGER NOT NULL, minute INTEGER NOT NULL," +
                "delta INTEGER NOT NULL, reason TEXT NOT NULL, application_id INTEGER)");
        st.execute("ALTER TABLE loan ADD COLUMN application_id INTEGER");
    }
}
