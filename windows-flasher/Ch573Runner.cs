using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

namespace PhoneKeyboardFlasher
{
    // The CH573 programmer and automatic USB transport run in a separate x64 process.
    internal static class Ch573Runner
    {
        private static readonly object gate=new object();
        private static string executable;
        internal static byte[] Resource(string name)
        {
            using(var stream=Assembly.GetExecutingAssembly().GetManifestResourceStream(name))
            using(var memory=new MemoryStream())
            {
                if(stream==null) throw new InvalidDataException("Отсутствует встроенный файл: "+name);
                stream.CopyTo(memory); return memory.ToArray();
            }
        }
        private static string Hash(byte[] bytes)
        {
            using(var sha=SHA256.Create()) return BitConverter.ToString(sha.ComputeHash(bytes)).Replace("-","");
        }
        internal static byte[] Firmware()
        {
            byte[] bytes=Resource("PhoneKeyboard.CH573.bin");
            if(Hash(bytes)!=EmbeddedCh573Helper.FirmwareHash || bytes.Length<256 || bytes.Length>0x6FC00 || (BitConverter.ToUInt32(bytes,0)&0xFFF)!=0x6F)
                throw new InvalidDataException("Встроенная прошивка CH573F повреждена.");
            return bytes;
        }
        internal static void ValidateResources()
        {
            Firmware();
            if(Hash(Resource("PhoneKeyboard.CH573.exe"))!=EmbeddedCh573Helper.ExeHash)
                throw new InvalidDataException("Встроенный инструмент CH573F повреждён.");
        }
        private static string Prepare()
        {
            if(!Environment.Is64BitOperatingSystem) throw new IOException("Для CH573F требуется Windows x64.");
            lock(gate)
            {
                if(executable==null)
                {
                    byte[] bytes=Resource("PhoneKeyboard.CH573.exe");
                    if(Hash(bytes)!=EmbeddedCh573Helper.ExeHash) throw new InvalidDataException("SHA-256 инструмента CH573F не совпадает.");
                    string folder=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"PhoneKeyboard","Flasher",Guid.NewGuid().ToString("N"));
                    Directory.CreateDirectory(folder); executable=Path.Combine(folder,"CH573-helper.exe");
                    File.WriteAllBytes(executable,bytes);
                }
                return executable;
            }
        }
        private static string Run(string mode,Action<string> log)
        {
            var output=new StringBuilder();
            var start=new ProcessStartInfo(Prepare(),mode) { UseShellExecute=false,CreateNoWindow=true,RedirectStandardOutput=true,RedirectStandardError=true };
            start.StandardOutputEncoding=Encoding.UTF8; start.StandardErrorEncoding=Encoding.UTF8;
            using(var process=new Process())
            {
                process.StartInfo=start;
                DataReceivedEventHandler receive=(sender,e)=>{
                    if(e.Data==null) return;
                    lock(output) output.AppendLine(e.Data);
                    if(log!=null) log(e.Data);
                };
                process.OutputDataReceived+=receive; process.ErrorDataReceived+=receive;
                process.Start(); process.BeginOutputReadLine(); process.BeginErrorReadLine();
                if(!process.WaitForExit(180000)) { process.Kill(); process.WaitForExit(); throw new IOException("Превышено время операции CH573F. Для восстановления подключите плату с BOOT/B22."); }
                process.WaitForExit();
                if(process.ExitCode!=0) throw new IOException("Операция CH573F не завершена. "+output.ToString().Trim());
            }
            return output.ToString();
        }
        internal static string Detect() { return Run("--detect",null); }
        internal static string Probe()
        {
            string output=Run("--probe",null);
            if(!output.Contains("PKISP MODEL=CH573 ROM=2.90")) throw new IOException("Модель CH573 и ROM 2.90 не подтверждены; запись запрещена.");
            return output;
        }
        internal static bool IsExpected(string status)
        {
            if(BoardProfiles.FromStatus(status)!=BoardModel.Ch573f || !status.StartsWith("PhoneKeyboard "+EmbeddedCh573Helper.Version+"; protocol=4;",StringComparison.Ordinal)) return false;
            foreach(string key in new[]{"parserTest","planTest","securityTest","USB"})
                if(!Regex.IsMatch(status,@"(?:^|;\s*)"+key+@"=1(?:;|$)")) return false;
            return Regex.IsMatch(status,@"(?:^|;\s*)bleInit=0(?:;|$|\r?\n)");
        }
        internal static void Flash(Action<string,int> report)
        {
            int verifies=0;
            string output=Run("--flash",line=>{
                int percent=20;
                if(line.Contains("Erasing")) percent=30;
                if(line.Contains("Writing to code flash")) percent=45;
                if(line.Contains("Verifying")) percent=verifies==0?65:80;
                if(Regex.IsMatch(line,@"^PKVERIFY PASS=[12]$")) { ++verifies; percent=verifies==1?75:90; }
                report(line,percent);
            });
            if(verifies!=2 || !output.Contains("PKVERIFY PASS=1") || !output.Contains("PKVERIFY PASS=2") || !output.Contains("PKDATAFLASH UNCHANGED=1") || !output.Contains("PhoneKeyboard "+EmbeddedCh573Helper.Version+"; protocol=4; platform=ch573f;"))
                throw new IOException("Нет полного подтверждения записи и запуска CH573F.");
            report("Готово: CH573F прошита, Flash проверена дважды, запуск подтверждён.",100);
        }
    }
}
