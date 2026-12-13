package com.rawnaq.anime;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

public class MainActivity extends Activity {

    private static final int REQ_TREE = 11;
    private static final int REQ_COVER = 12;

    private WebView web;
    private FrameLayout rootView;
    private volatile boolean pageLoaded = false;
    private String lastError = "";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String pendingCoverFor = null;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        rootView = root;
        root.setBackgroundColor(0xFF07080C);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setSupportZoom(false);
        s.setLoadWithOverviewMode(false);
        s.setTextZoom(100);
        web.setBackgroundColor(0xFF07080C);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                pageLoaded = true;
                removeErrorOverlay();
            }

            @Override
            public void onReceivedError(WebView v, int errorCode, String description, String failingUrl) {
                lastError = description == null ? ("كود " + errorCode) : description;
                if (failingUrl != null && failingUrl.contains("android_asset")) {
                    ui.postDelayed(new Runnable() {
                        public void run() { if (!pageLoaded) showErrorOverlay(); }
                    }, 1200);
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "App");
        web.loadUrl("file:///android_asset/ui/index.html");
        ui.postDelayed(new Runnable() {
            public void run() { if (!pageLoaded) showErrorOverlay(); }
        }, 9000);
    }

    /** لو الواجهة ما اتحمّلتش لأي سبب، بنعرض رسالة واضحة بدل شاشة سودة. */
    private void showErrorOverlay() {
        if (rootView == null || pageLoaded) return;
        if (rootView.findViewWithTag("loaderr") != null) return;
        LinearLayout box = new LinearLayout(this);
        box.setTag("loaderr");
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(android.view.Gravity.CENTER);
        box.setBackgroundColor(0xFF07080C);
        box.setPadding(48, 48, 48, 48);

        TextView t = new TextView(this);
        t.setText("الواجهة مش بتحمّل على الجهاز ده.\n\n" +
                (lastError.length() > 0 ? "السبب: " + lastError + "\n\n" : "") +
                "جرّب تحديث تطبيق Android System WebView من متجر جوجل، وبعدها اضغط إعادة المحاولة.");
        t.setTextColor(0xFFF2EFE7);
        t.setTextSize(16);
        t.setGravity(android.view.Gravity.CENTER);
        box.addView(t);

        TextView btn = new TextView(this);
        btn.setText("إعادة المحاولة");
        btn.setTextColor(0xFF100D07);
        btn.setTextSize(16);
        btn.setGravity(android.view.Gravity.CENTER);
        btn.setBackgroundColor(0xFFD8B45A);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, 120);
        lp.topMargin = 32;
        btn.setLayoutParams(lp);
        btn.setPadding(40, 0, 40, 0);
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                removeErrorOverlay();
                pageLoaded = false;
                if (web != null) web.loadUrl("file:///android_asset/ui/index.html");
            }
        });
        box.addView(btn);

        rootView.addView(box, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private void removeErrorOverlay() {
        if (rootView == null) return;
        View v = rootView.findViewWithTag("loaderr");
        if (v != null) rootView.removeView(v);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) pushLibrary();
        final MainActivity self = this;
        new Thread(new Runnable() {
            public void run() {
                try {
                    if (LibraryStore.get(self).ideas().length() > 0) {
                        Ideas.flush(self);
                        pushLibrary();
                    }
                } catch (Exception ignored) { }
            }
        }).start();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    private void toast(final String m) {
        ui.post(new Runnable() {
            public void run() { Toast.makeText(MainActivity.this, m, Toast.LENGTH_SHORT).show(); }
        });
    }

    private void pushLibrary() {
        final String json = LibraryStore.get(this).json();
        ui.post(new Runnable() {
            public void run() {
                if (web == null) return;
                web.evaluateJavascript("window.onLibraryChanged(" + JSONObject.quote(json) + ");", null);
            }
        });
    }

    /* ---------------- folder / cover pickers ---------------- */

    private void startFolderPicker() {
        ui.post(new Runnable() {
            public void run() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                try {
                    startActivityForResult(i, REQ_TREE);
                } catch (Exception e) {
                    toast("مفيش تطبيق ملفات متاح");
                }
            }
        });
    }

    private void startCoverPicker(final String seriesId) {
        ui.post(new Runnable() {
            public void run() {
                pendingCoverFor = seriesId;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivityForResult(i, REQ_COVER);
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) {
            if (req == REQ_TREE) {
                ui.post(new Runnable() {
                    public void run() {
                        if (web != null) web.evaluateJavascript("window.onScanDone && window.onScanDone();", null);
                    }
                });
            }
            return;
        }
        final Uri uri = data.getData();
        if (req == REQ_TREE) {
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) { }
            new Thread(new Runnable() {
                public void run() {
                    try {
                        JSONObject s = Scanner.scan(MainActivity.this, uri);
                        int eps = 0;
                        org.json.JSONArray seasons = s.optJSONArray("seasons");
                        for (int i = 0; seasons != null && i < seasons.length(); i++) {
                            org.json.JSONArray e = seasons.optJSONObject(i).optJSONArray("episodes");
                            eps += e == null ? 0 : e.length();
                        }
                        if (eps == 0) {
                            toast("المجلد ده مفيش فيه أي فيديو");
                            ui.post(new Runnable() {
                                public void run() {
                                    if (web != null) web.evaluateJavascript("window.onScanDone && window.onScanDone();", null);
                                }
                            });
                            return;
                        }
                        LibraryStore.get(MainActivity.this).addOrReplace(s);
                        pushLibrary();
                    } catch (Exception e) {
                        toast("مشكلة في قراءة المجلد: " + e.getMessage());
                        ui.post(new Runnable() {
                            public void run() {
                                if (web != null) web.evaluateJavascript("window.onScanDone && window.onScanDone();", null);
                            }
                        });
                    }
                }
            }).start();
        } else if (req == REQ_COVER && pendingCoverFor != null) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) { }
            JSONObject patch = new JSONObject();
            try { patch.put("coverPath", uri.toString()); } catch (Exception ignored) { }
            LibraryStore.get(this).updateSeries(pendingCoverFor, patch.toString());
            pendingCoverFor = null;
            pushLibrary();
        }
    }

    /* ---------------- JS bridge ---------------- */

    public class Bridge {

        @JavascriptInterface
        public String getLibrary() { return LibraryStore.get(MainActivity.this).json(); }

        @JavascriptInterface
        public String appInfo() {
            JSONObject o = new JSONObject();
            try {
                o.put("version", getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
                o.put("platform", "Android");
                o.put("name", "رونق الأنمي");
            } catch (Exception ignored) { }
            return o.toString();
        }

        @JavascriptInterface
        public String getCover(String id) {
            JSONObject s = LibraryStore.get(MainActivity.this).findSeries(id);
            if (s == null) return "";
            return ImageUtil.dataUrl(MainActivity.this, s.optString("coverPath"), 420);
        }

        @JavascriptInterface
        public void pickFolder() { startFolderPicker(); }

        @JavascriptInterface
        public void pickCover(String id) { startCoverPicker(id); }

        @JavascriptInterface
        public String removeSeries(String id) { return LibraryStore.get(MainActivity.this).removeSeries(id); }

        @JavascriptInterface
        public String updateSeries(String id, String patch) { return LibraryStore.get(MainActivity.this).updateSeries(id, patch); }

        @JavascriptInterface
        public String setSources(String j) { return LibraryStore.get(MainActivity.this).setSources(j); }

        @JavascriptInterface
        public String setFavorites(String j) { return LibraryStore.get(MainActivity.this).setFavorites(j); }

        @JavascriptInterface
        public String queueIdea(String name, String text) {
            return LibraryStore.get(MainActivity.this).queueIdea(name, text);
        }

        /** يحفظ الاقتراح فورًا، والإرسال بيحصل في الخلفية (عشان الواجهة متتعلّقش). */
        @JavascriptInterface
        public String sendIdea(final String name, final String text) {
            LibraryStore.get(MainActivity.this).queueIdea(name, text);
            final MainActivity self = MainActivity.this;
            new Thread(new Runnable() {
                public void run() {
                    try {
                        Ideas.flush(self);
                        pushLibrary();
                    } catch (Exception ignored) { }
                }
            }).start();
            return "queued";
        }

        @JavascriptInterface
        public void saveSettings(String j) { LibraryStore.get(MainActivity.this).saveSettings(j); }

        @JavascriptInterface
        public String clearProgress() { return LibraryStore.get(MainActivity.this).clearProgress(); }

        @JavascriptInterface
        public void playEpisode(String id) {
            final String eid = id;
            ui.post(new Runnable() {
                public void run() {
                    Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                    i.putExtra("episode_id", eid);
                    startActivity(i);
                }
            });
        }

        @JavascriptInterface
        public void openSite(final String url, final String name) {
            ui.post(new Runnable() {
                public void run() {
                    Intent i = new Intent(MainActivity.this, BrowserActivity.class);
                    i.putExtra("url", url);
                    i.putExtra("name", name);
                    startActivity(i);
                }
            });
        }

        @JavascriptInterface
        public void openBrowser(final String url) {
            ui.post(new Runnable() {
                public void run() {
                    Intent i = new Intent(MainActivity.this, BrowserActivity.class);
                    if (url != null && url.length() > 0) i.putExtra("url", url);
                    startActivity(i);
                }
            });
        }

        @JavascriptInterface
        public void toastMsg(final String m) { toast(m); }
    }
}
