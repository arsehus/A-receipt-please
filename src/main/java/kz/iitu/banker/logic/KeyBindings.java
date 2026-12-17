package kz.iitu.banker.logic;

import javafx.scene.input.KeyCode;
import kz.iitu.banker.db.SettingsDao;

import java.util.EnumMap;
import java.util.Map;

/** Раскладка клавиш. Хранится в SQLite, поэтому переживает перезапуск игры. */
public final class KeyBindings {
    private final SettingsDao settings;
    private final Map<KeyAction, KeyCode> map = new EnumMap<>(KeyAction.class);

    public KeyBindings(SettingsDao settings) {
        this.settings = settings;
        for (KeyAction a : KeyAction.values()) {
            KeyCode code = a.defaultKey();
            try {
                code = KeyCode.valueOf(settings.get("key." + a.name(), a.defaultKey().name()));
            } catch (IllegalArgumentException ignored) {
                // повреждённое значение - остаётся клавиша по умолчанию
            }
            map.put(a, code);
        }
    }

    public KeyCode get(KeyAction action) {
        return map.get(action);
    }

    public KeyAction actionFor(KeyCode code) {
        for (Map.Entry<KeyAction, KeyCode> e : map.entrySet()) if (e.getValue() == code) return e.getKey();
        return null;
    }

    /** Назначает клавишу; если она была занята - действия меняются клавишами местами. */
    public void assign(KeyAction action, KeyCode code) {
        KeyAction other = actionFor(code);
        KeyCode old = map.get(action);
        if (other != null && other != action) {
            map.put(other, old);
            settings.put("key." + other.name(), old.name());
        }
        map.put(action, code);
        settings.put("key." + action.name(), code.name());
    }

    public void reset() {
        for (KeyAction a : KeyAction.values()) {
            map.put(a, a.defaultKey());
            settings.put("key." + a.name(), a.defaultKey().name());
        }
    }
}
