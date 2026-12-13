package com.rawnaq.anime;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** إرسال اقتراح فكرة عبر Web3Forms: مفتاح عام مخصص لكود العميل. */
public class Ideas {

    static final String ENDPOINT = "https://api.web3forms.com/submit";
    static final String ACCESS_KEY = "b2d4496b-895c-4de0-b7c0-6150181912a1";
    static final String APP = "رونق الأنمي";
    static final String ORIGIN = "https://seemoova-source.github.io";

    static String version(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "1.4"; }
    }

    /** يرجّع true لو الخدمة قبلت الرسالة. */
    static boolean post(Context c, String name, String text) {
        HttpURLConnection con = null;
        try {
            JSONObject b = new JSONObject();
            b.put("access_key", ACCESS_KEY);
            b.put("subject", APP + " v" + version(c) + " · اقتراح فكرة");
            b.put("from_name", APP);
            b.put("app", APP);
            b.put("version", version(c));
            b.put("name", name == null ? "" : name);
            b.put("idea", text == null ? "" : text);
            b.put("botcheck", "");

            con = (HttpURLConnection) new URL(ENDPOINT).openConnection();
            con.setRequestMethod("POST");
            con.setConnectTimeout(15000);
            con.setReadTimeout(20000);
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            con.setRequestProperty("Accept", "application/json");
            con.setRequestProperty("Origin", ORIGIN);
            con.setRequestProperty("Referer", ORIGIN + "/");
            con.setRequestProperty("User-Agent", "RawnaqAnime/" + version(c) + " (Android)");

            OutputStream os = con.getOutputStream();
            os.write(b.toString().getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();

            int code = con.getResponseCode();
            InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                in.close();
            }
            return code == 200 && sb.toString().contains("\"success\":true");
        } catch (Exception e) {
            return false;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** يحاول يبعت كل الاقتراحات المعلّقة، ويمسح اللي اتبعت. */
    static void flush(Context c) {
        LibraryStore st = LibraryStore.get(c);
        JSONArray arr = st.ideas();
        for (int i = arr.length() - 1; i >= 0; i--) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            boolean ok = post(c, o.optString("name"), o.optString("text"));
            if (ok) st.removeIdea(o.optString("id"));
            else break;
        }
    }

    /** بيحفظ الاقتراح الأول، وبعدين يحاول يبعته. يرجّع sent أو queued. */
    static String submit(Context c, String name, String text) {
        String id = LibraryStore.get(c).queueIdea(name, text);
        boolean ok = post(c, name, text);
        if (ok) { LibraryStore.get(c).removeIdea(id); return "sent"; }
        return "queued";
    }
}
