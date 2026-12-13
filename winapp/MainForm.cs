using System;
using System.Drawing;
using System.IO;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;
using Newtonsoft.Json;

namespace RawnaqAnime
{
    public class MainForm : Form
    {
        WebView2 _web;
        readonly AppServer _server;
        readonly int _port;

        public MainForm(AppServer server, int port)
        {
            _server = server;
            _port = port;
            Text = "رونق الأنمي";
            Width = 1200;
            Height = 860;
            MinimumSize = new Size(480, 560);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Color.FromArgb(7, 8, 12);
            try { Icon = new Icon(Path.Combine(AppPaths.BaseDir, "icon.ico")); } catch { }

            _web = new WebView2();
            _web.Dock = DockStyle.Fill;
            _web.DefaultBackgroundColor = Color.FromArgb(7, 8, 12);
            Controls.Add(_web);

            Load += async delegate
            {
                try
                {
                    var env = await CoreWebView2Environment.CreateAsync(null, AppPaths.WebViewData);
                    await _web.EnsureCoreWebView2Async(env);
                    var st = _web.CoreWebView2.Settings;
                    st.AreDefaultContextMenusEnabled = false;
                    st.IsStatusBarEnabled = false;
                    st.AreDevToolsEnabled = false;
                    st.IsZoomControlEnabled = false;
                    st.IsPasswordAutosaveEnabled = false;
                    _server.AttachMain(this);
                    Ideas.Host = this;
                    _web.CoreWebView2.Navigate("http://127.0.0.1:" + _port + "/index.html");
                }
                catch (Exception ex)
                {
                    MessageBox.Show(
                        "البرنامج محتاج مكوّن Microsoft Edge WebView2 اللي بييجي مع ويندوز. هنفتحلك صفحة تنزيله دلوقتي.\n\n" + ex.Message,
                        "رونق الأنمي", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    try { System.Diagnostics.Process.Start("https://go.microsoft.com/fwlink/p/?LinkId=2124703"); } catch { }
                    Close();
                }
            };
        }

        /// <summary>إرسال الاقتراح من صفحة الإرسال في محرك WebView2 (المسار التاني).</summary>
        public string SendViaBrowser(string payloadJson)
        {
            string result = "fail";
            var done = new System.Threading.ManualResetEvent(false);
            BeginInvoke(new Action(async delegate
            {
                Form f = null;
                try
                {
                    f = new Form();
                    f.Width = 460; f.Height = 340;
                    f.ShowInTaskbar = false;
                    f.StartPosition = FormStartPosition.Manual;
                    f.Location = new Point(-4000, -4000);
                    f.Text = "رونق الأنمي";
                    var wv = new WebView2();
                    wv.Dock = DockStyle.Fill;
                    f.Controls.Add(wv);
                    f.Show();
                    await wv.EnsureCoreWebView2Async();
                    var tcs = new System.Threading.Tasks.TaskCompletionSource<bool>();
                    wv.CoreWebView2.NavigationCompleted += delegate { tcs.TrySetResult(true); };
                    wv.CoreWebView2.Navigate("https://seemoova-source.github.io/rawnaq-anime/idea-send.html");
                    await System.Threading.Tasks.Task.WhenAny(tcs.Task, System.Threading.Tasks.Task.Delay(15000));
                    await wv.CoreWebView2.ExecuteScriptAsync("window.rawnaqSend(" + payloadJson + ")");
                    for (int i = 0; i < 50; i++)
                    {
                        await System.Threading.Tasks.Task.Delay(500);
                        string r = await wv.CoreWebView2.ExecuteScriptAsync("window.__res");
                        r = (r ?? "").Trim('"');
                        if (r == "ok" || r == "fail") { result = r; break; }
                    }
                }
                catch { }
                finally
                {
                    try { if (f != null) f.Close(); } catch { }
                    done.Set();
                }
            }));
            done.WaitOne(50000);
            return result;
        }

        public void RunJs(string js)
        {
            try
            {
                if (_web != null && _web.CoreWebView2 != null) _web.CoreWebView2.ExecuteScriptAsync(js);
            }
            catch { }
        }

        public void PushLibrary()
        {
            RunJs("window.onLibraryChanged && window.onLibraryChanged(" + Store.Json() + ");");
        }

        public void PlayRemote(string url, string title)
        {
            RunJs("window.playRemote && window.playRemote(" + JsonConvert.SerializeObject(url) + "," + JsonConvert.SerializeObject(title ?? "") + ");");
            if (WindowState == FormWindowState.Minimized) WindowState = FormWindowState.Normal;
            Activate();
        }

        public void OpenBrowser(string url, string name)
        {
            try
            {
                var b = new BrowserForm(this, url, name);
                b.Show(this);
            }
            catch { }
        }
    }
}
