using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Reflection;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

// Optional real-board integration test, deliberately excluded from normal builds.
// No writes unless explicitly invoked with --flash.
internal static class FlasherHardwareProbe
{
    static readonly BindingFlags flags=BindingFlags.NonPublic|BindingFlags.Instance;
    static void Pump(Task task)
    {
        while(!task.IsCompleted) { Application.DoEvents(); Thread.Sleep(20); }
        task.GetAwaiter().GetResult(); Application.DoEvents();
    }
    [STAThread] static int Main(string[] args)
    {
        try
        {
            Application.EnableVisualStyles(); Application.SetCompatibleTextRenderingDefault(false);
            var assembly=Assembly.LoadFrom(Path.GetFullPath(args[0]));
            var program=assembly.GetType("PhoneKeyboardFlasher.Program",true);
            var image=program.GetMethod("LoadImage",BindingFlags.NonPublic|BindingFlags.Static).Invoke(null,null);
            var type=assembly.GetType("PhoneKeyboardFlasher.FlasherForm",true);
            using(var form=(Form)Activator.CreateInstance(type,flags,null,new object[]{image,false},null))
            {
                form.Show(); Application.DoEvents();
                Pump((Task)type.GetMethod("RefreshTargets",flags).Invoke(form,new object[]{false}));
                var targets=(ComboBox)type.GetField("targets",flags).GetValue(form);
                var state=(Label)type.GetField("state",flags).GetValue(form);
                foreach(object target in targets.Items) Console.WriteLine("Found: "+target);
                if(targets.SelectedItem==null) throw new Exception("No unique automatically selected board.");
                Console.WriteLine("Auto: "+targets.SelectedItem);
                Pump((Task)type.GetMethod("CheckBoard",flags).Invoke(form,null));
                Console.WriteLine(state.Text);
                if(!state.Text.Contains("самопроверки пройдены")&&!state.Text.Contains("готов к записи")) throw new Exception("Board check failed: "+state.Text);
                if(args.Length>1 && args[1]=="--flash")
                {
                    Console.WriteLine("Waiting for BOOT through the real form workflow...");
                    Pump((Task)type.GetMethod("FlashBoard",flags).Invoke(form,null));
                    var log=(TextBox)type.GetField("log",flags).GetValue(form);
                    File.WriteAllText("build/flasher/hardware-log.txt",log.Text);
                    Console.WriteLine(log.Text);
                    if(!state.Text.StartsWith("Готово:")) throw new Exception("Flash not verified: "+state.Text);
                }
                using(var bitmap=new Bitmap(form.Width,form.Height))
                {
                    form.DrawToBitmap(bitmap,new Rectangle(0,0,form.Width,form.Height));
                    bitmap.Save("build/flasher/hardware-preview.png",ImageFormat.Png);
                }
            }
            Console.WriteLine("PASS: packaged GUI discovery and real-board workflow."); return 0;
        }
        catch(Exception error) { Console.Error.WriteLine(error); return 1; }
    }
}
