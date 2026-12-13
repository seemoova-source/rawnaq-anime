using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Text;
using System.Threading;
using System.Web;
using Newtonsoft.Json;
using Newtonsoft.Json.Linq;

namespace RawnaqAnime
{
    /// <summary>سيرفر محلي صغير: بيخدم الواجهة، وبيوفر API للمكتبة، وبيقدم الفيديو بدعم Range.</summary>
    public class AppServer
    {
        HttpListener _listener;
        public int Port { get; private set; }
        MainForm _main;

        public int Start()
        {
            var rnd = new Random();
            for (int i = 0; i < 30; i++)
            {
                int port = 47800 + rnd.Next(0, 600);
                var l = new HttpListener();
                l.Prefixes.Add("http://127.0.0.1:" + port + "/");
                try { l.Start(); _listener = l; Port = port; break; }
                catch { try { l.Close(); } catch { } }
            }
            if (_listener == null) throw new Exception("مش قادر أشغّل السيرفر الداخلي");
            var t = new Thread(Loop) { IsBackground = true };
            t.Start();
            return Port;
        }

        public void AttachMain(MainForm m) { _main = m; }

        void Loop()
        {
            while (_listener != null && _listener.IsListening)
            {
                HttpListenerContext ctx;
                try { ctx = _listener.GetContext(); }
                catch { break; }
                ThreadPool.QueueUserWorkItem(delegate
                {
                    try { Handle(ctx); }
                    catch
                    {
                        try { ctx.Response.StatusCode = 500; ctx.Response.Close(); } catch { }
                    }
                });
            }
        }

        static string Q(string query, string key)
        {
            if (string.IsNullOrEmpty(query)) return "";
            var parsed = HttpUtility.ParseQueryString(query);
            return parsed[key] ?? "";
        }

        void Handle(HttpListenerContext ctx)
        {
            string path = ctx.Request.Url.AbsolutePath;
            string query = ctx.Request.Url.Query;

            if (path == "/media") { ServeMedia(ctx, Q(query, "p")); return; }
            if (path.StartsWith("/api/")) { Api(ctx, path.Substring(5), query); return; }
            ServeStatic(ctx, path);
        }

        /* ---------- static ---------- */

        static string Mime(string ext)
        {
            switch (ext.ToLowerInvariant())
            {
                case ".html": return "text/html; charset=utf-8";
                case ".css": return "text/css; charset=utf-8";
                case ".js": return "application/javascript; charset=utf-8";
                case ".json": return "application/json; charset=utf-8";
                case ".woff2": return "font/woff2";
                case ".ttf": return "font/ttf";
                case ".png": return "image/png";
                case ".jpg":
                case ".jpeg": return "image/jpeg";
                case ".webp": return "image/webp";
                case ".ico": return "image/x-icon";
                case ".svg": return "image/svg+xml";
                case ".mp4": return "video/mp4";
                case ".m4v": return "video/mp4";
                case ".webm": return "video/webm";
                case ".mkv": return "video/x-matroska";
                case ".mov": return "video/quicktime";
                case ".avi": return "video/x-msvideo";
                case ".ts": return "video/mp2t";
                case ".srt": return "text/plain; charset=utf-8";
                case ".ass":
                case ".ssa": return "text/plain; charset=utf-8";
                case ".vtt": return "text/vtt; charset=utf-8";
                default: return "application/octet-stream";
            }
        }

        void ServeStatic(HttpListenerContext ctx, string path)
        {
            if (path == "/" || path == "") path = "/index.html";
            string rel = Uri.UnescapeDataString(path).TrimStart('/');
            string full = Path.GetFullPath(Path.Combine(AppPaths.UiDir, rel));
            if (!full.StartsWith(Path.GetFullPath(AppPaths.UiDir), StringComparison.OrdinalIgnoreCase) || !File.Exists(full))
            {
                ctx.Response.StatusCode = 404;
                ctx.Response.Close();
                return;
            }
            byte[] bytes = File.ReadAllBytes(full);
            ctx.Response.ContentType = Mime(Path.GetExtension(full));
            ctx.Response.ContentLength64 = bytes.Length;
            ctx.Response.Headers["Cache-Control"] = "no-cache";
            ctx.Response.OutputStream.Write(bytes, 0, bytes.Length);
            ctx.Response.OutputStream.Close();
        }

        /* ---------- media with Range ---------- */

