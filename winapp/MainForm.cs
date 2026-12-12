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
