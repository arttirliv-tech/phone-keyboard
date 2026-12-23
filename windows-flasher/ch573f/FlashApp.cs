// SPDX-License-Identifier: MIT
using System;
using System.Diagnostics;
using System.IO;
using System.IO.Ports;
using System.Management;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;

namespace PhoneKeyboard.Wch
{
    internal static class FlashApp
    {
        static string work;
        static readonly StringBuilder transcript = new StringBuilder();
        static void Log(string line) { Console.WriteLine(line); lock(transcript) transcript.AppendLine(line); }
        static string Hash(byte[] bytes)
        {
            using (var sha = SHA256.Create()) return BitConverter.ToString(sha.ComputeHash(bytes)).Replace("-", "");
        }
        static byte[] Resource(string name)
        {
            using (var input = Assembly.GetExecutingAssembly().GetManifestResourceStream(name))
            using (var output = new MemoryStream())
            {
                if (input == null) throw new IOException("Missing resource: " + name);
                input.CopyTo(output); return output.ToArray();
            }
        }
        static void Extract(string name, string filename, string hash)
        {
            byte[] bytes = Resource(name);
            if (Hash(bytes) != hash) throw new IOException("SHA-256 mismatch: " + filename);
            File.WriteAllBytes(Path.Combine(work, filename), bytes);
        }
        static string ReadStatus(string portName)
        {
            using (var port = new SerialPort(portName,115200))
            {
                port.DtrEnable=true; port.ReadTimeout=500; port.WriteTimeout=500; port.Open(); port.Write("?");
                var response = new StringBuilder();
                for (int i=0;i<10;++i) { Thread.Sleep(50); response.Append(port.ReadExisting()); if(response.ToString().Contains("\n")) break; }
                return response.ToString();
            }
        }
        static string ParentDevice(ManagementObject device)
        {
            // Query results may be unbound objects: bind the instance before invoking a WMI method.
            using(var bound=new ManagementObject(device.Path.Path))
            {
                bound.Get();
                using(var input=bound.GetMethodParameters("GetDeviceProperties"))
                {
                    input["devicePropertyKeys"]=new[]{"DEVPKEY_Device_Parent"};
                    using(var result=bound.InvokeMethod("GetDeviceProperties",input,null))
                    {
                        var properties=result["deviceProperties"] as ManagementBaseObject[];
                        if(properties!=null) foreach(var property in properties)
                            if(Convert.ToString(property["KeyName"])=="DEVPKEY_Device_Parent") return Convert.ToString(property["Data"]);
                    }
                }
            }
            return "";
        }
        static bool ConfirmStartup(string expectedSerial=null)
        {
            for(int attempt=0;attempt<15;++attempt)
            {
                using(var search = new ManagementObjectSearcher("SELECT * FROM Win32_PnPEntity WHERE PNPClass='Ports'"))
                using(var items = search.Get())
                foreach(ManagementObject item in items)
                using(item)
                {
                    string id=Convert.ToString(item["PNPDeviceID"]);
                    if(!id.StartsWith("USB\\VID_1A86&PID_8040&MI_02\\",StringComparison.OrdinalIgnoreCase)) continue;
                    if(expectedSerial!=null)
                    {
                        try { if(!ParentDevice(item).Equals("USB\\VID_1A86&PID_8040\\"+expectedSerial,StringComparison.OrdinalIgnoreCase)) continue; }
                        catch(ManagementException) { continue; }
                        catch(InvalidOperationException) { continue; }
                    }
                    var match=Regex.Match(Convert.ToString(item["Name"]),@"\((COM[0-9]+)\)");
                    if(!match.Success) continue;
                    try {
                        string status=ReadStatus(match.Groups[1].Value);
                        if(!status.StartsWith("PhoneKeyboard ",StringComparison.Ordinal) || !status.Contains("platform=ch573f;")) continue;
                        Log(match.Groups[1].Value+": "+status.Trim());
                        return status.StartsWith("PhoneKeyboard "+EmbeddedCh573.Version+"; protocol=4;",StringComparison.Ordinal) &&
                            status.Contains("USB=1;") && Regex.IsMatch(status,@"(?:^|;\s*)bleInit=0(?:;|$|\r?\n)") &&
                            status.Contains("parserTest=1;") && status.Contains("planTest=1;") && status.Contains("securityTest=1;");
                    } catch(IOException) { } catch(UnauthorizedAccessException) { }
                }
                Thread.Sleep(500);
            }
            return false;
        }
        static int Main(string[] args)
        {
            bool interactive = args.Length == 0;
            string backup = null;
            try
            {
                Console.OutputEncoding=Encoding.UTF8;
                byte[] image=Resource("Firmware.bin");
                if(Hash(image)!=EmbeddedCh573.FirmwareHash || image.Length<256 || image.Length>0x6FC00 || (BitConverter.ToUInt32(image,0)&0xFFF)!=0x6F)
                    throw new IOException("Invalid embedded CH573F firmware.");
                if(args.Length==1 && args[0]=="--self-test") { Log("Embedded CH573F image, RISC-V vector and hash: PASS"); return 0; }
                if(args.Length==1 && args[0]=="--status") return ConfirmStartup()?0:1;
                if(args.Length==2 && args[0]=="--status" && Regex.IsMatch(args[1],@"\A[0-9A-Fa-f]{12}\z")) return ConfirmStartup(args[1])?0:1;
                bool detectOnly=args.Length==1 && args[0]=="--detect";
                bool probeOnly=detectOnly || (args.Length==1 && args[0]=="--probe");
                bool automatic=args.Length==1 && args[0]=="--flash";
                if(!interactive && !probeOnly && !automatic) throw new ArgumentException("Options: --self-test | --status | --probe | --detect | --flash");
                if(!probeOnly) {
                    Log("PhoneKeyboard — прошивка CH573F (ROM 2.90)");
                    Log("Встроенная версия: "+EmbeddedCh573.Version);
                    Log("Закройте WCH ISP. Подключите только одну плату с зажатым BOOT/B22, затем отпустите кнопку.");
                    Log(interactive ? "Будет заменена программа платы. DataFlash сохраняется. Нажмите Enter для записи." : "Запись CH573F. DataFlash сохраняется.");
                }
                if(interactive) Console.ReadLine();
                string root=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"PhoneKeyboard","CH573F");
                work=Path.Combine(root,"runs",Guid.NewGuid().ToString("N")); Directory.CreateDirectory(work);
                Extract("Firmware.bin","PhoneKeyboard.bin",EmbeddedCh573.FirmwareHash);
                string expectedSerial;
                using(var transport=new NativeTransport(Log)) {
                    if(detectOnly) { Log(IspProbe.Detect(transport)); return 0; }
                    var programmer=new Programmer(transport); programmer.Identify(); expectedSerial=programmer.UsbSerial;
                    if(probeOnly) { Log("PKISP MODEL=CH573 ROM=2.90"); return 0; }
                    backup=Path.Combine(root,"backups",DateTime.Now.ToString("yyyyMMdd-HHmmss")+"-"+Guid.NewGuid().ToString("N"));
                    Directory.CreateDirectory(backup);
                    File.WriteAllBytes(Path.Combine(backup,"configuration-before.bin"),programmer.Configuration);
                    byte[] dataFlash=programmer.BackupDataFlash();
                    File.WriteAllBytes(Path.Combine(backup,"dataflash-before.bin"),dataFlash);
                    Log("Сохранена полная резервная копия DataFlash и конфигурации.");
                    byte[] paddedImage=IspFlashProtocol.Pad(image);
                    programmer.EnableProgramming();
                    programmer.WriteImage(paddedImage);
                    programmer.VerifyImage(paddedImage); Log("Первая сверка Flash: OK"); Log("PKVERIFY PASS=1");
                    programmer.VerifySecond(paddedImage); Log("Вторая полная сверка Flash: OK"); Log("PKVERIFY PASS=2");
                    programmer.VerifyDataFlash(dataFlash); Log("DataFlash не изменилась."); Log("PKDATAFLASH UNCHANGED=1");
                    programmer.Reset();
                }
                if(!ConfirmStartup(expectedSerial)) throw new IOException("Flash проверена, но запуск USB/BLE этой платы не подтверждён. Переподключите USB без BOOT.");
                Log("Готово: прошивка записана, выполнены две полные сверки, USB и инициализация BLE подтверждены.");
                Log("Проверка соединения с телефоном выполняется отдельно в Android-приложении.");
                return 0;
            }
            catch(Exception error) { Log("ОШИБКА: "+error.Message); Log("Если плата в обычном режиме, переподключите её с BOOT/B22 и запустите утилиту снова."); return 1; }
            finally
            {
                if(backup!=null) { try { File.WriteAllText(Path.Combine(backup,"flash-log.txt"),transcript.ToString(),Encoding.UTF8); } catch(IOException) { } }
                if(interactive) { Console.WriteLine("Нажмите Enter для закрытия."); Console.ReadLine(); }
            }
        }
    }
}
