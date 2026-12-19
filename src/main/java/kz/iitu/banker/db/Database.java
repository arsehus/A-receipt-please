package kz.iitu.banker.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Подключение к SQLite: создаёт таблицы и заполняет справочник параметров клиентов.
 * Файл базы (banker.db) лежит рядом с игрой — его можно открыть любым SQLite-просмотрщиком.
 */
public final class Database implements AutoCloseable {
    private final Connection connection;

    public Database(String path) {
        try {
            Class.forName("org.sqlite.JDBC"); // явная регистрация драйвера SQLite
            connection = DriverManager.getConnection("jdbc:sqlite:" + path);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("PRAGMA synchronous = OFF");
            }
            createSchema();
            seedParamsIfEmpty();
        } catch (SQLException | ClassNotFoundException e) {
            throw new IllegalStateException("Не удалось открыть базу данных: " + e.getMessage(), e);
        }
    }

    public Connection connection() {
        return connection;
    }

    private void createSchema() throws SQLException {
        try (Statement st = connection.createStatement()) {
            // справочник: профессии, состояния, причины, жизненные ситуации (по 15-20 вариантов)
            st.execute("CREATE TABLE IF NOT EXISTS param(" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL, value TEXT NOT NULL," +
                    "num1 REAL NOT NULL DEFAULT 0, num2 REAL NOT NULL DEFAULT 0, tag TEXT NOT NULL DEFAULT ''," +
                    "UNIQUE(category, value))");
            // последние использованные параметры: чтобы клиенты не повторялись
            st.execute("CREATE TABLE IF NOT EXISTS recent_param(" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL, value TEXT NOT NULL)");
            // клиенты в очереди (после обработки строка удаляется)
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
    }

    private void seedParamsIfEmpty() throws SQLException {
        try (Statement st = connection.createStatement();
             var rs = st.executeQuery("SELECT COUNT(*) FROM param")) {
            if (rs.next() && rs.getInt(1) > 0) return;
        }
        String sql = "INSERT OR IGNORE INTO param(category, value, num1, num2, tag) VALUES(?,?,?,?,?)";
        connection.setAutoCommit(false);
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (String[] row : ParamSeed.ROWS) {
                ps.setString(1, row[0]);
                ps.setString(2, row[1]);
                ps.setDouble(3, Double.parseDouble(row[2]));
                ps.setDouble(4, Double.parseDouble(row[3]));
                ps.setString(5, row[4]);
                ps.addBatch();
            }
            ps.executeBatch();
            connection.commit();
        } finally {
            connection.setAutoCommit(true);
        }
    }

    /** Новая игра: чистим игровые таблицы, справочник и настройки остаются. */
    public void resetGame() {
        try (Statement st = connection.createStatement()) {
            st.execute("DELETE FROM txn");
            st.execute("DELETE FROM client");
            st.execute("DELETE FROM loan");
            st.execute("DELETE FROM history");
            st.execute("DELETE FROM recent_param");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // при выходе ошибка закрытия не важна
        }
    }
}
