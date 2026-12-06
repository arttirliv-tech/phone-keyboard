using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Ports;
using System.Linq;
using System.Management;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;

namespace PhoneKeyboardFlasher
{
    internal sealed class WindowsBoardTransport : IBoardTransport
    {

        public Task<List<BoardTarget>> GetTargets()
        {
            return Task.Run(() =>
            {
                var targets = new List<BoardTarget>();
                var ports = new Dictionary<string, BoardTarget>(StringComparer.OrdinalIgnoreCase);
                var isp = new List<BoardTarget>();
                try
                {
                    using (var search = new ManagementObjectSearcher("SELECT * FROM Win32_PnPEntity WHERE Name LIKE '%(COM%' OR PNPDeviceID LIKE 'USB%55E0%'") )
                    using (var devices = search.Get())
                        foreach (ManagementObject device in devices)
                        using (device)
                        {
                            string name = Convert.ToString(device["Name"]);
                            string id = Convert.ToString(device["PNPDeviceID"]);
                            var match = Regex.Match(name, @"\((COM\d+)\)");
                            if (match.Success)
                            {
                                string product = id.StartsWith(@"USB\VID_1A86&PID_8040&MI_02\", StringComparison.OrdinalIgnoreCase) ? ProductName(device) : null;
                                var model = BoardProfiles.FromUsb(id, product);
                                string port = match.Groups[1].Value;
                                ports[port] = new BoardTarget { Id=port, Label=(model == BoardModel.Unknown ? name : BoardProfiles.Name(model)+" — "+port), Model=model };
                            }
                            else if (Regex.IsMatch(id, @"^USB\\VID_(4348|1A86)&PID_55E0\\", RegexOptions.IgnoreCase))
                                isp.Add(new BoardTarget { Id=id, Label="WCH USB ISP — тип платы пока не подтверждён", IsIsp=true });
                        }
                }
                catch (ManagementException) { }
                catch (System.Runtime.InteropServices.COMException) { }
                foreach (string port in SerialPort.GetPortNames().OrderBy(p => p))
                    targets.Add(ports.ContainsKey(port) ? ports[port] : new BoardTarget { Id = port, Label = port });
                if (isp.Count == 1)
                {
                    try {
                        isp[0].Model=ProbeWch(); isp[0].Label=BoardProfiles.Name(isp[0].Model)+" — загрузчик WCH USB ISP";
                    }
                    catch (IOException error) { isp[0].Label="WCH USB ISP — "+error.Message; }
                }

                targets.AddRange(isp);
                foreach (var drive in DriveInfo.GetDrives())
                {
                    try
                    {
                        if (drive.DriveType != DriveType.Removable || !drive.IsReady) continue;
                        var path = Path.Combine(drive.Name, "INFO_UF2.TXT");
                        if (!File.Exists(path) || new FileInfo(path).Length > 4096) continue;
                        if (BoardIdentity.IsCompatible(File.ReadAllText(path)))
                            targets.Add(new BoardTarget { Id = drive.Name, Label = drive.Name + "  — nice!nano, загрузчик UF2", IsDrive = true, Model=BoardModel.Nrf52840 });
                    }
                    catch (IOException) { }
                    catch (UnauthorizedAccessException) { }
                }
                return targets;
            });
        }

        internal static BoardModel ProbeWch()
        {
            string output=Ch573Runner.Detect();
            if(output.Contains("PKISP MODEL=CH573 ROM=2.90")) return BoardModel.Ch573f;
            if(output.Contains("PKISP MODEL=CH582 ROM=2.40")) return BoardModel.Ch582f;
            throw new IOException("Модель WCH ISP и ROM не подтверждены; запись запрещена.");
        }
        private static string ProductName(ManagementObject device)
        {
            try
            {
                using(var bound=new ManagementObject(device.Path.Path))
                {
                bound.Get();
                using(var input=bound.GetMethodParameters("GetDeviceProperties"))
                {
                    input["devicePropertyKeys"]=new[] {"DEVPKEY_Device_BusReportedDeviceDesc"};
                    using(var result=bound.InvokeMethod("GetDeviceProperties",input,null))
                    {
                        var properties=result["deviceProperties"] as ManagementBaseObject[];
                        if(properties!=null) foreach(var property in properties)
                            if(Convert.ToString(property["KeyName"])=="DEVPKEY_Device_BusReportedDeviceDesc") return Convert.ToString(property["Data"]);
                    }
                }
                }
            }
            catch(ManagementException) { } catch(System.Runtime.InteropServices.COMException) { }
            return null;
        }

        public Task<string> ReadStatus(string name)
        {
            return Task.Run(() =>
            {
                using (var port = Open(name))
                {
                    Thread.Sleep(300);
                    port.DiscardInBuffer();
                    port.Write("?");
                    // Bound input, including devices that never send a newline.
                    var line = new StringBuilder();
                    var until = DateTime.UtcNow.AddSeconds(2);
                    while (DateTime.UtcNow < until && line.Length < 1024)
                    {
                        try
                        {
                            int ch = port.ReadChar();
                            if (ch == '\n')
                            {
                                string response = line.ToString().Trim();
                                if (BoardIdentity.IsPhoneKeyboard(response)) return response;
                                line.Clear();
                            }
                            else line.Append((char)ch);
                        }
                        catch (TimeoutException) { }
                    }
                    throw new TimeoutException("Нет ответа PhoneKeyboard от " + name + ". Закройте другие программы, использующие этот COM-порт, и проверьте USB-кабель.");
                }
            });
        }

        private static SerialPort Open(string name)
        {
            var port = new SerialPort(name, 115200) { DtrEnable = true, ReadTimeout = 150, WriteTimeout = 1500 };
            try { port.Open(); return port; }
            catch { port.Dispose(); throw; }
        }

        public Task EnterBootloader(string name)
        {
            return Task.Run(() =>
            {
                var port = Open(name);
                try
                {
                    Thread.Sleep(150);
                    port.Write("B");
                    Thread.Sleep(100);
                }
                finally
                {
                    // The bootloader disconnects CDC immediately after receiving B.
                    try { port.Dispose(); } catch (IOException) { }
                }
            });
        }

        public Task WriteFirmware(string drive, byte[] bytes, Action<int> progress)
        {
            return Task.Run(() =>
            {
                // A full successful write/flush is mandatory; disconnect errors are never treated as success.
                using (var file = new FileStream(Path.Combine(drive, "PhoneKeyboard.uf2"), FileMode.Create,
                    FileAccess.Write, FileShare.None, 4096, FileOptions.WriteThrough))
                {
                    for (int offset = 0; offset < bytes.Length; offset += 8192)
                    {
                        int length = Math.Min(8192, bytes.Length - offset);
                        file.Write(bytes, offset, length);
                        progress((offset + length) * 100 / bytes.Length);
                    }
                    file.Flush(true);
                }
            });
        }

        public Task Delay(int milliseconds) { return Task.Delay(milliseconds); }
    }
}
