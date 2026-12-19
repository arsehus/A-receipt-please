package kz.iitu.banker.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Подключение к SQLite: версионированные миграции схемы и заполнение справочника параметров клиентов.
 * Файл базы (banker.db) лежит рядом с игрой: его можно открыть любым SQLite-просмотрщиком.
 * <p>
 * Потоки: используется одно {@link Connection}; все методы DAO и {@link #transaction} синхронизированы по этому
 * объекту, поэтому база безопасно используется и из JavaFX-потока, и из потока записи движка.
 */
public final class Database implements AutoCloseable {
    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private final Connection connection;

    public Database(String path) {
        try {
            Class.forName("org.sqlite.JDBC"); // явная регистрация драйвера SQLite
            connection = DriverManager.getConnection("jdbc:sqlite:" + path);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("PRAGMA synchronous = OFF");
            }
            Migrations.migrate(this, path);
            seedParamsIfEmpty();
        } catch (SQLException | ClassNotFoundException e) {
            throw new IllegalStateException("Не удалось открыть базу данных: " + e.getMessage(), e);
        }
    }

    public Connection connection() {
        return connection;
    }

    /** Версия схемы базы (максимальная применённая миграция). */
    public synchronized int schemaVersion() {
        try {
            return Migrations.currentVersion(connection);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Выполняет несколько связанных изменений атомарно: либо всё, либо ничего. */
    public synchronized <T> T transaction(SqlWork<T> work) {
        try {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException ignored) {
                    // откат не удался - исходная ошибка важнее
                }
                throw e instanceof RuntimeException re ? re : new IllegalStateException(e);
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private void seedParamsIfEmpty() throws SQLException {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM param")) {
            if (rs.next() && rs.getInt(1) > 0) return;
        }
        String sql = "INSERT OR IGNORE INTO param(category, value, num1, num2, tag) VALUES(?,?,?,?,?)";
        transaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (String[] row : ParamSeed.ROWS) {
                    ps.setString(1, row[0]);
                    ps.setString(2, row[1]);
                    ps.setDouble(3, Double.parseDouble(row[2]));
                    ps.setDouble(4, Double.parseDouble(row[3]));
                    ps.setString(5, row[4]);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    /** Новая игра: чистим игровые таблицы (включая архив заявок); справочник и настройки остаются. */
    public synchronized void resetGame() {
        transaction(conn -> {
            try (Statement st = conn.createStatement()) {
                st.execute("DELETE FROM txn");
                st.execute("DELETE FROM client");
                st.execute("DELETE FROM loan");
                st.execute("DELETE FROM history");
                st.execute("DELETE FROM application");
                st.execute("DELETE FROM reputation_event");
                st.execute("DELETE FROM recent_param");
            }
            return null;
        });
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // при выходе ошибка закрытия не важна
        }
    }
}
