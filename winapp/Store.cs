using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;
using Newtonsoft.Json.Linq;

namespace RawnaqAnime
{
    public static class AppPaths
    {
        public static string BaseDir { get { return AppDomain.CurrentDomain.BaseDirectory; } }
        public static string UiDir { get { return Path.Combine(BaseDir, "ui"); } }

        public static string DataDir
        {
            get
            {
                string d = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "RawnaqAnime");
                Directory.CreateDirectory(d);
                return d;
            }
        }

        public static string WebViewData
        {
            get { string d = Path.Combine(DataDir, "webview"); Directory.CreateDirectory(d); return d; }
        }

        public static string LibraryFile { get { return Path.Combine(DataDir, "library.json"); } }
    }

    /// <summary>المكتبة: ملف JSON واحد + فحص مجلدات المستخدم.</summary>
    public static class Store
    {
        static readonly object Gate = new object();
        static JObject _data;

        static readonly HashSet<string> VideoExt = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        { ".mp4", ".mkv", ".avi", ".m4v", ".mov", ".webm", ".ts", ".m2ts", ".flv", ".wmv", ".mpg", ".mpeg" };
        static readonly HashSet<string> SubExt = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        { ".srt", ".ass", ".ssa", ".vtt" };
        static readonly HashSet<string> ImgExt = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        { ".jpg", ".jpeg", ".png", ".webp", ".bmp" };

        static readonly Regex ArRe = new Regex(@"(^|[._\-\s\[(])(ar|ara|arabic|arabe|arabi|عربي|عربية|عربى)([._\-\s\])]|$)", RegexOptions.IgnoreCase);
        static readonly Regex EnRe = new Regex(@"(^|[._\-\s\[(])(en|eng|english)([._\-\s\])]|$)", RegexOptions.IgnoreCase);

        public static JObject Fresh()
        {
            var o = new JObject();
            o["version"] = 1;
            o["series"] = new JArray();
            var st = new JObject();
            st["subScale"] = 1.0;
            st["subBg"] = true;
            st["autoNext"] = true;
            st["subColor"] = "#ffffff";
            o["settings"] = st;
            o["lastWatched"] = JValue.CreateNull();
            return o;
        }

        public static JObject Data
        {
            get
            {
                lock (Gate)
                {
                    if (_data == null)
                    {
                        try { _data = JObject.Parse(File.ReadAllText(AppPaths.LibraryFile, Encoding.UTF8)); }
                        catch { _data = Fresh(); }
                    }
                    return _data;
                }
            }
        }

        public static void Save()
        {
            lock (Gate)
            {
                try { File.WriteAllText(AppPaths.LibraryFile, Data.ToString(Newtonsoft.Json.Formatting.None), new UTF8Encoding(false)); }
                catch { }
            }
        }

        public static string Json() { return Data.ToString(Newtonsoft.Json.Formatting.None); }

        public static JObject Settings()
        {
            var s = Data["settings"] as JObject;
            if (s == null) { s = (JObject)Fresh()["settings"]; Data["settings"] = s; }
            return s;
        }

        public static void SaveSettings(string json)
        {
            try { Data["settings"] = JObject.Parse(json); Save(); } catch { }
        }

        public static string QueueIdea(string name, string text)
        {
            string id = "idea" + DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            try
            {
                var arr = Data["ideas"] as JArray;
                if (arr == null) { arr = new JArray(); Data["ideas"] = arr; }
                var o = new JObject();
                o["id"] = id;
                o["name"] = name ?? "";
                o["text"] = text ?? "";
                o["at"] = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
                arr.Add(o);
                Save();
            }
            catch { }
            return id;
        }

        public static void RemoveIdea(string id)
        {
            try
            {
                var arr = Data["ideas"] as JArray;
                if (arr == null) return;
                for (int i = arr.Count - 1; i >= 0; i--)
                {
                    var o = arr[i] as JObject;
                    if (o != null && o.Value<string>("id") == id) arr.RemoveAt(i);
                }
                Save();
            }
            catch { }
        }

        public static void MarkAllIdeasSent()
        {
            try { Data["ideas"] = new JArray(); Save(); } catch { }
        }

        public static void SetFavorites(string json)
        {
            try { Data["favorites"] = JArray.Parse(json); Save(); } catch { }
        }

        public static bool IsFavoriteLink(string url)
        {
            var arr = Data["favorites"] as JArray;
            if (arr == null || string.IsNullOrEmpty(url)) return false;
            string id = "fav" + Hash(url);
            foreach (var f in arr.OfType<JObject>())
                if (f.Value<string>("id") == id) return true;
            return false;
        }

        public static bool ToggleFavoriteLink(string title, string url)
        {
            if (string.IsNullOrEmpty(url)) return false;
            var arr = Data["favorites"] as JArray;
            if (arr == null) { arr = new JArray(); Data["favorites"] = arr; }
            string id = "fav" + Hash(url);
            for (int i = 0; i < arr.Count; i++)
            {
                var f = arr[i] as JObject;
                if (f != null && f.Value<string>("id") == id) { arr.RemoveAt(i); Save(); return false; }
            }
            var nf = new JObject();
            nf["id"] = id;
            nf["kind"] = "link";
            nf["ref"] = url;
            nf["title"] = title ?? "";
            nf["note"] = "";
            nf["addedAt"] = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            arr.Add(nf);
            Save();
            return true;
        }

        public static void SaveSources(string json)
        {
            try { Data["sources"] = JArray.Parse(json); Save(); } catch { }
        }

        public static JObject FindSeries(string id)
        {
            var arr = Data["series"] as JArray;
            if (arr == null) return null;
            foreach (var s in arr.OfType<JObject>())
                if (s.Value<string>("id") == id) return s;
            return null;
        }

        /// <summary>يرجّع {series, ep} للحلقة.</summary>
        public static JObject FindEpisode(string id)
        {
            var arr = Data["series"] as JArray;
            if (arr == null) return null;
            foreach (var s in arr.OfType<JObject>())
            {
                var seasons = s["seasons"] as JArray;
                if (seasons == null) continue;
                foreach (var se in seasons.OfType<JObject>())
                {
                    var eps = se["episodes"] as JArray;
                    if (eps == null) continue;
                    foreach (var e in eps.OfType<JObject>())
                    {
                        if (e.Value<string>("id") == id)
                        {
                            var r = new JObject();
                            r["series"] = s;
                            r["ep"] = e;
                            return r;
                        }
                    }
                }
            }
            return null;
        }

        public static void SaveProgress(string episodeId, long pos, long dur)
        {
            var f = FindEpisode(episodeId);
            if (f == null) return;
            var ep = (JObject)f["ep"];
            var s = (JObject)f["series"];
            long d = dur > 0 ? dur : ep.Value<long?>("durMs").GetValueOrDefault();
            if (d > 0 && pos > d - 5000) pos = 0;
            if (pos < 0) pos = 0;
            ep["posMs"] = pos;
            if (d > 0) ep["durMs"] = d;
            var lw = new JObject();
            lw["episodeId"] = episodeId;
            lw["seriesId"] = s.Value<string>("id");
            lw["posMs"] = pos;
            lw["at"] = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            Data["lastWatched"] = lw;
            Save();
        }

        public static string ClearProgress()
        {
            var arr = Data["series"] as JArray;
            if (arr != null)
            {
                foreach (var s in arr.OfType<JObject>())
                {
                    var seasons = s["seasons"] as JArray;
                    if (seasons == null) continue;
                    foreach (var se in seasons.OfType<JObject>())
                    {
                        var eps = se["episodes"] as JArray;
                        if (eps == null) continue;
                        foreach (var e in eps.OfType<JObject>()) e["posMs"] = 0;
                    }
                }
            }
            Data["lastWatched"] = JValue.CreateNull();
            Save();
            return Json();
        }

        public static string RemoveSeries(string id)
        {
            var arr = Data["series"] as JArray;
            if (arr != null)
            {
                for (int i = arr.Count - 1; i >= 0; i--)
                {
                    var s = arr[i] as JObject;
                    if (s != null && s.Value<string>("id") == id) arr.RemoveAt(i);
                }
            }
            var lw = Data["lastWatched"] as JObject;
            if (lw != null && lw.Value<string>("seriesId") == id) Data["lastWatched"] = JValue.CreateNull();
            Save();
            return Json();
        }

        public static string UpdateSeries(string id, string patch)
        {
            var s = FindSeries(id);
            if (s != null)
            {
                try
                {
                    var p = JObject.Parse(patch);
                    if (p["title"] != null) s["title"] = p.Value<string>("title");
                    if (p["desc"] != null) s["desc"] = p.Value<string>("desc");
                    if (p["coverPath"] != null) s["coverPath"] = p.Value<string>("coverPath");
                    Save();
                }
                catch { }
            }
            return Json();
        }

        public static void AddOrReplace(JObject series)
        {
            var arr = Data["series"] as JArray;
            string id = series.Value<string>("id");
            var old = FindSeries(id);
            if (old != null) MergeProgress(series, old);
            for (int i = 0; i < arr.Count; i++)
            {
                var cur = arr[i] as JObject;
                if (cur != null && cur.Value<string>("id") == id) { arr[i] = series; Save(); return; }
            }
            arr.Add(series);
            Save();
        }

        static void MergeProgress(JObject nu, JObject old)
        {
            var ns = nu["seasons"] as JArray;
            if (ns == null) return;
            foreach (var se in ns.OfType<JObject>())
            {
                var eps = se["episodes"] as JArray;
                if (eps == null) continue;
                foreach (var e in eps.OfType<JObject>())
                {
                    var f = FindEpisodeIn(old, e.Value<string>("id"));
                    if (f != null)
                    {
                        e["posMs"] = f.Value<long?>("posMs").GetValueOrDefault();
                        e["durMs"] = f.Value<long?>("durMs").GetValueOrDefault();
                    }
                }
            }
            if (!string.IsNullOrEmpty(old.Value<string>("desc"))) nu["desc"] = old.Value<string>("desc");
            if (!string.IsNullOrEmpty(old.Value<string>("title"))) nu["title"] = old.Value<string>("title");
            string cov = old.Value<string>("coverPath");
            if (!string.IsNullOrEmpty(cov) && File.Exists(cov)) nu["coverPath"] = cov;
            var added = old.Value<long?>("addedAt");
            if (added.HasValue) nu["addedAt"] = added.Value;
        }

        static JObject FindEpisodeIn(JObject s, string id)
        {
            var seasons = s["seasons"] as JArray;
            if (seasons == null) return null;
            foreach (var se in seasons.OfType<JObject>())
            {
                var eps = se["episodes"] as JArray;
                if (eps == null) continue;
                foreach (var e in eps.OfType<JObject>())
                    if (e.Value<string>("id") == id) return e;
            }
            return null;
        }

        /* ---------------- scanning ---------------- */

        static string NatKey(string s)
        {
            var sb = new StringBuilder();
            string l = s.ToLowerInvariant();
            for (int i = 0; i < l.Length; i++)
            {
                if (l[i] >= '0' && l[i] <= '9')
                {
                    int j = i;
                    while (j < l.Length && l[j] >= '0' && l[j] <= '9') j++;
                    sb.Append(l.Substring(i, j - i).PadLeft(8, '0'));
                    i = j - 1;
                }
                else sb.Append(l[i]);
            }
            return sb.ToString();
        }

        static string Hash(string s)
        {
            unchecked
            {
                int h = 5381;
                for (int i = 0; i < s.Length; i++) h = ((h << 5) + h + s[i]);
                return ((uint)h).ToString("x");
            }
        }

        static IEnumerable<string> Walk(string root, int depth)
        {
            IEnumerable<string> files = new string[0];
            IEnumerable<string> dirs = new string[0];
            try
            {
                files = Directory.EnumerateFiles(root);
                dirs = Directory.EnumerateDirectories(root);
            }
            catch { yield break; }

            foreach (var f in files) yield return f;
            if (depth >= 4) yield break;
            foreach (var d in dirs)
            {
                var name = Path.GetFileName(d);
                if (name.StartsWith(".") || name.Equals("node_modules", StringComparison.OrdinalIgnoreCase)) continue;
                foreach (var f in Walk(d, depth + 1)) yield return f;
            }
        }

        static string SeasonTitle(string dirName)
        {
            if (string.IsNullOrEmpty(dirName)) return "الموسم الأول";
            var m = Regex.Match(dirName, @"(?:s|season|الموسم|موسم)\s*0*(\d+)", RegexOptions.IgnoreCase);
            if (m.Success) return "الموسم " + m.Groups[1].Value;
            if (Regex.IsMatch(dirName, @"^\s*0*\d{1,2}\s*$")) return "الموسم " + dirName.Trim().TrimStart('0');
            return dirName;
        }

        static string CleanTitle(string basename)
        {
            return Regex.Replace(basename.Replace('_', ' ').Replace('.', ' '), @"\s{2,}", " ").Trim();
        }

        public static JObject ScanFolder(string root)
        {
            var all = Walk(root, 0).ToList();
            var vids = all.Where(f => VideoExt.Contains(Path.GetExtension(f))).ToList();
            var subs = all.Where(f => SubExt.Contains(Path.GetExtension(f))).ToList();

            var groups = new Dictionary<string, List<string>>(StringComparer.OrdinalIgnoreCase);
            foreach (var v in vids)
            {
                var d = Path.GetDirectoryName(v);
                if (!groups.ContainsKey(d)) groups[d] = new List<string>();
                groups[d].Add(v);
            }

            var dirs = groups.Keys.OrderBy(d => NatKey(Path.GetFileName(d) ?? ""), StringComparer.Ordinal).ToList();
            var seasons = new JArray();
            long total = 0;

            foreach (var d in dirs)
            {
                var eps = new JArray();
                foreach (var v in groups[d].OrderBy(x => NatKey(Path.GetFileName(x)), StringComparer.Ordinal))
                {
                    string baseName = Path.GetFileNameWithoutExtension(v);
                    string sub = PickSub(d, baseName, subs);
                    long size = 0;
                    try { size = new FileInfo(v).Length; } catch { }
                    total += size;
                    var e = new JObject();
                    e["id"] = "e" + Hash(v.ToLowerInvariant());
                    e["title"] = CleanTitle(baseName);
                    e["uri"] = v;
                    e["durMs"] = 0;
                    e["posMs"] = 0;
                    e["size"] = size;
                    e["subUri"] = sub ?? "";
                    e["subLabel"] = sub == null ? "" : SubLabel(sub);
                    eps.Add(e);
                }
                var se = new JObject();
                string rel = d.Equals(root, StringComparison.OrdinalIgnoreCase) ? "" : Path.GetFileName(d);
                se["title"] = SeasonTitle(rel);
                se["episodes"] = eps;
                seasons.Add(se);
            }

            var s2 = new JObject();
            s2["id"] = "s" + Hash(root.ToLowerInvariant());
            s2["title"] = new DirectoryInfo(root).Name;
            s2["desc"] = "";
            s2["coverPath"] = FindCover(root);
            s2["addedAt"] = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            s2["size"] = total;
            s2["seasons"] = seasons;
            return s2;
        }

        static string PickSub(string dir, string baseName, List<string> subs)
        {
            string lb = baseName.ToLowerInvariant();
            string best = null;
            int bestScore = -1;
            foreach (var s in subs)
            {
                if (!string.Equals(Path.GetDirectoryName(s), dir, StringComparison.OrdinalIgnoreCase)) continue;
                string sb = Path.GetFileNameWithoutExtension(s).ToLowerInvariant();
                int score;
                if (sb == lb) score = 12;
                else if (sb.StartsWith(lb)) score = 10 - Math.Min(4, sb.Length - lb.Length);
                else if (lb.StartsWith(sb)) score = 4;
                else continue;
                if (ArRe.IsMatch(sb)) score += 6;
                if (score > bestScore) { bestScore = score; best = s; }
            }
            return best;
        }

        static string SubLabel(string path)
        {
            string b = Path.GetFileName(path).ToLowerInvariant();
            if (ArRe.IsMatch(b)) return "العربية";
            if (EnRe.IsMatch(b)) return "الإنجليزية";
            return "مترجمة";
        }

        static string FindCover(string dir)
        {
            try
            {
                var imgs = Directory.EnumerateFiles(dir)
                    .Where(f => ImgExt.Contains(Path.GetExtension(f)))
                    .OrderByDescending(f => Regex.IsMatch(Path.GetFileNameWithoutExtension(f), "^(poster|cover|folder|fanart|thumb|front)", RegexOptions.IgnoreCase))
                    .ThenBy(f => NatKey(Path.GetFileName(f)), StringComparer.Ordinal)
                    .ToList();
                return imgs.Count > 0 ? imgs[0] : "";
            }
            catch { return ""; }
        }
    }
}
