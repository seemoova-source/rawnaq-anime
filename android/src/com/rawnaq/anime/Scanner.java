package com.rawnaq.anime;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** يفصف مجلد (SAF tree) ويبني مسلسل: مواسم + حلقات + مطابقة ملفات الترجمة. */
public class Scanner {

    private static final String[] VID = {".mp4", ".mkv", ".avi", ".m4v", ".mov", ".webm", ".ts", ".m2ts", ".flv", ".wmv", ".mpg", ".mpeg", ".3gp"};
    private static final String[] SUB = {".srt", ".ass", ".ssa", ".vtt"};
    private static final String[] IMG = {".jpg", ".jpeg", ".png", ".webp", ".bmp"};

    static class FileRec {
        String docId, name, dir, uri; long size;
        FileRec(String docId, String name, String dir, String uri, long size) {
            this.docId = docId; this.name = name; this.dir = dir; this.uri = uri; this.size = size;
        }
        String ext() { int i = name.lastIndexOf('.'); return i < 0 ? "" : name.substring(i).toLowerCase(Locale.US); }
        String base() { int i = name.lastIndexOf('.'); return i < 0 ? name : name.substring(0, i); }
    }

    public static boolean isVideo(String ext) { for (String e : VID) if (e.equals(ext)) return true; return false; }
    public static boolean isSub(String ext) { for (String e : SUB) if (e.equals(ext)) return true; return false; }
    public static boolean isImage(String ext) { for (String e : IMG) if (e.equals(ext)) return true; return false; }

    public static JSONObject scan(Context ctx, Uri tree) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        String rootId = DocumentsContract.getTreeDocumentId(tree);
        List<FileRec> files = new ArrayList<>();
        walk(cr, tree, rootId, "", 0, files);

        List<FileRec> vids = new ArrayList<>();
        List<FileRec> subs = new ArrayList<>();
        Map<String, List<FileRec>> groups = new HashMap<>();
        for (FileRec f : files) {
            String ext = f.ext();
            if (isVideo(ext)) {
                vids.add(f);
                List<FileRec> g = groups.get(f.dir);
                if (g == null) { g = new ArrayList<>(); groups.put(f.dir, g); }
                g.add(f);
            } else if (isSub(ext)) subs.add(f);
        }

        List<String> dirs = new ArrayList<>(groups.keySet());
        Collections.sort(dirs, new Comparator<String>() {
            public int compare(String a, String b) { return natKey(a).compareTo(natKey(b)); }
        });

        JSONArray seasons = new JSONArray();
        long total = 0;
        for (int di = 0; di < dirs.size(); di++) {
            final String dir = dirs.get(di);
            List<FileRec> eps = groups.get(dir);
            Collections.sort(eps, new Comparator<FileRec>() {
                public int compare(FileRec a, FileRec b) { return natKey(a.name).compareTo(natKey(b.name)); }
            });
            JSONArray earr = new JSONArray();
            for (FileRec v : eps) {
                total += v.size;
                FileRec sub = pickSub(v.base(), subs, dir);
                JSONObject e = new JSONObject();
                e.put("id", "e" + hash(v.uri.toLowerCase(Locale.US)));
                e.put("title", clean(v.base()));
                e.put("uri", v.uri);
                e.put("durMs", 0);
                e.put("posMs", 0);
                e.put("size", v.size);
                e.put("subUri", sub == null ? "" : sub.uri);
                e.put("subLabel", sub == null ? "" : subLabel(sub.name));
                earr.put(e);
            }
            JSONObject se = new JSONObject();
            se.put("title", seasonTitle(dir, di));
            se.put("episodes", earr);
            seasons.put(se);
        }

