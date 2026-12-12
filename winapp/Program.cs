using System;
using System.IO;
using System.Windows.Forms;

namespace RawnaqAnime
{
    static class Program
    {
        [STAThread]
        static void Main(string[] args)
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.ThreadException += delegate (object s, System.Threading.ThreadExceptionEventArgs e)
            {
                MessageBox.Show(e.Exception.Message, "رونق الأنمي", MessageBoxButtons.OK, MessageBoxIcon.Error);
            };
            AppDomain.CurrentDomain.UnhandledException += delegate (object s, UnhandledExceptionEventArgs e)
            {
                try { File.AppendAllText(Path.Combine(AppPaths.DataDir, "error.log"), DateTime.Now + " :: " + e.ExceptionObject + Environment.NewLine); } catch { }
            };

            AppServer server;
            int port;
            try
            {
                server = new AppServer();
                port = server.Start();
            }
            catch (Exception ex)
            {
                MessageBox.Show("مش قادر أشغّل البرنامج.\n" + ex.Message, "رونق الأنمي", MessageBoxButtons.OK, MessageBoxIcon.Error);
                return;
            }

            Application.Run(new MainForm(server, port));
        }
    }
}
