package com.rawnaq.anime;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** قراءة SRT و ASS مع كشف الترميز (UTF-8 / UTF-16 / Windows-1256). */
public class SubtitleParser {

    public static class Cue {
        public long start, end;
        public String text;
        Cue(long s, long e, String t) { start = s; end = e; text = t; }
    }

    public static List<Cue> parse(String fileName, String content) {
        String lower = fileName == null ? "" : fileName.toLowerCase();
        List<Cue> out = lower.endsWith(".ass") || lower.endsWith(".ssa") ? parseAss(content) : parseSrt(content);
        if (out.isEmpty() && content != null && content.indexOf("Dialogue:") >= 0) out = parseAss(content);
        Collections.sort(out, new Comparator<Cue>() {
            public int compare(Cue a, Cue b) { return Long.compare(a.start, b.start); }
        });
        return out;
    }

    public static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return decode(bo.toByteArray());
    }

    public static String decode(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF)
            return new String(b, 3, b.length - 3, Charset.forName("UTF-8"));
        if (b.length > 1 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE)
            return new String(b, 2, b.length - 2, Charset.forName("UTF-16LE"));
        if (b.length > 1 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF)
            return new String(b, 2, b.length - 2, Charset.forName("UTF-16BE"));
        try {
            return Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b)).toString();
        } catch (CharacterCodingException e) {
            try { return new String(b, Charset.forName("windows-1256")); } catch (Exception e2) { return new String(b); }
        }
    }

    private static final Pattern SRT_TIME = Pattern.compile(
            "(\\d{1,2}:\\d{2}:\\d{2}[,\\.]\\d{1,3})\\s*-->\\s*(\\d{1,2}:\\d{2}:\\d{2}[,\\.]\\d{1,3})");

    public static List<Cue> parseSrt(String txt) {
        List<Cue> out = new ArrayList<>();
        if (txt == null) return out;
        String t = txt.replace("\r", "");
        String[] blocks = t.split("\n{2,}");
        for (String b : blocks) {
            String[] lines = b.split("\n");
            int ti = -1;
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].contains("-->")) { ti = i; break; }
            }
            if (ti < 0) continue;
            Matcher m = SRT_TIME.matcher(lines[ti]);
            if (!m.find()) continue;
            long s = srtTime(m.group(1)), e = srtTime(m.group(2));
            StringBuilder sb = new StringBuilder();
            for (int i = ti + 1; i < lines.length; i++) {
                if (i > ti + 1) sb.append('\n');
                sb.append(lines[i]);
            }
            String body = sb.toString().replaceAll("<[^>]+>", "").replaceAll("\\{[^}]*\\}", "").trim();
            if (body.length() > 0) out.add(new Cue(s, e, body));
        }
        return out;
    }

    private static long srtTime(String s) {
        s = s.trim().replace(',', '.');
        String[] p = s.split(":");
        try {
            long h = Long.parseLong(p[0]);
            long m = Long.parseLong(p[1]);
            double sec = Double.parseDouble(p[2]);
            return (long) ((h * 3600 + m * 60 + sec) * 1000);
        } catch (Exception e) {
            return 0;
        }
    }

    public static List<Cue> parseAss(String txt) {
        List<Cue> out = new ArrayList<>();
        if (txt == null) return out;
        String[] lines = txt.replace("\r", "").split("\n");
        boolean inEvents = false;
        String[] fmt = null;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.toLowerCase().startsWith("[events]")) { inEvents = true; continue; }
            if (line.startsWith("[")) { inEvents = false; continue; }
            if (!inEvents) continue;
            if (line.toLowerCase().startsWith("format:")) {
                fmt = line.substring(7).split(",");
                for (int i = 0; i < fmt.length; i++) fmt[i] = fmt[i].trim().toLowerCase();
                continue;
            }
            if (!line.toLowerCase().startsWith("dialogue:")) continue;
            String body = line.substring(9);
            String[] parts = body.split(",", fmt == null ? 10 : fmt.length);
            if (parts.length < 3) continue;
            String[] f = fmt == null ? new String[]{"layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text"} : fmt;
            String start = "", end = "", text = "";
            for (int i = 0; i < f.length; i++) {
                if (i >= parts.length) break;
                if (f[i].equals("start")) start = parts[i];
                else if (f[i].equals("end")) end = parts[i];
                else if (f[i].equals("text")) {
                    StringBuilder sb = new StringBuilder();
                    for (int k = i; k < parts.length; k++) {
                        if (k > i) sb.append(',');
                        sb.append(parts[k]);
                    }
                    text = sb.toString();
                    break;
                }
            }
            if (start.isEmpty() || text.isEmpty()) continue;
            String clean = text.replaceAll("\\{[^}]*\\}", "")
                    .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
                    .replaceAll("\\\\[a-zA-Z]+\\(?[^)]*\\)?", "").trim();
            if (clean.length() == 0) continue;
            out.add(new Cue(assTime(start), assTime(end), clean));
        }
        return out;
    }

    private static long assTime(String s) {
        s = s.trim();
        String[] p = s.split(":");
        try {
            long h = Long.parseLong(p[0]);
            long m = Long.parseLong(p[1]);
            double sec = Double.parseDouble(p[2]);
            return (long) ((h * 3600 + m * 60 + sec) * 1000);
        } catch (Exception e) {
            return 0;
        }
    }

    public static Cue find(List<Cue> cues, long ms) {
        if (cues == null || cues.isEmpty()) return null;
        int lo = 0, hi = cues.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            Cue c = cues.get(mid);
            if (ms < c.start) hi = mid - 1;
            else if (ms > c.end) lo = mid + 1;
            else return c;
        }
        return null;
    }
}
