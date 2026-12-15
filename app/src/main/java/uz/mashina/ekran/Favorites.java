package uz.mashina.ekran;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Сақланган видео ва саҳифалар рўйхати (телефон хотирасида). */
public final class Favorites {

    public static final class Item {
        public final String title;
        public final String url;
        Item(String title, String url) { this.title = title; this.url = url; }
    }

    private static final String PREFS = "favorites";
    private static final String KEY = "items";

    private Favorites() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<Item> list(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Item(o.optString("t"), o.optString("u")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static boolean isSaved(Context c, String url) {
        if (url == null) return false;
        for (Item it : list(c)) if (url.equals(it.url)) return true;
        return false;
    }

    /** Сақланмаган бўлса сақлайди, сақланган бўлса ўчиради. Янги ҳолатни қайтаради. */
    public static boolean toggle(Context c, String title, String url) {
        if (url == null || url.isEmpty()) return false;
        List<Item> items = list(c);
        boolean removed = false;
        JSONArray a = new JSONArray();
        try {
            for (Item it : items) {
                if (url.equals(it.url)) { removed = true; continue; }
                a.put(new JSONObject().put("t", it.title).put("u", it.url));
            }
            if (!removed) {
                String t = (title == null || title.trim().isEmpty()) ? url : title.trim();
                a.put(new JSONObject().put("t", t).put("u", url));
            }
        } catch (Exception ignored) { }
        prefs(c).edit().putString(KEY, a.toString()).apply();
        return !removed;
    }
}
