package com.rawnaq.anime;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * إرسال اقتراح فكرة عبر Web3Forms.
 * مسارين: طلب HTTP مباشر، ولو فشل (حماية Cloudflare بترفض الطلبات اللي مش من متصفح)
 * بنفتح صفحة الإرسال في محرك المتصفح المدمج ونبعت منها.
 */
public class Ideas {

    static final String ENDPOINT = "https://api.web3forms.com/submit";
    static final String ACCESS_KEY = "b2d4496b-895c-4de0-b7c0-6150181912a1";
    static final String APP = "رونق الأنمي";
    static final String ORIGIN = "https://seemoova-source.github.io";
    static final String PAGE = ORIGIN + "/rawnaq-anime/idea-send.html";

    static String version(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "1.5.1"; }
    }

    static JSONObject payload(Context c, String name, String text) {
        JSONObject b = new JSONObject();
        try {
            b.put("access_key", ACCESS_KEY);
            b.put("subject", APP + " v" + version(c) + " · اقتراح فكرة");
            b.put("from_name", APP);
            b.put("app", APP);
            b.put("version", version(c));
            b.put("name", name == null ? "" : name);
            b.put("idea", text == null ? "" : text);
            b.put("botcheck", "");
        } catch (Exception ignored) { }
        return b;
    }

    /** المسار الأول: طلب HTTP مباشر. */
    static boolean post(Context c, JSONObject b) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(ENDPOINT).openConnection();
            con.setRequestMethod("POST");
            con.setConnectTimeout(10000);
            con.setReadTimeout(15000);
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            con.setRequestProperty("Accept", "application/json");
            con.setRequestProperty("Origin", ORIGIN);
            con.setRequestProperty("Referer", ORIGIN + "/rawnaq-anime/");
            con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36");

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

    /** المسار التاني: صفحة الإرسال في محرك المتصفح المدمج. */
    static boolean postViaBrowser(final Activity act, final JSONObject b) {
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] ok = new boolean[] { false };
        act.runOnUiThread(new Runnable() {
            public void run() {
                final WebView wv = new WebView(act);
                final Handler h = new Handler(Looper.getMainLooper());
                try {
                    WebSettings s = wv.getSettings();
                    s.setJavaScriptEnabled(true);
                    s.setDomStorageEnabled(true);
                    wv.setVisibility(WebView.INVISIBLE);
                    wv.addJavascriptInterface(new Object() {
                        @JavascriptInterface
                        public void done(String v) {
                            ok[0] = "true".equals(v);
                            latch.countDown();
                        }
                    }, "RawnaqIdea");
                    wv.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            try {
                                view.evaluateJavascript("window.rawnaqSend(" + b.toString() + ")", null);
                            } catch (Exception e) {
                                latch.countDown();
                            }
                        }
                    });
                    wv.loadUrl(PAGE);
                    h.postDelayed(new Runnable() {
                        public void run() { latch.countDown(); }
                    }, 30000);
                } catch (Exception e) {
                    latch.countDown();
                }
            }
        });
        try { latch.await(35, TimeUnit.SECONDS); } catch (Exception ignored) { }
        return ok[0];
    }

    /** إرسال واحد بالمسارين. */
    static boolean sendOne(Context c, String name, String text) {
        JSONObject b = payload(c, name, text);
        if (post(c, b)) return true;
        if (c instanceof Activity) return postViaBrowser((Activity) c, b);
        return false;
    }

    /** يحاول يبعت كل الاقتراحات المعلّقة، ويمسح اللي اتبعت. */
    static void flush(Context c) {
        LibraryStore st = LibraryStore.get(c);
        JSONArray arr = st.ideas();
        for (int i = arr.length() - 1; i >= 0; i--) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if (sendOne(c, o.optString("name"), o.optString("text"))) st.removeIdea(o.optString("id"));
            else break;
        }
    }
}
