using System;
using System.IO;
using System.Net;
using System.Text;
using Newtonsoft.Json.Linq;

namespace RawnaqAnime
{
    /// <summary>إرسال اقتراح فكرة عبر Web3Forms (مفتاح عام لكود العميل).</summary>
    public static class Ideas
    {
        const string Endpoint = "https://api.web3forms.com/submit";
        const string AccessKey = "b2d4496b-895c-4de0-b7c0-6150181912a1";
        const string AppName = "رونق الأنمي";
        const string Origin = "https://seemoova-source.github.io";
        const string Version = "1.5";

        public static bool Post(string name, string text)
        {
            try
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

                var req = (HttpWebRequest)WebRequest.Create(Endpoint);
                req.Method = "POST";
                req.ContentType = "application/json; charset=utf-8";
                req.Accept = "application/json";
                req.UserAgent = "RawnaqAnime/" + Version + " (Windows)";
                req.Headers["Origin"] = Origin;
                req.Referer = Origin + "/";
                req.Timeout = 20000;
                byte[] data = Encoding.UTF8.GetBytes(body.ToString(Newtonsoft.Json.Formatting.None));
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

        public static string Submit(string name, string text)
        {
            string id = Store.QueueIdea(name, text);
            if (Post(name, text)) { Store.RemoveIdea(id); return "sent"; }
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
                    if (Post(o.Value<string>("name"), o.Value<string>("text"))) Store.RemoveIdea(o.Value<string>("id"));
                    else break;
                }
            }
            catch { }
        }
    }
}
