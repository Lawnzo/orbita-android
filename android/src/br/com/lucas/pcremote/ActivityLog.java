package br.com.lucas.pcremote;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/** Local, bounded activity history. Never stores endpoints or credentials. */
final class ActivityLog {
    private final SharedPreferences preferences;
    private JSONArray entries;

    ActivityLog(Context context) {
        preferences = context.getSharedPreferences("activity", Context.MODE_PRIVATE);
        try { entries = new JSONArray(preferences.getString("entries", "[]")); }
        catch (Exception ignored) { entries = new JSONArray(); }
    }

    static String clean(String text) {
        if (text == null) return "";
        String value = text.replaceAll("(?i)Bearer\\s+[^\\s]+", "[credencial]")
            .replaceAll("(?i)(token|ticket|nonce|code|password)=([^&\\s]+)", "$1=[oculto]")
            .replaceAll("\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d+)?\\b", "[endereço]")
            .replaceAll("[\\r\\n\\t]+", " ");
        return value.length() > 300 ? value.substring(0, 300) + "…" : value;
    }

    synchronized void add(String action, String status, String detail) {
        try {
            JSONObject event = new JSONObject().put("time", System.currentTimeMillis())
                .put("action", clean(action)).put("status", clean(status)).put("detail", clean(detail));
            JSONArray updated = new JSONArray();
            for (int i = Math.max(0, entries.length() - 99); i < entries.length(); i++)
                updated.put(entries.getJSONObject(i));
            updated.put(event);
            entries = updated;
            preferences.edit().putString("entries", entries.toString()).apply();
        } catch (Exception ignored) { }
    }

    synchronized JSONArray snapshot() {
        try { return new JSONArray(entries.toString()); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    synchronized void clear() {
        entries = new JSONArray();
        preferences.edit().remove("entries").apply();
    }
}