        void ServeMedia(HttpListenerContext ctx, string filePath)
        {
            if (string.IsNullOrEmpty(filePath) || !File.Exists(filePath))
            {
                ctx.Response.StatusCode = 404;
                ctx.Response.Close();
                return;
            }
            long total = new FileInfo(filePath).Length;
            long start = 0, end = total - 1;
            string range = ctx.Request.Headers["Range"];
            bool partial = false;

            if (!string.IsNullOrEmpty(range) && range.StartsWith("bytes=", StringComparison.OrdinalIgnoreCase))
            {
                string spec = range.Substring(6).Split(',')[0].Trim();
                int dash = spec.IndexOf('-');
                if (dash >= 0)
                {
                    string a = spec.Substring(0, dash);
                    string b = spec.Substring(dash + 1);
                    if (a.Length == 0 && b.Length > 0)
                    {
                        long suffix;
                        if (long.TryParse(b, out suffix)) start = Math.Max(0, total - suffix);
                    }
                    else
                    {
                        long s0;
                        if (long.TryParse(a, out s0)) start = s0;
                        long e0;
                        if (b.Length > 0 && long.TryParse(b, out e0)) end = e0;
                    }
                    if (end >= total) end = total - 1;
                    if (start > end || start >= total) { start = 0; end = total - 1; }
                    else partial = true;
                }
            }

            ctx.Response.ContentType = Mime(Path.GetExtension(filePath));
            ctx.Response.Headers["Accept-Ranges"] = "bytes";
            ctx.Response.Headers["Cache-Control"] = "no-store";
            if (partial)
            {
                ctx.Response.StatusCode = 206;
                ctx.Response.Headers["Content-Range"] = "bytes " + start + "-" + end + "/" + total;
            }
            else ctx.Response.StatusCode = 200;

            long length = end - start + 1;
            ctx.Response.ContentLength64 = length;

            try
            {
                using (var fs = new FileStream(filePath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                {
                    fs.Seek(start, SeekOrigin.Begin);
                    var buf = new byte[65536];
                    long remaining = length;
                    while (remaining > 0)
                    {
                        int want = (int)Math.Min(buf.Length, remaining);
                        int n = fs.Read(buf, 0, want);
                        if (n <= 0) break;
                        ctx.Response.OutputStream.Write(buf, 0, n);
                        remaining -= n;
                    }
                }
                ctx.Response.OutputStream.Close();
            }
            catch { try { ctx.Response.Abort(); } catch { } }
        }

        /* ---------- api ---------- */

        void Respond(HttpListenerContext ctx, string json, int code)
        {
            try
            {
                ctx.Response.StatusCode = code;
                ctx.Response.ContentType = "application/json; charset=utf-8";
                byte[] b = Encoding.UTF8.GetBytes(json ?? "");
                ctx.Response.ContentLength64 = b.Length;
                ctx.Response.OutputStream.Write(b, 0, b.Length);
                ctx.Response.OutputStream.Close();
            }
            catch { }
        }

        static string Body(HttpListenerRequest req)
        {
            try
            {
                using (var sr = new StreamReader(req.InputStream, Encoding.UTF8))
                    return sr.ReadToEnd();
            }
            catch { return ""; }
        }

        void Api(HttpListenerContext ctx, string action, string query)
        {
            switch (action)
            {
                case "library":
                    Respond(ctx, Store.Json(), 200);
                    return;

                case "info":
                    Respond(ctx, "{\"version\":\"1.5.1\",\"platform\":\"Windows\",\"name\":\"رونق الأنمي\"}", 200);
                    return;

                case "cover":
                {
                    var s = Store.FindSeries(Q(query, "id"));
                    string p = s == null ? "" : s.Value<string>("coverPath");
                    if (!string.IsNullOrEmpty(p) && File.Exists(p))
                    {
                        byte[] b = File.ReadAllBytes(p);
                        ctx.Response.ContentType = Mime(Path.GetExtension(p));
                        ctx.Response.ContentLength64 = b.Length;
                        ctx.Response.Headers["Cache-Control"] = "max-age=60";
                        ctx.Response.OutputStream.Write(b, 0, b.Length);
                        ctx.Response.OutputStream.Close();
                    }
                    else
                    {
                        ctx.Response.StatusCode = 404;
                        ctx.Response.Close();
                    }
                    return;
                }

                case "subtitle":
                {
                    var f = Store.FindEpisode(Q(query, "id"));
                    string p = f == null ? "" : ((JObject)f["ep"]).Value<string>("subUri");
                    if (string.IsNullOrEmpty(p) || !File.Exists(p)) { Respond(ctx, "", 200); return; }
                    string kind = (Path.GetExtension(p).ToLowerInvariant() == ".ass" || Path.GetExtension(p).ToLowerInvariant() == ".ssa") ? "ass" : "srt";
                    var o = new JObject();
                    o["kind"] = kind;
                    o["text"] = ReadTextSmart(p);
                    Respond(ctx, o.ToString(Formatting.None), 200);
                    return;
                }

                case "settings":
                    Store.SaveSettings(Body(ctx.Request));
                    Respond(ctx, "{\"ok\":true}", 200);
                    return;

                case "sendidea":
                {
                    string nm = Q(query, "name");
                    string tx = Q(query, "text");
                    Store.QueueIdea(nm, tx);
                    Respond(ctx, "queued", 200);
                    System.Threading.ThreadPool.QueueUserWorkItem(delegate
                    {
                        try { Ideas.Flush(); if (_main != null) _main.BeginInvoke(new Action(_main.PushLibrary)); }
                        catch { }
                    });
                    return;
                }

                case "queueidea":
                    Store.QueueIdea(Q(query, "name"), Q(query, "text"));
                    Respond(ctx, "{\"ok\":true}", 200);
                    return;

                case "favorites":
                    Store.SetFavorites(Body(ctx.Request));
                    Respond(ctx, "{\"ok\":true}", 200);
                    return;

                case "sources":
                    Store.SaveSources(Body(ctx.Request));
                    Respond(ctx, "{\"ok\":true}", 200);
                    return;

                case "progress":
                {
                    long pos, dur;
                    long.TryParse(Q(query, "pos"), out pos);
                    long.TryParse(Q(query, "dur"), out dur);
                    Store.SaveProgress(Q(query, "id"), pos, dur);
                    Respond(ctx, "{\"ok\":true}", 200);
                    return;
                }

                case "clearprogress":
                    Respond(ctx, Store.ClearProgress(), 200);
                    return;

                case "removeseries":
                    Respond(ctx, Store.RemoveSeries(Q(query, "id")), 200);
                    return;

                case "updateseries":
                    Respond(ctx, Store.UpdateSeries(Q(query, "id"), Body(ctx.Request)), 200);
                    return;

                case "pickfolder":
                {
                    Respond(ctx, "{\"ok\":true}", 200);
                    string dir = null;
                    if (_main != null)
                    {
                        _main.Invoke(new Action(delegate
                        {
                            using (var dlg = new System.Windows.Forms.FolderBrowserDialog())
                            {
                                dlg.Description = "اختار مجلد المسلسل";
                                dlg.ShowNewFolderButton = false;
                                if (dlg.ShowDialog(_main) == System.Windows.Forms.DialogResult.OK) dir = dlg.SelectedPath;
                            }
                        }));
                    }
                    if (!string.IsNullOrEmpty(dir))
                    {
                        try
                        {
                            var series = Store.ScanFolder(dir);
                            Store.AddOrReplace(series);
                        }
                        catch { }
                    }
                    if (_main != null) _main.BeginInvoke(new Action(_main.PushLibrary));
                    return;
                }

                case "pickcover":
                {
                    string id = Q(query, "id");
                    Respond(ctx, "{\"ok\":true}", 200);
                    string file = null;
                    if (_main != null)
                    {
                        _main.Invoke(new Action(delegate
                        {
                            using (var dlg = new System.Windows.Forms.OpenFileDialog())
                            {
                                dlg.Title = "اختار صورة الغلاف";
                                dlg.Filter = "صور|*.jpg;*.jpeg;*.png;*.webp;*.bmp";
                                if (dlg.ShowDialog(_main) == System.Windows.Forms.DialogResult.OK) file = dlg.FileName;
                            }
                        }));
                    }
                    if (!string.IsNullOrEmpty(file))
                    {
                        var patch = new JObject();
                        patch["coverPath"] = file;
                        Store.UpdateSeries(id, patch.ToString(Formatting.None));
                        if (_main != null) _main.BeginInvoke(new Action(_main.PushLibrary));
                    }
                    return;
                }

                case "opensite":
                case "openbrowser":
                {
                    string url = Q(query, "url");
                    string name = Q(query, "name");
                    Respond(ctx, "{\"ok\":true}", 200);
                    if (_main != null && !string.IsNullOrEmpty(url))
                    {
                        _main.BeginInvoke(new Action(delegate { _main.OpenBrowser(url, name); }));
                    }
                    return;
                }

                default:
                    Respond(ctx, "{\"error\":\"unknown\"}", 404);
                    return;
            }
        }

        static string ReadTextSmart(string path)
        {
            byte[] b = File.ReadAllBytes(path);
            if (b.Length > 3 && b[0] == 0xEF && b[1] == 0xBB && b[2] == 0xBF) return Encoding.UTF8.GetString(b, 3, b.Length - 3);
            if (b.Length > 1 && b[0] == 0xFF && b[1] == 0xFE) return Encoding.Unicode.GetString(b, 2, b.Length - 2);
            if (b.Length > 1 && b[0] == 0xFE && b[1] == 0xFF) return Encoding.BigEndianUnicode.GetString(b, 2, b.Length - 2);
            try
            {
                var strict = new UTF8Encoding(false, true);
                return strict.GetString(b);
            }
            catch
            {
                try { return Encoding.GetEncoding(1256).GetString(b); }
                catch { return Encoding.UTF8.GetString(b); }
            }
        }
    }
}
