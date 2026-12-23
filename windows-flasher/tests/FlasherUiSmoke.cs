using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Windows.Forms;

// Exercises the actual packaged exe without touching serial ports or physical boards.
internal static class FlasherUiSmoke
{
    [STAThread]
    private static int Main(string[] args)
    {
        try
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            var assembly = Assembly.LoadFrom(Path.GetFullPath(args[0]));
            var expectedResources = new[] { "PhoneKeyboard.ico", "PhoneKeyboard.uf2", "PhoneKeyboard.CH582.bin", "PhoneKeyboard.CH582.exe", "PhoneKeyboard.CH573.bin", "PhoneKeyboard.CH573.exe" };
            if (!assembly.GetManifestResourceNames().OrderBy(n => n).SequenceEqual(expectedResources.OrderBy(n => n)))
                throw new Exception("Unexpected payload: only the project icon, firmware and project helpers may be embedded.");
            foreach (string resource in new[] { "PhoneKeyboard.CH582.exe", "PhoneKeyboard.CH573.exe" })
            {
                using (var stream = assembly.GetManifestResourceStream(resource))
                using (var buffer = new MemoryStream())
                {
                    stream.CopyTo(buffer);
                    var helper = Assembly.Load(buffer.ToArray());
                    if (!helper.GetManifestResourceNames().SequenceEqual(new[] { "Firmware.bin" }))
                        throw new Exception("Unexpected nested helper payload.");
                }
            }
            var program = assembly.GetType("PhoneKeyboardFlasher.Program", true);
            var image = program.GetMethod("LoadImage", BindingFlags.Static | BindingFlags.NonPublic).Invoke(null, null);
            var bytes = (byte[])image.GetType().GetField("Bytes", BindingFlags.Instance | BindingFlags.NonPublic).GetValue(image);
            if (Convert.ToBase64String(bytes) != Convert.ToBase64String(File.ReadAllBytes(args[1])))
                throw new Exception("Embedded UF2 differs from the original file.");
            var formType = assembly.GetType("PhoneKeyboardFlasher.FlasherForm", true);
            var runner=assembly.GetType("PhoneKeyboardFlasher.Ch582Runner",true);
            runner.GetMethod("ValidateResources",BindingFlags.Static|BindingFlags.NonPublic).Invoke(null,null);
            var runner573=assembly.GetType("PhoneKeyboardFlasher.Ch573Runner",true);
            runner573.GetMethod("ValidateResources",BindingFlags.Static|BindingFlags.NonPublic).Invoke(null,null);
            if(args.Length>4) {
                byte[] ch573Bytes=(byte[])runner573.GetMethod("Firmware",BindingFlags.Static|BindingFlags.NonPublic).Invoke(null,null);
                if(Convert.ToBase64String(ch573Bytes)!=Convert.ToBase64String(File.ReadAllBytes(args[4]))) throw new Exception("Embedded CH573 BIN differs.");
            }
            byte[] chBytes=(byte[])runner.GetMethod("Firmware",BindingFlags.Static|BindingFlags.NonPublic).Invoke(null,null);
            if(Convert.ToBase64String(chBytes)!=Convert.ToBase64String(File.ReadAllBytes(args[3]))) throw new Exception("Embedded CH582 BIN differs.");
            var chExpected=runner.GetMethod("IsExpected",BindingFlags.Static|BindingFlags.NonPublic);
            string chStatus="PhoneKeyboard 0.5.0-ch582f.2; protocol=4; platform=ch582f; parserTest=1; planTest=1; securityTest=1; USB=1; bleInit=0";
            if(!(bool)chExpected.Invoke(null,new object[]{chStatus}) || (bool)chExpected.Invoke(null,new object[]{chStatus.Replace("bleInit=0","bleInit=01")}) || (bool)chExpected.Invoke(null,new object[]{chStatus.Replace("USB=1","USB=10")}))
                throw new Exception("CH582 startup fields are not checked exactly.");
            using (var form = (Form)Activator.CreateInstance(formType, BindingFlags.Instance | BindingFlags.NonPublic, null, new object[] { image, false }, null))
            {
                form.Show();
                Application.DoEvents();
                form.PerformLayout();
                if (!form.Controls[0].Visible || form.Controls[0].Controls.Count != 10)
                    throw new Exception("Main layout is not visible or incomplete.");
                foreach (Control control in form.Controls[0].Controls[6].Controls)
                    if (control is Button && (control.Text == "Прошить плату" || control.Text == "Проверить") && control.Enabled)
                        throw new Exception("Board actions must be disabled without a selected target.");
                var flags=BindingFlags.Instance|BindingFlags.NonPublic;
                var models=(ComboBox)formType.GetField("models",flags).GetValue(form);
                var hint=(Label)formType.GetField("hint",flags).GetValue(form);
                var flash=(Button)formType.GetField("flash",flags).GetValue(form);
                var driver=(Button)formType.GetField("driver",flags).GetValue(form);
                if (driver.Text != "Драйверы" || driver.AccessibleName != "Открыть инструкцию по драйверам")
                    throw new Exception("Driver action must open documentation, not install software.");
                if(!hint.Text.Contains("RST")||!hint.Text.Contains("BOOT")) throw new Exception("Auto instructions missing.");
                models.SelectedIndex=2;
                if(!hint.Text.Contains("BOOT/B22")||hint.Text.Contains("RST")||!flash.Enabled) throw new Exception("CH582 instructions/waiting action wrong.");
                models.SelectedIndex=3;
                if(!hint.Text.Contains("CH573F")||hint.Text.Contains("RST")||!flash.Enabled) throw new Exception("CH573 instructions/waiting action wrong.");
                models.SelectedIndex=1;
                if(!hint.Text.Contains("RST")||hint.Text.Contains("BOOT/B22")||!flash.Enabled) throw new Exception("NRF instructions wrong.");
                models.SelectedIndex=0;
                using (var bitmap = new Bitmap(form.Width, form.Height))
                {
                    form.DrawToBitmap(bitmap, new Rectangle(0, 0, form.Width, form.Height));
                    bitmap.Save(args[2], ImageFormat.Png);
                }
            }
            Console.WriteLine("PASS: packaged resources, form construction and offscreen rendering.");
            return 0;
        }
        catch (Exception error) { Console.Error.WriteLine(error); return 1; }
    }
}
