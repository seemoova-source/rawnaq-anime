package com.rawnaq.anime;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** كل بيانات المكتبة في ملف JSON واحد داخل مساحة التطبيق. */
public class LibraryStore {

    private static LibraryStore inst;
    private final File file;
    private JSONObject data;

    public static synchronized LibraryStore get(Context c) {
        if (inst == null) inst = new LibraryStore(c.getApplicationContext());
        return inst;
    }

    private LibraryStore(Context c) {
        file = new File(c.getFilesDir(), "library.json");
        data = load();
    }

    public static JSONObject fresh() {
        JSONObject o = new JSONObject();
        try {
            o.put("version", 1);
            o.put("series", new JSONArray());
            JSONObject st = new JSONObject();
            st.put("subScale", 1.0);
            st.put("subBg", true);
            st.put("autoNext", true);
            st.put("subColor", "#ffffff");
            o.put("settings", st);
            o.put("lastWatched", JSONObject.NULL);
        } catch (Exception ignored) { }
        return o;
    }

    private JSONObject load() {
        try {
            FileInputStream in = new FileInputStream(file);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return new JSONObject(new String(bo.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return fresh();
        }
    }

    public synchronized void save() {
        try {
            FileOutputStream out = new FileOutputStream(file);
            out.write(data.toString().getBytes(StandardCharsets.UTF_8));
            out.close();
        } catch (Exception ignored) { }
    }

    public synchronized JSONObject data() { return data; }
    public synchronized String json() { return data.toString(); }

    public synchronized JSONArray ideas() {
        JSONArray a = data.optJSONArray("ideas");
        if (a == null) { a = new JSONArray(); try { data.put("ideas", a); } catch (Exception ignored) { } }
        return a;
    }

    /** يحفظ اقتراح محليًا قبل أي إرسال، عشان مفيش اقتراح يضيع. */
    public synchronized String queueIdea(String name, String text) {
        String id = "idea" + System.currentTimeMillis();
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name == null ? "" : name);
            o.put("text", text == null ? "" : text);
            o.put("at", System.currentTimeMillis());
            ideas().put(o);
            save();
        } catch (Exception ignored) { }
        return id;
    }

