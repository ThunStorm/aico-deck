package local.aicodeck.pro8.cast;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class DeckSettings {
    static final int APP = 1, KEY = 3, VOLUME = 4;
    static final int LIMIT = 24;
    static final String[] ICONS = {"▣", "⌘", "♪", "★", "→", "●"};
    static final String[] SOURCES = {"应用窗口", "窗口所在显示器"};
    static final String[] QUALITIES = {"标准", "省资源", "文字优先", "自动"};
    static final String[] INPUTS = {"直接触控", "触控板", "虚拟鼠标"};
    static final String[] MODIFIERS = {"Command", "Option", "Control", "Shift"};
    static final int[] KEYS = {0,11,8,2,14,3,5,4,34,38,40,37,46,45,31,35,12,15,1,17,32,9,13,7,16,6,
        29,18,19,20,21,23,22,26,28,25,36,53,48,49,51,117,123,124,125,126,115,119,116,121,
        122,120,99,118,96,97,98,100,101,109,103,111};
    static final String[] KEY_NAMES = ("A B C D E F G H I J K L M N O P Q R S T U V W X Y Z 0 1 2 3 4 5 6 7 8 9 " +
        "Return Esc Tab Space Backspace Delete ← → ↓ ↑ Home End PageUp PageDown F1 F2 F3 F4 F5 F6 F7 F8 F9 F10 F11 F12").split(" ");

    static boolean validBundle(String bundle) {
        return bundle != null && bundle.length() <= 113 && bundle.matches("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+");
    }

    static int keyIndex(int code) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i] == code) return i;
        return -1;
    }

    private static int clamp(int option, int count) {
        return option >= 0 && option < count ? option : 0;
    }

    static final class Tile {
        final String title, bundle;
        final int kind, icon, key, modifiers;

        Tile(String title, String bundle, int kind, int icon, int key, int modifiers) {
            this.title = title;
            this.bundle = bundle;
            this.kind = kind;
            this.icon = icon;
            this.key = key;
            this.modifiers = modifiers;
        }

        static Tile read(JSONObject value) {
            String title = value.optString("title", "").trim();
            String bundle = value.optString("bundle", "");
            int kind = value.optInt("kind", -1), key = value.optInt("key", -1), modifiers = value.optInt("modifiers", -1);
            if (title.isEmpty() || title.length() > 40) return null;
            switch (kind) {
                case APP: if (!validBundle(bundle)) return null; break;
                case KEY: if (!validBundle(bundle) || keyIndex(key) < 0 || modifiers < 0 || modifiers > 15) return null; break;
                case VOLUME: if (key != 0 && key != 1) return null; break;
                default: return null;
            }
            return new Tile(title, bundle, kind, clamp(value.optInt("icon"), ICONS.length), key, modifiers);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("title", title).put("bundle", bundle).put("kind", kind)
                .put("icon", icon).put("key", key).put("modifiers", modifiers);
        }
    }

    static final class Profile {
        final int source, quality, input;

        Profile(int source, int quality, int input) {
            this.source = clamp(source, SOURCES.length);
            this.quality = clamp(quality, QUALITIES.length);
            this.input = clamp(input, INPUTS.length);
        }
    }

    private final SharedPreferences prefs;

    DeckSettings(Context context) {
        prefs = context.getSharedPreferences("control-deck-v1", Context.MODE_PRIVATE);
    }

    List<Tile> loadTiles() {
        try {
            String stored = prefs.getString("tiles", null);
            if (stored != null && stored.length() <= 16_384) {
                JSONObject data = new JSONObject(stored);
                if (data.optInt("version") == 1) {
                    JSONArray tiles = data.getJSONArray("tiles");
                    List<Tile> list = new ArrayList<>();
                    for (int i = 0; i < Math.min(LIMIT, tiles.length()); i++) {
                        JSONObject object = tiles.optJSONObject(i);
                        Tile tile = object == null ? null : Tile.read(object);
                        if (tile != null) list.add(tile);
                    }
                    return list;
                }
            }
        } catch (JSONException | ClassCastException ignored) {}
        List<Tile> defaults = new ArrayList<>();
        Collections.addAll(defaults,
            new Tile("访达", "com.apple.finder", APP, 0, 0, 0),
            new Tile("Safari", "com.apple.Safari", APP, 0, 0, 0),
            new Tile("调低音量", "", VOLUME, 2, 0, 0),
            new Tile("调高音量", "", VOLUME, 2, 1, 0));
        return defaults;
    }

    boolean saveTiles(List<Tile> tiles) {
        try {
            JSONArray data = new JSONArray();
            for (Tile tile : tiles) data.put(tile.json());
            prefs.edit().putString("tiles", new JSONObject().put("version", 1).put("tiles", data).toString()).apply();
            return true;
        } catch (JSONException ignored) { return false; }
    }

    Profile loadProfile(String bundle) {
        try {
            JSONObject profile = new JSONObject(prefs.getString("app." + bundle, "{}"));
            return new Profile(profile.optInt("source"), profile.optInt("quality"), profile.optInt("input"));
        } catch (JSONException | ClassCastException ignored) {
            return new Profile(0, 0, 0);
        }
    }

    void saveProfile(String bundle, Profile profile) {
        try {
            if (validBundle(bundle)) prefs.edit().putString("app." + bundle, new JSONObject()
                .put("source", profile.source).put("quality", profile.quality).put("input", profile.input).toString()).apply();
        } catch (JSONException ignored) {}
    }
}
