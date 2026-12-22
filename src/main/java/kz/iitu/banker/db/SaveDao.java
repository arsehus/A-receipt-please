package kz.iitu.banker.db;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import kz.iitu.banker.logic.GameState;

import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/** Каждый снимок независим от рабочей партии. Настройки и справочник общие для всех партий. */
public final class SaveDao {
    // Порядок восстановления важен для внешнего ключа txn.client_id.
    static final List<String> TABLES = List.of("client", "txn", "loan", "history", "application",
            "reputation_event", "recent_param");
    private static final Gson JSON = new GsonBuilder()
            .registerTypeAdapter(LocalDate.class, (JsonSerializer<LocalDate>) (d, t, ctx) -> new JsonPrimitive(d.toString()))
            .registerTypeAdapter(LocalDate.class, (JsonDeserializer<LocalDate>) (json, t, ctx) -> LocalDate.parse(json.getAsString()))
            .create();

    public record Entry(long id, String name, String date, int day, int minute, int reputation) {}

    private final Database db;

    public SaveDao(Database db) { this.db = db; }

    public List<Entry> list() {
        return db.transaction(conn -> {
            List<Entry> saves = new ArrayList<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("""
                         SELECT id, name, strftime('%d.%m.%Y  %H:%M', created_at, 'localtime'), day, minute, reputation
                         FROM game_save ORDER BY id DESC
                         """)) {
                while (rs.next()) saves.add(new Entry(rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getInt(4), rs.getInt(5), rs.getInt(6)));
            }
            return saves;
        });
    }

    public long create(String name, GameState state) {
        if (name.isBlank()) throw new IllegalArgumentException("Укажите название сохранения");
        String json = JSON.toJson(state);
        return db.transaction(conn -> {
            try (var ps = conn.prepareStatement("INSERT INTO game_save(name, day, minute, reputation, state) VALUES(?,?,?,?,?)")) {
                ps.setString(1, name.strip());
                ps.setInt(2, state.today().day());
                ps.setInt(3, state.minute());
                ps.setInt(4, state.today().reputation());
                ps.setString(5, json);
                ps.executeUpdate();
            }
            try (Statement st = conn.createStatement()) {
                long id;
                try (ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                    rs.next();
                    id = rs.getLong(1);
                }
                for (String table : TABLES) {
                    st.executeUpdate("INSERT INTO saved_" + table + " SELECT " + id + ", * FROM " + table);
                }
                return id;
            }
        });
    }

    public GameState restore(long id) {
        return db.transaction(conn -> {
            GameState state;
            try (var ps = conn.prepareStatement("SELECT state FROM game_save WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalStateException("Сохранение не найдено");
                    state = JSON.fromJson(rs.getString(1), GameState.class);
                }
            }
            Database.clearGame(conn);
            try (Statement st = conn.createStatement()) {
                for (String table : TABLES) {
                    StringJoiner columns = new StringJoiner(",");
                    try (ResultSet rs = st.executeQuery("PRAGMA table_info(" + table + ")")) {
                        while (rs.next()) columns.add("\"" + rs.getString("name").replace("\"", "\"\"") + "\"");
                    }
                    st.executeUpdate("INSERT INTO " + table + " SELECT " + columns +
                            " FROM saved_" + table + " WHERE save_id = " + id);
                }
                try (ResultSet rs = st.executeQuery("SELECT id FROM client")) {
                    if (!rs.next() || rs.getLong(1) != state.client().getId() || rs.next()) {
                        throw new IllegalStateException("Не удалось восстановить текущую заявку");
                    }
                }
            }
            return state;
        });
    }

    public void delete(long id) {
        db.transaction(conn -> {
            try (Statement st = conn.createStatement()) {
                for (String table : TABLES) st.executeUpdate("DELETE FROM saved_" + table + " WHERE save_id = " + id);
                st.executeUpdate("DELETE FROM game_save WHERE id = " + id);
            }
            return null;
        });
    }
}