    public synchronized void removeIdea(String id) {
        JSONArray arr = ideas();
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) out.put(o);
        }
        try { data.put("ideas", out); save(); } catch (Exception ignored) { }
    }

    public synchronized void markAllIdeasSent() {
        try { data.put("ideas", new JSONArray()); save(); } catch (Exception ignored) { }
    }

    public synchronized JSONArray favorites() {
        JSONArray a = data.optJSONArray("favorites");
        if (a == null) { a = new JSONArray(); try { data.put("favorites", a); } catch (Exception ignored) { } }
        return a;
    }

    public synchronized String setFavorites(String j) {
        try { data.put("favorites", new JSONArray(j)); save(); } catch (Exception ignored) { }
        return json();
    }

    /** يضيف/يشيل صفحة من المفضلة ويرجّع true لو بقت في المفضلة. */
    public synchronized boolean toggleFavoriteLink(String title, String url) {
        if (url == null || url.length() == 0) return false;
        JSONArray arr = favorites();
        String id = "fav" + Scanner.hash(url);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject f = arr.optJSONObject(i);
            if (f != null && id.equals(f.optString("id"))) {
                JSONArray out = new JSONArray();
                for (int k = 0; k < arr.length(); k++) if (k != i) out.put(arr.optJSONObject(k));
                try { data.put("favorites", out); save(); } catch (Exception ignored) { }
                return false;
            }
        }
        try {
            JSONObject f = new JSONObject();
            f.put("id", id);
            f.put("kind", "link");
            f.put("ref", url);
            f.put("title", title == null ? "" : title);
            f.put("note", "");
            f.put("addedAt", System.currentTimeMillis());
            arr.put(f);
            save();
            return true;
        } catch (Exception e) { return false; }
    }

    public synchronized boolean isFavoriteLink(String url) {
        String id = "fav" + Scanner.hash(url);
        JSONArray arr = favorites();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject f = arr.optJSONObject(i);
            if (f != null && id.equals(f.optString("id"))) return true;
        }
        return false;
    }

    public synchronized String setSources(String j) {
        try { data.put("sources", new org.json.JSONArray(j)); save(); } catch (Exception ignored) { }
        return json();
    }

    public synchronized JSONObject settings() {
        JSONObject s = data.optJSONObject("settings");
        if (s == null) { s = fresh().optJSONObject("settings"); try { data.put("settings", s); } catch (Exception ignored) { } }
        return s;
    }

    public synchronized void saveSettings(String j) {
        try { data.put("settings", new JSONObject(j)); save(); } catch (Exception ignored) { }
    }

    public synchronized JSONArray series() {
        JSONArray a = data.optJSONArray("series");
        if (a == null) { a = new JSONArray(); try { data.put("series", a); } catch (Exception ignored) { } }
        return a;
    }

    /** يرجّع {series, season, ep} أو null. */
    public synchronized JSONObject findEpisode(String id) {
        JSONArray arr = series();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            if (s == null) continue;
            JSONArray seasons = s.optJSONArray("seasons");
            if (seasons == null) continue;
            for (int j = 0; j < seasons.length(); j++) {
                JSONObject se = seasons.optJSONObject(j);
                if (se == null) continue;
                JSONArray eps = se.optJSONArray("episodes");
                if (eps == null) continue;
                for (int k = 0; k < eps.length(); k++) {
                    JSONObject e = eps.optJSONObject(k);
                    if (e != null && id.equals(e.optString("id"))) {
                        JSONObject r = new JSONObject();
                        try { r.put("series", s); r.put("season", se); r.put("ep", e); } catch (Exception ignored) { }
                        return r;
                    }
                }
            }
        }
        return null;
    }

    public synchronized JSONObject findSeries(String id) {
        JSONArray arr = series();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            if (s != null && id.equals(s.optString("id"))) return s;
        }
        return null;
    }

    public synchronized void addOrReplace(JSONObject s) {
        JSONArray arr = series();
        String id = s.optString("id");
        JSONObject old = findSeries(id);
        if (old != null) mergeProgress(s, old);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject cur = arr.optJSONObject(i);
            if (cur != null && id.equals(cur.optString("id"))) {
                try { arr.put(i, s); save(); } catch (Exception ignored) { }
                return;
            }
        }
        arr.put(s);
        save();
    }

    private void mergeProgress(JSONObject nu, JSONObject old) {
        try {
            JSONArray ns = nu.optJSONArray("seasons");
            if (ns == null) return;
            for (int i = 0; i < ns.length(); i++) {
                JSONArray eps = ns.getJSONObject(i).optJSONArray("episodes");
                if (eps == null) continue;
                for (int k = 0; k < eps.length(); k++) {
                    JSONObject e = eps.getJSONObject(k);
                    JSONObject o = findEpisodeIn(old, e.optString("id"));
                    if (o != null) {
                        e.put("posMs", o.optLong("posMs"));
                        e.put("durMs", o.optLong("durMs"));
                    }
                }
            }
            if (old.has("desc") && old.optString("desc").length() > 0) nu.put("desc", old.optString("desc"));
            if (old.has("title") && old.optString("title").length() > 0) nu.put("title", old.optString("title"));
            if (old.has("coverPath") && old.optString("coverPath").length() > 0) nu.put("coverPath", old.optString("coverPath"));
            nu.put("addedAt", old.optLong("addedAt", nu.optLong("addedAt")));
        } catch (Exception ignored) { }
    }

    private JSONObject findEpisodeIn(JSONObject s, String id) {
        JSONArray seasons = s.optJSONArray("seasons");
        if (seasons == null) return null;
        for (int j = 0; j < seasons.length(); j++) {
            JSONArray eps = seasons.optJSONObject(j) == null ? null : seasons.optJSONObject(j).optJSONArray("episodes");
            if (eps == null) continue;
            for (int k = 0; k < eps.length(); k++) {
                JSONObject e = eps.optJSONObject(k);
                if (e != null && id.equals(e.optString("id"))) return e;
            }
        }
        return null;
    }

    public synchronized void saveProgress(String episodeId, long pos, long dur) {
        JSONObject f = findEpisode(episodeId);
        if (f == null) return;
        try {
            JSONObject ep = f.getJSONObject("ep");
            JSONObject s = f.getJSONObject("series");
            long d = dur > 0 ? dur : ep.optLong("durMs");
            if (d > 0 && pos > d - 5000) pos = 0;
            ep.put("posMs", Math.max(0, pos));
            if (d > 0) ep.put("durMs", d);
            JSONObject lw = new JSONObject();
            lw.put("episodeId", episodeId);
            lw.put("seriesId", s.optString("id"));
            lw.put("posMs", Math.max(0, pos));
            lw.put("at", System.currentTimeMillis());
            data.put("lastWatched", lw);
            save();
        } catch (Exception ignored) { }
    }

    public synchronized String removeSeries(String id) {
        JSONArray arr = series();
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            if (s != null && !id.equals(s.optString("id"))) out.put(s);
        }
        try {
            data.put("series", out);
            JSONObject lw = data.optJSONObject("lastWatched");
            if (lw != null && id.equals(lw.optString("seriesId"))) data.put("lastWatched", JSONObject.NULL);
            save();
        } catch (Exception ignored) { }
        return json();
    }

    public synchronized String updateSeries(String id, String patch) {
        JSONObject s = findSeries(id);
        if (s != null) {
            try {
                JSONObject p = new JSONObject(patch);
                if (p.has("title")) s.put("title", p.optString("title"));
                if (p.has("desc")) s.put("desc", p.optString("desc"));
                if (p.has("coverPath")) s.put("coverPath", p.optString("coverPath"));
                save();
            } catch (Exception ignored) { }
        }
        return json();
    }

    public synchronized String clearProgress() {
        JSONArray arr = series();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            JSONArray seasons = s == null ? null : s.optJSONArray("seasons");
            if (seasons == null) continue;
            for (int j = 0; j < seasons.length(); j++) {
                JSONArray eps = seasons.optJSONObject(j) == null ? null : seasons.optJSONObject(j).optJSONArray("episodes");
                if (eps == null) continue;
                for (int k = 0; k < eps.length(); k++) {
                    JSONObject e = eps.optJSONObject(k);
                    if (e != null) { try { e.put("posMs", 0); } catch (Exception ignored) { } }
                }
            }
        }
        try { data.put("lastWatched", JSONObject.NULL); save(); } catch (Exception ignored) { }
        return json();
    }

    public synchronized void setLastWatched(JSONObject lw) {
        try { data.put("lastWatched", lw); save(); } catch (Exception ignored) { }
    }
}