        JSONObject s = new JSONObject();
        s.put("id", "s" + hash(tree.toString().toLowerCase(Locale.US)));
        s.put("title", seriesTitle(ctx, tree));
        s.put("desc", "");
        s.put("coverPath", findCover(files, cr));
        s.put("addedAt", System.currentTimeMillis());
        s.put("size", total);
        s.put("seasons", seasons);
        return s;
    }

    private static void walk(ContentResolver cr, Uri tree, String parentDocId, String rel, int depth, List<FileRec> out) {
        if (depth > 4 || out.size() > 6000) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId);
        String[] proj = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };
        Cursor c = null;
        try {
            c = cr.query(children, proj, null, null, null);
            while (c != null && c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                long size = c.getLong(3);
                if (name == null) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    walk(cr, tree, id, rel.isEmpty() ? name : rel + "/" + name, depth + 1, out);
                } else {
                    Uri docUri = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                    out.add(new FileRec(id, name, rel, docUri.toString(), size));
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
    }

    private static String seriesTitle(Context ctx, Uri tree) {
        try {
            Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            Cursor c = ctx.getContentResolver().query(doc, new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (c != null) {
                try { if (c.moveToFirst()) return c.getString(0); } finally { c.close(); }
            }
        } catch (Exception ignored) { }
        String p = tree.getLastPathSegment();
        if (p != null && p.contains(":")) p = p.substring(p.indexOf(':') + 1);
        if (p != null && p.contains("/")) p = p.substring(p.lastIndexOf('/') + 1);
        return p == null ? "مسلسل" : p;
    }

    private static String findCover(List<FileRec> files, ContentResolver cr) {
        FileRec best = null; int bestScore = -1;
        for (FileRec f : files) {
            if (!isImage(f.ext())) continue;
            String b = f.base().toLowerCase(Locale.US);
            int sc = 0;
            if (b.equals("poster") || b.equals("cover") || b.equals("folder") || b.equals("fanart")) sc = 10;
            else if (b.startsWith("poster") || b.startsWith("cover")) sc = 8;
            if (f.dir.isEmpty()) sc += 3;
            if (sc > bestScore) { bestScore = sc; best = f; }
        }
        return best == null ? "" : best.uri;
    }

    private static FileRec pickSub(String base, List<FileRec> subs, String dir) {
        String lb = base.toLowerCase(Locale.US);
        FileRec best = null; int bestScore = -1;
        for (FileRec s : subs) {
            if (!s.dir.equals(dir)) continue;
            String sb = s.base().toLowerCase(Locale.US);
            int sc;
            if (sb.equals(lb)) sc = 12;
            else if (sb.startsWith(lb)) sc = 10 - Math.min(4, sb.length() - lb.length());
            else if (lb.startsWith(sb)) sc = 4;
            else continue;
            if (hasArabic(sb)) sc += 6;
            if (sc > bestScore) { bestScore = sc; best = s; }
        }
        return best;
    }

    private static boolean hasArabic(String b) {
        return b.matches(".*(^|[._\\-\\s\\[(])(ar|ara|arabic|arabe|arabi|عربي|عربية|عربى)([._\\-\\s\\])]|$).*");
    }

    private static String subLabel(String name) {
        String b = name.toLowerCase(Locale.US);
        if (hasArabic(b)) return "العربية";
        if (b.matches(".*(^|[._\\-\\s\\[(])(en|eng|english)([._\\-\\s\\])]|$).*")) return "الإنجليزية";
        return "مترجمة";
    }

    private static String clean(String base) {
        return base.replace('_', ' ').replace('.', ' ').replaceAll("\\s{2,}", " ").trim();
    }

    private static String seasonTitle(String dir, int index) {
        if (dir == null || dir.isEmpty()) return "الموسم الأول";
        String last = dir.contains("/") ? dir.substring(dir.lastIndexOf('/') + 1) : dir;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)(?:s|season|الموسم|موسم)\\s*0*(\\d+)").matcher(last);
        if (m.find()) return "الموسم " + m.group(1);
        if (last.matches("\\s*0*\\d{1,2}\\s*")) return "الموسم " + last.trim().replaceFirst("^0*", "");
        return last;
    }

    static String natKey(String s) {
        StringBuilder sb = new StringBuilder();
        String l = s.toLowerCase(Locale.US);
        for (int i = 0; i < l.length(); i++) {
            char ch = l.charAt(i);
            if (ch >= '0' && ch <= '9') {
                int j = i;
                while (j < l.length() && l.charAt(j) >= '0' && l.charAt(j) <= '9') j++;
                String num = l.substring(i, j);
                while (num.length() < 8) num = "0" + num;
                sb.append(num);
                i = j - 1;
            } else sb.append(ch);
        }
        return sb.toString();
    }

    static String hash(String s) {
        int h = 5381;
        for (int i = 0; i < s.length(); i++) h = ((h << 5) + h + s.charAt(i)) | 0;
        return Long.toString(((long) h) & 0xffffffffL, 36);
    }
}
