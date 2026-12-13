using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace RawnaqAnime
{
    /// <summary>متصفح داخلي: بيفتح المصدر، وبيجمع الفيديوهات المباشرة اللي بتتحمّل في الصفحة.</summary>
    public class BrowserForm : Form
    {
        readonly MainForm _main;
        WebView2 _web;
        TextBox _addr;
        Button _back, _fwd, _reload, _play, _ext;
        ComboBox _media;
        Label _status;

        readonly HashSet<string> _urls = new HashSet<string>();
        readonly object _lock = new object();
        bool _ready;

        static readonly string[] MediaExt = { ".mp4", ".m3u8", ".webm", ".mkv", ".mov", ".m4v", ".flv", ".ts" };
        static readonly string[] SubExt = { ".vtt", ".srt", ".ass", ".ssa" };

        public BrowserForm(MainForm main, string url, string name)
        {
            _main = main;
            Text = string.IsNullOrEmpty(name) ? "المصدر" : name;
            Width = 1260;
            Height = 880;
            MinimumSize = new Size(600, 480);
            StartPosition = FormStartPosition.CenterParent;
            BackColor = Color.FromArgb(11, 13, 19);
            try { Icon = new Icon(Path.Combine(AppPaths.BaseDir, "icon.ico")); } catch { }

            var bar = new TableLayoutPanel { Dock = DockStyle.Top, Height = 46, ColumnCount = 3, BackColor = Color.FromArgb(16, 18, 25) };
            bar.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 120));
            bar.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            bar.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 90));

            var nav = new Panel { Dock = DockStyle.Fill, BackColor = Color.FromArgb(16, 18, 25) };
            _back = MkButton("‹", nav, 4);
            _fwd = MkButton("›", nav, 40);
            _reload = MkButton("⟳", nav, 76);
            _back.Click += delegate { if (_ready && _web.CoreWebView2.CanGoBack) _web.CoreWebView2.GoBack(); };
            _fwd.Click += delegate { if (_ready && _web.CoreWebView2.CanGoForward) _web.CoreWebView2.GoForward(); };
            _reload.Click += delegate { if (_ready) _web.CoreWebView2.Reload(); };

            _addr = new TextBox
            {
                Dock = DockStyle.Fill,
                BorderStyle = BorderStyle.FixedSingle,
                BackColor = Color.FromArgb(22, 26, 36),
                ForeColor = Color.FromArgb(242, 239, 231),
                Font = new Font("Segoe UI", 10f),
                Text = url ?? "",
                Margin = new Padding(2, 9, 2, 9)
            };
            _addr.KeyDown += delegate (object s, KeyEventArgs e)
            {
                if (e.KeyCode == Keys.Enter) { Navigate(_addr.Text); e.SuppressKeyPress = true; }
            };

            var goWrap = new Panel { Dock = DockStyle.Fill, BackColor = Color.FromArgb(16, 18, 25), Padding = new Padding(4, 8, 6, 8) };
            var go = new Button
            {
                Text = "انتقال",
                Dock = DockStyle.Fill,
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(28, 33, 45),
                ForeColor = Color.FromArgb(246, 227, 168),
                Font = new Font("Segoe UI", 9.5f, FontStyle.Bold)
            };
            go.FlatAppearance.BorderSize = 0;
            go.Click += delegate { Navigate(_addr.Text); };
            goWrap.Controls.Add(go);

            bar.Controls.Add(nav, 0, 0);
            bar.Controls.Add(_addr, 1, 0);
            bar.Controls.Add(goWrap, 2, 0);

            var foot = new TableLayoutPanel { Dock = DockStyle.Bottom, Height = 48, ColumnCount = 3, BackColor = Color.FromArgb(16, 18, 25) };
            foot.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 120));
            foot.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 130));
            foot.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            foot.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 200));
            foot.ColumnCount = 4;

            _ext = new Button
            {
                Text = "افتح في المتصفح",
                Dock = DockStyle.Fill,
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(22, 26, 36),
                ForeColor = Color.FromArgb(246, 227, 168),
                Margin = new Padding(6, 8, 2, 8)
            };
            _ext.FlatAppearance.BorderSize = 0;
            _ext.Click += delegate { try { System.Diagnostics.Process.Start(_addr.Text); } catch { } };

            _status = new Label
            {
                Dock = DockStyle.Fill,
                Text = "بيدوّر على فيديو في الصفحة...",
                ForeColor = Color.FromArgb(154, 162, 178),
                TextAlign = ContentAlignment.MiddleRight,
                Font = new Font("Segoe UI", 9f),
                AutoEllipsis = true
            };

            _play = new Button
            {
                Text = "▶  شغّل في المشغّل",
                Dock = DockStyle.Fill,
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(216, 180, 90),
                ForeColor = Color.FromArgb(16, 13, 7),
                Font = new Font("Segoe UI", 10f, FontStyle.Bold),
                Margin = new Padding(2, 8, 6, 8)
            };
            _play.FlatAppearance.BorderSize = 0;
            _play.Click += delegate { PlaySelected(); };

            _fav = new Button
            {
                Text = "☆ مفضلة",
                Dock = DockStyle.Fill,
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(22, 26, 36),
                ForeColor = Color.FromArgb(246, 227, 168),
                Font = new Font("Segoe UI", 9.5f, FontStyle.Bold),
                Margin = new Padding(2, 8, 2, 8)
            };
            _fav.FlatAppearance.BorderSize = 0;
            _fav.Click += delegate { ToggleFav(); };

            foot.Controls.Add(_ext, 0, 0);
            foot.Controls.Add(_fav, 1, 0);
            foot.Controls.Add(_status, 2, 0);
            foot.Controls.Add(_play, 3, 0);

            var mediaHost = new Panel { Dock = DockStyle.Bottom, Height = 0, BackColor = Color.FromArgb(16, 18, 25), Padding = new Padding(10, 2, 10, 2) };
            _media = new ComboBox { Dock = DockStyle.Fill, DropDownStyle = ComboBoxStyle.DropDownList, Visible = false };
            mediaHost.Controls.Add(_media);
            _mediaHost = mediaHost;

            _web = new WebView2 { Dock = DockStyle.Fill, DefaultBackgroundColor = Color.White };

            Controls.Add(_web);
            Controls.Add(mediaHost);
            Controls.Add(foot);
            Controls.Add(bar);

            Load += async delegate
            {
                try
                {
                    var env = await CoreWebView2Environment.CreateAsync(null, AppPaths.WebViewData);
                    await _web.EnsureCoreWebView2Async(env);
                    var core = _web.CoreWebView2;
                    core.Settings.IsStatusBarEnabled = true;
                    core.Settings.AreDevToolsEnabled = false;
                    core.AddWebResourceRequestedFilter("*", CoreWebView2WebResourceContext.All);
                    core.WebResourceRequested += OnResourceRequested;
                    core.NavigationStarting += delegate { _status.Text = "بيحمّل..."; };
                    core.NavigationCompleted += delegate
                    {
                        try { _addr.Text = core.Source; } catch { }
                        _status.Text = "بيدوّر على فيديو في الصفحة...";
                        _back.ForeColor = core.CanGoBack ? Color.FromArgb(246, 227, 168) : Color.FromArgb(90, 96, 112);
                        _fwd.ForeColor = core.CanGoForward ? Color.FromArgb(246, 227, 168) : Color.FromArgb(90, 96, 112);
                        SyncFav();
                        try
                        {
                            if (core.Source != null && core.Source.Contains("rawnaq-anime/sent.html"))
                            {
                                Store.MarkAllIdeasSent();
                                _main.PushLibrary();
                            }
                        }
                        catch { }
                    };
                    core.DocumentTitleChanged += delegate { try { Text = core.DocumentTitle; } catch { } };
                    _ready = true;
                    Navigate(url);
                }
                catch (Exception ex)
                {
                    MessageBox.Show("مش قادر أفتح المتصفح الداخلي.\n" + ex.Message, "رونق الأنمي");
                }
            };
        }

        Panel _mediaHost;
        Button _fav;

        void ToggleFav()
        {
            try
            {
                string url = _web.CoreWebView2.Source;
                string title = _web.CoreWebView2.DocumentTitle;
                if (string.IsNullOrEmpty(url)) return;
                bool on = Store.ToggleFavoriteLink(title, url);
                _fav.Text = on ? "★ في المفضلة" : "☆ مفضلة";
                _main.PushLibrary();
            }
            catch { }
        }

        void SyncFav()
        {
            try
            {
                if (_fav == null) return;
                _fav.Text = Store.IsFavoriteLink(_web.CoreWebView2.Source) ? "★ في المفضلة" : "☆ مفضلة";
            }
            catch { }
        }

        static Button MkButton(string text, Control parent, int x)
        {
            var b = new Button
            {
                Text = text,
                Left = x,
                Top = 6,
                Width = 34,
                Height = 32,
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(22, 26, 36),
                ForeColor = Color.FromArgb(246, 227, 168),
                Font = new Font("Segoe UI", 12f, FontStyle.Bold)
            };
            b.FlatAppearance.BorderSize = 0;
            parent.Controls.Add(b);
            return b;
        }

        void Navigate(string input)
        {
            if (!_ready) return;
            string u = (input ?? "").Trim();
            if (u.Length == 0) return;
            if (!u.StartsWith("http://") && !u.StartsWith("https://") && !u.StartsWith("file://"))
                u = (u.Contains(".") && !u.Contains(" ")) ? "https://" + u : "https://www.google.com/search?q=" + Uri.EscapeDataString(u);
            try { _web.CoreWebView2.Navigate(u); } catch { }
        }

        void OnResourceRequested(object sender, CoreWebView2WebResourceRequestedEventArgs e)
        {
            try
            {
                string u = e.Request.Uri;
                if (string.IsNullOrEmpty(u)) return;
                string lowAll = u.ToLowerInvariant();
                if (lowAll.Contains("vmap") || lowAll.Contains("ciid=") || lowAll.Contains("cookiesync")) return;
                string p = u;
                int q = p.IndexOf('?');
                if (q > 0) p = p.Substring(0, q);
                string lower = p.ToLowerInvariant();
                bool isMedia = MediaExt.Any(x => lower.EndsWith(x));
                bool isSub = SubExt.Any(x => lower.EndsWith(x));
                if (!isMedia && !isSub) return;
                bool added = false;
                lock (_lock) { if (_urls.Count < 80) added = _urls.Add(u); }
                if (added && isMedia) { try { BeginInvoke(new Action(RefreshMedia)); } catch { } }
            }
            catch { }
        }

        void RefreshMedia()
        {
            List<string> list;
            lock (_lock) list = _urls.ToList();
            var media = list.Where(u =>
            {
                string p = u;
                int q = p.IndexOf('?');
                if (q > 0) p = p.Substring(0, q);
                string l = p.ToLowerInvariant();
                return MediaExt.Any(x => l.EndsWith(x));
            }).ToList();

            string keep = _media.SelectedItem as string;
            _media.Items.Clear();
            foreach (var m in media) _media.Items.Add(m);
            if (_media.Items.Count > 0)
            {
                if (_mediaHost.Height < 30) _mediaHost.Height = 36;
                _media.Visible = true;
                if (keep != null && _media.Items.Contains(keep)) _media.SelectedItem = keep;
                else _media.SelectedIndex = _media.Items.Count - 1;
                _status.Text = "فيديوهات مكتشفة: " + _media.Items.Count;
            }
            else
            {
                _status.Text = "مفيش فيديو مباشر لسه. شغّل الفيديو في الصفحة وانا هكتشفه.";
            }
        }

        void PlaySelected()
        {
            string sel = _media.SelectedItem as string;
            if (string.IsNullOrEmpty(sel))
            {
                MessageBox.Show("مفيش فيديو مباشر مكتشف في الصفحة دي.\nلو الفيديو شغّال جوه الصفحة نفسها (محمي DRM) فمش بيتحوّل للمشغّل، وده بيشتغل هنا في المتصفح بس.",
                    "رونق الأنمي", MessageBoxButtons.OK, MessageBoxIcon.Information);
                return;
            }
            _main.PlayRemote(sel, Text);
        }
    }
}
