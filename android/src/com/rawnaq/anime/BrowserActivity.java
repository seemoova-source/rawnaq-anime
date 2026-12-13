package com.rawnaq.anime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** متصفح داخلي: يفتح المواقع الرسمية، ويكتشف الفيديو المباشر ويسلّمه للمشغّل. */
public class BrowserActivity extends Activity {

    private static final String HOME = "file:///android_asset/ui/browser-home.html";
    private static final String[] MEDIA_EXT = {".mp4", ".m3u8", ".webm", ".mkv", ".mov", ".m4v", ".flv", ".ts", ".mp3", ".m4a"};
    private static final String[] SUB_EXT = {".vtt", ".srt", ".ass", ".ssa"};

    private WebView web;
    private EditText addr;
    private ProgressBar prog;
    private TextView bBack, bFwd, bReload, bMedia, bFav;

    private final Set<String> mediaUrls = Collections.synchronizedSet(new LinkedHashSet<String>());
    private final Set<String> subUrls = Collections.synchronizedSet(new LinkedHashSet<String>());
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private FrameLayout fullHolder;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.browser);
        web = (WebView) findViewById(R.id.web);
        addr = (EditText) findViewById(R.id.addr);
        prog = (ProgressBar) findViewById(R.id.prog);
        bBack = (TextView) findViewById(R.id.bBack);
        bFwd = (TextView) findViewById(R.id.bFwd);
        bReload = (TextView) findViewById(R.id.bReload);
        bMedia = (TextView) findViewById(R.id.bMedia);
        bFav = (TextView) findViewById(R.id.bFav);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                v.loadUrl(url);
                return true;
            }

            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                String u = req.getUrl() == null ? "" : req.getUrl().toString();
                sniff(u);
                return null;
            }

            @Override
            public void onPageStarted(WebView v, String url, Bitmap fav) {
                if (url != null && url.contains("rawnaq-anime/sent.html")) {
                    LibraryStore.get(BrowserActivity.this).markAllIdeasSent();
                    Toast.makeText(BrowserActivity.this, "اتبعث الاقتراح", Toast.LENGTH_SHORT).show();
                }
                prog.setVisibility(View.VISIBLE);
                if (url != null && !url.startsWith("file:///android_asset")) addr.setText(url);
                nav();
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                prog.setVisibility(View.GONE);
                nav();
                scanDom();
                syncFavStar();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                prog.setProgress(p);
                prog.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback cb) {
                if (customView != null) { cb.onCustomViewHidden(); return; }
                customView = view;
                customCb = cb;
                fullHolder = new FrameLayout(BrowserActivity.this);
                fullHolder.setBackgroundColor(0xFF000000);
                fullHolder.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                setContentView(fullHolder);
                getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                setContentView(R.layout.browser);
                web = (WebView) findViewById(R.id.web);
                rebind();
                customView = null;
                if (customCb != null) customCb.onCustomViewHidden();
                customCb = null;
            }
        });

        rebind();
        String url = getIntent().getStringExtra("url");
        web.loadUrl(url == null || url.length() == 0 ? HOME : url);
    }

    private void rebind() {
        addr = (EditText) findViewById(R.id.addr);
        prog = (ProgressBar) findViewById(R.id.prog);
        bBack = (TextView) findViewById(R.id.bBack);
        bFwd = (TextView) findViewById(R.id.bFwd);
        bReload = (TextView) findViewById(R.id.bReload);
        bMedia = (TextView) findViewById(R.id.bMedia);
        bFav = (TextView) findViewById(R.id.bFav);
        if (bFav != null) bFav.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleFav(); }
        });
        addr.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    go(addr.getText().toString());
                    return true;
                }
                return false;
            }
        });
        bBack.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (web.canGoBack()) web.goBack(); }
        });
        bFwd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (web.canGoForward()) web.goForward(); }
        });
        bReload.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { mediaUrls.clear(); subUrls.clear(); web.reload(); }
        });
        bMedia.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { scanDom(); chooseMedia(); }
        });
        findViewById(R.id.bHome).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { web.loadUrl(HOME); }
        });
        nav();
    }

    private void toggleFav() {
        if (web == null) return;
        String url = web.getUrl();
        String title = web.getTitle();
        if (url == null || url.length() == 0 || url.startsWith("file:///android_asset")) {
            Toast.makeText(this, "افتح صفحة الأول", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean on = LibraryStore.get(this).toggleFavoriteLink(title, url);
        if (bFav != null) bFav.setText(on ? "★" : "☆");
        Toast.makeText(this, on ? "اتضافت للمفضلة" : "اتشالت من المفضلة", Toast.LENGTH_SHORT).show();
    }

    private void syncFavStar() {
        if (bFav == null || web == null) return;
        String url = web.getUrl();
        bFav.setText(url != null && LibraryStore.get(this).isFavoriteLink(url) ? "★" : "☆");
    }

    private void nav() {
        bBack.setTextColor(web.canGoBack() ? 0xFFF6E3A8 : 0xFF5A6070);
        bFwd.setTextColor(web.canGoForward() ? 0xFFF6E3A8 : 0xFF5A6070);
    }

    private void go(String input) {
        String u = input == null ? "" : input.trim();
        if (u.length() == 0) return;
        if (!u.startsWith("http://") && !u.startsWith("https://") && !u.startsWith("file://")) {
            if (u.contains(".") && !u.contains(" ")) u = "https://" + u;
            else u = "https://www.google.com/search?q=" + Uri.encode(u);
        }
        web.loadUrl(u);
        addr.clearFocus();
    }

    private void sniff(String u) {
        if (u == null || u.length() == 0) return;
        String path = u.toLowerCase(Locale.US);
        // إعلانات Dailymotion وغيرها بتطلب روابط بآخر m3u8 وهي مش الفيديو
        if (path.contains("vmap") || path.contains("ciid=") || path.contains("cookiesync")) return;
        int q = path.indexOf('?');
        if (q > 0) path = path.substring(0, q);
        for (String e : MEDIA_EXT) {
            if (path.endsWith(e)) { if (mediaUrls.size() < 40) mediaUrls.add(u); return; }
        }
        for (String e : SUB_EXT) {
            if (path.endsWith(e)) { if (subUrls.size() < 20) subUrls.add(u); return; }
        }
    }

    private void scanDom() {
        String js = "(function(){var o=[];try{document.querySelectorAll('video,audio,source').forEach(function(v){"
                + "var s=v.currentSrc||v.src||v.getAttribute('src');if(s&&s.indexOf('blob:')!==0)o.push(s);});"
                + "document.querySelectorAll('iframe').forEach(function(f){if(f.src)o.push('IFRAME:'+f.src);});"
                + "}catch(e){}return JSON.stringify(o);})()";
        web.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
            public void onReceiveValue(String v) {
                if (v == null || v.length() < 3) return;
                try {
                    String inner = v;
                    if (inner.startsWith("\"") && inner.endsWith("\"")) inner = unescapeJson(inner);
                    JSONArray arr = new JSONArray(inner);
                    for (int i = 0; i < arr.length(); i++) {
                        String u = arr.optString(i);
                        if (u.startsWith("IFRAME:")) continue;
                        sniff(u);
                        if (!u.startsWith("blob:") && !u.startsWith("data:")) mediaUrls.add(u);
                    }
                } catch (Exception ignored) { }
            }
        });
    }

    private String unescapeJson(String quoted) {
        try {
            return new org.json.JSONArray("[" + quoted + "]").optString(0);
        } catch (Exception e) {
            return quoted;
        }
    }

    private void chooseMedia() {
        final List<String> list = new ArrayList<>(mediaUrls);
        if (list.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("مفيش فيديو مباشر في الصفحة")
                    .setMessage("الفيديو هنا بيتشغّل جوه المتصفح نفسه (غالبًا محمي بـ DRM)، فمش بيتحوّل للمشغّل. تقدر تتفرج عليه هنا، وتحمّل ملف الترجمة من المشغّل لو حبيت.")
                    .setPositiveButton("تمام", null)
                    .show();
            return;
        }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) labels[i] = label(list.get(i));
        new AlertDialog.Builder(this)
                .setTitle("اختار الفيديو")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        play(list.get(which));
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private String label(String u) {
        String host = "";
        try { host = Uri.parse(u).getHost(); } catch (Exception ignored) { }
        String path = u;
        int q = path.indexOf('?');
        if (q > 0) path = path.substring(0, q);
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (name.length() > 42) name = name.substring(0, 42) + "…";
        return (host == null ? "" : host) + "\n" + name;
    }

    private void play(String url) {
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("video_uri", url);
        i.putExtra("title", web.getTitle());
        if (!subUrls.isEmpty()) {
            String first = subUrls.iterator().next();
            i.putExtra("sub_uri", first);
        }
        startActivity(i);
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            // العودة من الفيديو المليء للشاشة
            if (customCb != null) customCb.onCustomViewHidden();
            return;
        }
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
