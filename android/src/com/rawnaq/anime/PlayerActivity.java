package com.rawnaq.anime;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** المشغّل الداخلي: فيديو محلي أو رابط، مع ترجمة SRT/ASS وتحكم كامل في الشكل. */
public class PlayerActivity extends Activity {

    private static final int REQ_SUB = 21;
    private static final String[] COLORS = {"#ffffff", "#ffe066", "#a8f0c6", "#9ad8ff"};
    private static final String[] COLOR_NAMES = {"أبيض", "أصفر", "أخضر فاتح", "أزرق فاتح"};

    private VideoView video;
    private TextView subs, title, cur, dur, bigPlay, btnPlay;
    private SeekBar seek;
    private LinearLayout controls, topBar;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<SubtitleParser.Cue> cues = new ArrayList<>();

    private String episodeId, videoUriStr, subUriStr, titleStr = "", subName = "";
    private long startPos = 0, durMs = 0, lastSaved = 0;
    private float scale = 1f;
    private boolean bgOn = true, prepared = false, dragging = false, controlsOn = true;
    private int colorIdx = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.player);
        hideSystemUi();

        video = (VideoView) findViewById(R.id.video);
        subs = (TextView) findViewById(R.id.subs);
        title = (TextView) findViewById(R.id.title);
        cur = (TextView) findViewById(R.id.cur);
        dur = (TextView) findViewById(R.id.dur);
        bigPlay = (TextView) findViewById(R.id.bigPlay);
        btnPlay = (TextView) findViewById(R.id.btnPlay);
        seek = (SeekBar) findViewById(R.id.seek);
        controls = (LinearLayout) findViewById(R.id.controls);
        topBar = (LinearLayout) findViewById(R.id.topBar);

        Intent it = getIntent();
        episodeId = it.getStringExtra("episode_id");
        videoUriStr = it.getStringExtra("video_uri");
        subUriStr = it.getStringExtra("sub_uri");
        titleStr = it.getStringExtra("title");
        startPos = it.getLongExtra("start_ms", 0);

        JSONObject st = LibraryStore.get(this).settings();
        scale = (float) st.optDouble("subScale", 1.0);
        bgOn = st.optBoolean("subBg", true);
        String c = st.optString("subColor", "#ffffff");
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i].equalsIgnoreCase(c)) colorIdx = i;

        if (episodeId != null) {
            JSONObject f = LibraryStore.get(this).findEpisode(episodeId);
            if (f != null) {
                JSONObject ep = f.optJSONObject("ep");
                JSONObject se = f.optJSONObject("series");
                if (videoUriStr == null && ep != null) videoUriStr = ep.optString("uri");
                if (subUriStr == null && ep != null) subUriStr = ep.optString("subUri");
                if (titleStr == null && se != null && ep != null)
                    titleStr = se.optString("title") + " · " + ep.optString("title");
                if (startPos <= 0 && ep != null) startPos = ep.optLong("posMs");
            }
        }
        if (titleStr == null) titleStr = "";
        title.setText(titleStr);

        applySubStyle();
        wire();
        if (videoUriStr != null && videoUriStr.length() > 0) loadVideo(videoUriStr);
        else {
            Toast.makeText(this, "مفيش فيديو", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        loadSubtitle(subUriStr, null);
        startTicker();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void loadVideo(String uriStr) {
        try {
            Uri u = Uri.parse(uriStr);
            video.setVideoURI(u);
        } catch (Exception e) {
            Toast.makeText(this, "مش قادر أفتح الفيديو", Toast.LENGTH_LONG).show();
            return;
        }
        video.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            public void onPrepared(MediaPlayer mp) {
                prepared = true;
                durMs = mp.getDuration();
                seek.setMax((int) Math.max(1, durMs));
                dur.setText(fmt(durMs));
                if (startPos > 3000 && startPos < durMs - 5000) video.seekTo((int) startPos);
                video.start();
                bigPlay.setVisibility(View.GONE);
                btnPlay.setText("‖");
                scheduleHide();
            }
        });
        video.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            public void onCompletion(MediaPlayer mp) {
                saveProgress(true);
                JSONObject st = LibraryStore.get(PlayerActivity.this).settings();
                if (st.optBoolean("autoNext", true)) {
                    JSONObject nx = nextEpisode();
                    if (nx != null) {
                        Intent i = new Intent(PlayerActivity.this, PlayerActivity.class);
                        i.putExtra("episode_id", nx.optString("id"));
                        startActivity(i);
                        finish();
                        return;
                    }
                }
                showControls(true);
                btnPlay.setText("▶");
                bigPlay.setVisibility(View.VISIBLE);
            }
        });
        video.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            public boolean onError(MediaPlayer mp, int what, int extra) {
                Toast.makeText(PlayerActivity.this,
                        "الشكل ده مش بيتشغّل على الجهاز. جرّب تشغّله جوه المتصفح.", Toast.LENGTH_LONG).show();
                return true;
            }
        });
    }

    private void wire() {
        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { saveProgress(false); finish(); }
        });
        bigPlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { togglePlay(); }
        });
        btnPlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { togglePlay(); }
        });
        video.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showControls(!controlsOn); }
        });
        findViewById(R.id.btnSubMinus).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setScale(scale - 0.1f); }
        });
        findViewById(R.id.btnSubPlus).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setScale(scale + 0.1f); }
        });
        findViewById(R.id.btnSubBg).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                bgOn = !bgOn;
                applySubStyle();
                persistSettings();
                showControls(true);
            }
        });
        findViewById(R.id.btnSubColor).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                colorIdx = (colorIdx + 1) % COLORS.length;
                applySubStyle();
                persistSettings();
                Toast.makeText(PlayerActivity.this, "لون الترجمة: " + COLOR_NAMES[colorIdx], Toast.LENGTH_SHORT).show();
                showControls(true);
            }
        });
        findViewById(R.id.btnSubFile).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivityForResult(i, REQ_SUB); }
                catch (Exception e) { Toast.makeText(PlayerActivity.this, "مفيش تطبيق ملفات", Toast.LENGTH_SHORT).show(); }
            }
        });
        findViewById(R.id.btnNext).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goNext(); }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) cur.setText(fmt(p));
            }
            public void onStartTrackingTouch(SeekBar sb) { dragging = true; }
            public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                video.seekTo(sb.getProgress());
                updateSubtitle(sb.getProgress());
            }
        });
    }

    private void togglePlay() {
        if (video.isPlaying()) {
            video.pause();
            btnPlay.setText("▶");
            bigPlay.setVisibility(View.VISIBLE);
            showControls(true);
            saveProgress(false);
        } else {
            video.start();
            btnPlay.setText("‖");
            bigPlay.setVisibility(View.GONE);
            scheduleHide();
        }
    }

    private void goNext() {
        JSONObject nx = nextEpisode();
        if (nx == null) { Toast.makeText(this, "دي آخر حلقة", Toast.LENGTH_SHORT).show(); return; }
        saveProgress(false);
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("episode_id", nx.optString("id"));
        startActivity(i);
        finish();
    }

    private JSONObject nextEpisode() {
        if (episodeId == null) return null;
        JSONArray arr = LibraryStore.get(this).series();
        List<JSONObject> flat = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            JSONArray seasons = s == null ? null : s.optJSONArray("seasons");
            if (seasons == null) continue;
            for (int j = 0; j < seasons.length(); j++) {
                JSONObject se = seasons.optJSONObject(j);
                JSONArray eps = se == null ? null : se.optJSONArray("episodes");
                if (eps == null) continue;
                for (int k = 0; k < eps.length(); k++) {
                    JSONObject e = eps.optJSONObject(k);
                    if (e != null) flat.add(e);
                }
            }
        }
        for (int i = 0; i < flat.size(); i++) {
            if (episodeId.equals(flat.get(i).optString("id"))) {
                return i + 1 < flat.size() ? flat.get(i + 1) : null;
            }
        }
        return null;
    }

    /* ---------------- subtitles ---------------- */

    private void loadSubtitle(String uri, String name) {
        cues.clear();
        subs.setText("");
        if (uri == null || uri.length() == 0) return;
        subUriStr = uri;
        subName = name == null ? "" : name;
        new Thread(new Runnable() {
            public void run() {
                try {
                    final String content;
                    String s = subUriStr;
                    if (s.startsWith("http://") || s.startsWith("https://")) {
                        HttpURLConnection c = (HttpURLConnection) new URL(s).openConnection();
                        c.setConnectTimeout(15000);
                        c.setReadTimeout(20000);
                        c.setRequestProperty("User-Agent", "Mozilla/5.0");
                        InputStream in = c.getInputStream();
                        content = SubtitleParser.readAll(in);
                    } else {
                        InputStream in = getContentResolver().openInputStream(Uri.parse(s));
                        content = SubtitleParser.readAll(in);
                    }
                    final List<SubtitleParser.Cue> list = SubtitleParser.parse(s, content);
                    h.post(new Runnable() {
                        public void run() {
                            cues.clear();
                            cues.addAll(list);
                            if (list.isEmpty()) Toast.makeText(PlayerActivity.this, "ملف الترجمة فاضي أو مش مقروء", Toast.LENGTH_SHORT).show();
                            else Toast.makeText(PlayerActivity.this, "اتحمّلت الترجمة: " + list.size() + " سطر", Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    h.post(new Runnable() {
                        public void run() { Toast.makeText(PlayerActivity.this, "مش قادر أقرا ملف الترجمة", Toast.LENGTH_SHORT).show(); }
                    });
                }
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SUB && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { }
            loadSubtitle(u.toString(), u.getLastPathSegment());
        }
    }

    private void applySubStyle() {
        float base = 22f * scale;
        if (base < 11f) base = 11f;
        if (base > 54f) base = 54f;
        subs.setTextSize(TypedValue.COMPLEX_UNIT_SP, base);
        subs.setTextColor(Color.parseColor(COLORS[colorIdx]));
        if (bgOn) subs.setBackgroundResource(R.drawable.subs_bg);
        else subs.setBackground(null);
    }

    private void setScale(float v) {
        scale = Math.max(0.6f, Math.min(2.2f, Math.round(v * 10) / 10f));
        applySubStyle();
        persistSettings();
        Toast.makeText(this, "حجم الترجمة " + Math.round(scale * 100) + "٪", Toast.LENGTH_SHORT).show();
        showControls(true);
    }

    private void persistSettings() {
        JSONObject st = LibraryStore.get(this).settings();
        try {
            st.put("subScale", (double) scale);
            st.put("subBg", bgOn);
            st.put("subColor", COLORS[colorIdx]);
        } catch (Exception ignored) { }
        LibraryStore.get(this).saveSettings(st.toString());
    }

    private void updateSubtitle(long pos) {
        SubtitleParser.Cue c = SubtitleParser.find(cues, pos);
        if (c == null) {
            if (subs.getVisibility() != View.GONE) { subs.setText(""); subs.setVisibility(View.GONE); }
        } else {
            if (!c.text.equals(subs.getText().toString())) subs.setText(c.text);
            if (subs.getVisibility() != View.VISIBLE) subs.setVisibility(View.VISIBLE);
        }
    }

    /* ---------------- progress / ticker ---------------- */

    private void saveProgress(boolean finished) {
        if (episodeId == null) return;
        long pos = prepared ? video.getCurrentPosition() : startPos;
        if (finished) pos = 0;
        LibraryStore.get(this).saveProgress(episodeId, pos, durMs);
        lastSaved = System.currentTimeMillis();
    }

    private void startTicker() {
        h.postDelayed(new Runnable() {
            public void run() {
                if (prepared) {
                    int pos = video.getCurrentPosition();
                    if (!dragging) {
                        seek.setProgress(pos);
                        cur.setText(fmt(pos));
                    }
                    updateSubtitle(pos);
                    if (System.currentTimeMillis() - lastSaved > 5000) saveProgress(false);
                }
                h.postDelayed(this, 250);
            }
        }, 250);
    }

    private void scheduleHide() {
        h.removeCallbacks(hideR);
        hideR = new Runnable() {
            public void run() { if (video.isPlaying()) showControls(false); }
        };
        h.postDelayed(hideR, 3600);
    }

    private Runnable hideR;

    private void showControls(boolean on) {
        controlsOn = on;
        controls.setVisibility(on ? View.VISIBLE : View.GONE);
        topBar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) scheduleHide();
        else hideSystemUi();
    }

    private String fmt(long ms) {
        long t = ms / 1000;
        long hh = t / 3600, mm = (t % 3600) / 60, ss = t % 60;
        if (hh > 0) return String.format("%d:%02d:%02d", hh, mm, ss);
        return String.format("%d:%02d", mm, ss);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        hideSystemUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (video.isPlaying()) video.pause();
        saveProgress(false);
    }

    @Override
    protected void onStop() {
        super.onStop();
        saveProgress(false);
    }
}
