using System;
using System.IO;
using System.Net;
using System.Text;
using System.Threading;
using Newtonsoft.Json.Linq;

namespace RawnaqAnime
{
    /// <summary>
    /// إرسال اقتراح فكرة عبر Web3Forms. مسارين: طلب HTTP مباشر، ولو فشل
    /// (Cloudflare بترفض غير المتصفحات) بنستخدم صفحة الإرسال في محرك WebView2.
    /// </summary>
    public static class Ideas
    {
        const string Endpoint = "https://api.web3forms.com/submit";
        const string AccessKey = "b2d4496b-895c-4de0-b7c0-6150181912a1";
        const string AppName = "رونق الأنمي";
        const string Origin = "https://seemoova-source.github.io";
        const string Page = "https://seemoova-source.github.io/rawnaq-anime/idea-send.html";

        public static MainForm Host;

        static string Version
        {
            get
            {
                try { return System.Reflection.Assembly.GetExecutingAssembly().GetName().Version.ToString(3); }
                catch { return "1.5.1"; }
            }
        }

        static JObject Payload(string name, string text)
        {
            var body = new JObject();
            body["access_key"] = AccessKey;
            body["subject"] = AppName + " v" + Version + " · اقتراح فكرة";
            body["from_name"] = AppName;
            body["app"] = AppName;
            body["version"] = Version;
            body["name"] = name ?? "";
            body["idea"] = text ?? "";
            body["botcheck"] = "";
            return body;
        }

        /// <summary>المسار الأول: طلب HTTP مباشر.</summary>
        public static bool Post(string name, string text)
        {
            try
            {
                byte[] data = Encoding.UTF8.GetBytes(Payload(name, text).ToString(Newtonsoft.Json.Formatting.None));
                var req = (HttpWebRequest)WebRequest.Create(Endpoint);
                req.Method = "POST";
                req.ContentType = "application/json; charset=utf-8";
                req.Accept = "application/json";
                req.UserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
                req.Headers["Origin"] = Origin;
                req.Referer = Origin + "/rawnaq-anime/";
                req.Timeout = 15000;
                req.ContentLength = data.Length;
                using (var s = req.GetRequestStream()) s.Write(data, 0, data.Length);

                using (var resp = (HttpWebResponse)req.GetResponse())
                using (var sr = new StreamReader(resp.GetResponseStream(), Encoding.UTF8))
                {
                    string txt = sr.ReadToEnd();
                    return (int)resp.StatusCode == 200 && txt.Contains("\"success\":true");
                }
            }
            catch { return false; }
        }

        /// <summary>إرسال واحد: مباشر، ولو فشل عبر محرك المتصفح.</summary>
        public static bool SendOne(string name, string text)
        {
            if (Post(name, text)) return true;
            var host = Host;
            if (host == null) return false;
            try
            {
                string res = host.SendViaBrowser(Payload(name, text).ToString(Newtonsoft.Json.Formatting.None));
                return res == "ok";
            }
            catch { return false; }
        }

        public static string Submit(string name, string text)
        {
            string id = Store.QueueIdea(name, text);
            if (SendOne(name, text)) { Store.RemoveIdea(id); return "sent"; }
            return "queued";
        }

        public static void Flush()
        {
            try
            {
                var arr = Store.Data["ideas"] as JArray;
                if (arr == null || arr.Count == 0) return;
                foreach (var t in arr)
                {
                    var o = t as JObject;
                    if (o == null) continue;
                    if (SendOne(o.Value<string>("name"), o.Value<string>("text"))) Store.RemoveIdea(o.Value<string>("id"));
                    else break;
                }
            }
            catch { }
        }
    }
}
