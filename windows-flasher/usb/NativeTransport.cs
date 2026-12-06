// SPDX-License-Identifier: MIT
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading;

namespace PhoneKeyboard.Wch
{
    internal sealed class IspLease : IDisposable
    {
        Mutex mutex; bool owned;
        internal IspLease()
        {
            try {
                mutex=new Mutex(false,@"Global\PhoneKeyboard-WchIsp");
                try { owned=mutex.WaitOne(0); } catch(AbandonedMutexException) { owned=true; }
                if(!owned) throw new IOException("Другой процесс PhoneKeyboard уже использует USB ISP.");
            } catch { Dispose(); throw; }
        }
        public void Dispose() { if(mutex==null)return; if(owned){mutex.ReleaseMutex();owned=false;} mutex.Dispose();mutex=null; }
    }
    internal interface IUsbEnvironment
    {
        IDisposable Acquire();
        IEnumerable<UsbDevice> Scan();
        ITransport Open(UsbDevice device,UsbDriver driver);
    }
    internal sealed class WindowsUsbEnvironment : IUsbEnvironment
    {
        public IDisposable Acquire() { return new IspLease(); }
        public IEnumerable<UsbDevice> Scan() { return UsbDevices.Scan(); }
        public ITransport Open(UsbDevice device,UsbDriver driver)
        {
            string path=UsbDevices.PathFor(device,driver);
            var current=UsbDevice.Select(Scan());
            if(!String.Equals(current.Id,device.Id,StringComparison.OrdinalIgnoreCase)||current.Service!=device.Service||current.Version!=device.Version)
                throw new IOException("USB ISP или его драйвер изменился. Повторите определение платы.");
            return driver==UsbDriver.WinUsb?(ITransport)new WinUsbTransport(path):new Ch375Transport(new Ch375Io(path));
        }
    }
    // One driver decision and one open per session. Never retry/fallback after an I/O failure.
    internal sealed class NativeTransport : ITransport
    {
        IDisposable lease; ITransport inner;
        internal NativeTransport():this(new WindowsUsbEnvironment(),Console.WriteLine) { }
        internal NativeTransport(Action<string> log):this(new WindowsUsbEnvironment(),log) { }
        internal NativeTransport(IUsbEnvironment environment):this(environment,Console.WriteLine) { }
        internal NativeTransport(IUsbEnvironment environment,Action<string> log)
        {
            try {
                lease=environment.Acquire();
                var device=UsbDevice.Select(environment.Scan()); var driver=device.Driver();
                log("PKUSB TRANSPORT="+(driver==UsbDriver.WinUsb?"WinUSB":"WCH/CH375 (direct)")+" SERVICE="+device.Service+" DRIVER="+device.Version+" DLL=none");
                inner=environment.Open(device,driver);
            } catch { Dispose(); throw; }
        }
        public byte[] Exchange(byte command,byte[] body)
        {
            if(inner==null) throw new IOException("Сеанс USB закрыт. Повторно подключите BOOT и начните с идентификации платы.");
            try { return inner.Exchange(command,body); } catch { Dispose(); throw; }
        }
        public void Dispose() { try { if(inner!=null){var value=inner;inner=null;value.Dispose();} } finally { if(lease!=null){var value=lease;lease=null;value.Dispose();} } }
        internal static bool IsIspId(string id) { return UsbDevice.IsIspId(id); }
        internal static string SelectOnly(IEnumerable<string> paths)
        {
            var values=paths.Distinct(StringComparer.OrdinalIgnoreCase).ToArray();
            if(values.Length==0) throw new IOException("Интерфейс установленного драйвера USB ISP недоступен. Проверьте BOOT и состояние драйвера в Диспетчере устройств.");
            if(values.Length!=1) throw new IOException("Неоднозначный интерфейс USB ISP. Оставьте одну плату и повторите подключение.");
            return values[0];
        }
        internal static byte[] Packet(byte command,byte[] body)
        {
            if(body==null||body.Length>61) throw new ArgumentOutOfRangeException("body");
            byte[] result=new byte[body.Length+3];result[0]=command;result[1]=(byte)body.Length;result[2]=(byte)(body.Length>>8);Buffer.BlockCopy(body,0,result,3,body.Length);return result;
        }
        internal static byte[] Payload(byte command,byte[] raw,int length)
        {
            if(raw==null||length<4||length>raw.Length||length>64||raw[0]!=command||BitConverter.ToUInt16(raw,2)!=length-4) throw new IOException("Некорректный или неполный ответ USB ISP.");
            byte[] result=new byte[length-4];Buffer.BlockCopy(raw,4,result,0,result.Length);return result;
        }
    }
}
