// SPDX-License-Identifier: MIT
using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using Microsoft.Win32;

namespace PhoneKeyboard.Wch
{
    internal enum UsbDriver { WinUsb, Ch375 }
    internal sealed class UsbDevice
    {
        internal string Id, Service, Version;
        internal Guid[] Interfaces = new Guid[0];
        internal static bool IsIspId(string id) { return Regex.IsMatch(id??"", @"\AUSB\\VID_(4348|1A86)&PID_55E0\\[^\\]+\z", RegexOptions.IgnoreCase); }
        internal static UsbDevice Select(IEnumerable<UsbDevice> devices)
        {
            var found=devices.Where(d=>IsIspId(d.Id)).GroupBy(d=>d.Id,StringComparer.OrdinalIgnoreCase).Select(g=>g.First()).ToArray();
            if(found.Length==0) throw new IOException("Нет WCH USB ISP. Подключите одну плату с BOOT/B22.");
            if(found.Length!=1) throw new IOException("Обнаружено несколько плат WCH в BOOT, включая платы с другим драйвером. Оставьте одну плату.");
            return found[0];
        }
        internal UsbDriver Driver()
        {
            if(String.Equals(Service,"WinUSB",StringComparison.OrdinalIgnoreCase)) return UsbDriver.WinUsb;
            if(String.Equals(Service,"CH375_A64",StringComparison.OrdinalIgnoreCase)) {
                Version version;
                if(System.Version.TryParse(Version,out version) && (version==new Version(3,3,2022,8) || version==new Version(3,6,2026,4))) return UsbDriver.Ch375;
                throw new IOException("Неподдерживаемая версия драйвера WCH/CH375: "+Version+". Реализованы пакеты 3.3.2022.08 и 3.6.2026.04 для Windows x64; см. инструкцию по драйверам.");
            }
            throw new IOException("Неподдерживаемый или отсутствующий драйвер USB ISP: "+(String.IsNullOrEmpty(Service)?"не установлен":Service)+". Поддерживаются WinUSB и WCH/CH375 x64; драйвер автоматически не меняется.");
        }
    }

    internal static class UsbDevices
    {
        const uint Present=2, AllClasses=4, DeviceInterface=16;
        static readonly IntPtr Invalid=new IntPtr(-1);
        // CH375 interface, confirmed in both official x64 driver packages; not the WCH-Link GUID.
        internal static readonly Guid Ch375Interface=new Guid("5E7F6BDF-1CE5-4D78-BBCF-D20C44329F7D");
        [StructLayout(LayoutKind.Sequential)] struct DeviceInfo { public int Size; public Guid Class; public uint Instance; public IntPtr Reserved; }
        [StructLayout(LayoutKind.Sequential)] struct InterfaceInfo { public int Size; public Guid Class; public uint Flags; public IntPtr Reserved; }
        [DllImport("setupapi.dll", CharSet=CharSet.Unicode, SetLastError=true)] static extern IntPtr SetupDiGetClassDevs(IntPtr guid,string enumerator,IntPtr parent,uint flags);
        [DllImport("setupapi.dll", CharSet=CharSet.Unicode, SetLastError=true)] static extern IntPtr SetupDiGetClassDevs(ref Guid guid,string enumerator,IntPtr parent,uint flags);
        [DllImport("setupapi.dll", SetLastError=true)] static extern bool SetupDiEnumDeviceInfo(IntPtr set,uint index,ref DeviceInfo info);
        [DllImport("setupapi.dll", CharSet=CharSet.Unicode, SetLastError=true)] static extern bool SetupDiGetDeviceInstanceId(IntPtr set,ref DeviceInfo info,StringBuilder id,int length,out uint needed);
        [DllImport("setupapi.dll", SetLastError=true)] static extern bool SetupDiEnumDeviceInterfaces(IntPtr set,IntPtr device,ref Guid guid,uint index,ref InterfaceInfo info);
        [DllImport("setupapi.dll", CharSet=CharSet.Unicode, SetLastError=true)] static extern bool SetupDiGetDeviceInterfaceDetail(IntPtr set,ref InterfaceInfo info,IntPtr detail,uint size,out uint required,ref DeviceInfo device);
        [DllImport("setupapi.dll")] static extern bool SetupDiDestroyDeviceInfoList(IntPtr set);
        internal static IOException Error(string operation) { int code=Marshal.GetLastWin32Error(); return new IOException(operation+" (Windows "+code+"): "+new Win32Exception(code).Message+". Закройте другие ISP-программы, проверьте подключение BOOT и повторите запуск."); }
        static string InstanceId(IntPtr set,ref DeviceInfo info)
        {
            var value=new StringBuilder(1024); uint needed;
            if(!SetupDiGetDeviceInstanceId(set,ref info,value,value.Capacity,out needed)) throw Error("Чтение USB-идентичности");
            return value.ToString();
        }
        internal static List<UsbDevice> Scan()
        {
            var result=new List<UsbDevice>();
            IntPtr set=SetupDiGetClassDevs(IntPtr.Zero,"USB",IntPtr.Zero,Present|AllClasses);
            if(set==Invalid) throw Error("Поиск USB");
            try {
                for(uint i=0;;i++) {
                    var info=new DeviceInfo { Size=Marshal.SizeOf(typeof(DeviceInfo)) };
                    if(!SetupDiEnumDeviceInfo(set,i,ref info)) { if(Marshal.GetLastWin32Error()!=259) throw Error("Перечисление USB"); break; }
                    string id=InstanceId(set,ref info); if(!UsbDevice.IsIspId(id)) continue;
                    var device=new UsbDevice { Id=id, Service="", Version="" };
                    using(var key=Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Enum\"+id)) {
                        if(key==null) throw new IOException("USB ISP отключён во время определения драйвера.");
                        device.Service=Convert.ToString(key.GetValue("Service"));
                        using(var driver=Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Control\Class\"+Convert.ToString(key.GetValue("Driver"))))
                            if(driver!=null) device.Version=Convert.ToString(driver.GetValue("DriverVersion"));
                        using(var parameters=key.OpenSubKey("Device Parameters")) {
                            object raw=parameters==null?null:parameters.GetValue("DeviceInterfaceGUIDs");
                            var guids=new List<Guid>();
                            foreach(string text in raw as string[] ?? (raw is string?new[]{(string)raw}:new string[0])) { Guid guid; if(Guid.TryParse(text,out guid)) guids.Add(guid); }
                            device.Interfaces=guids.ToArray();
                        }
                    }
                    result.Add(device);
                }
            } finally { SetupDiDestroyDeviceInfoList(set); }
            return result;
        }
        internal static string PathFor(UsbDevice selected,UsbDriver driver)
        {
            var paths=new List<string>();
            foreach(Guid value in (driver==UsbDriver.Ch375?new[]{Ch375Interface}:selected.Interfaces).Distinct()) {
                Guid guid=value; IntPtr set=SetupDiGetClassDevs(ref guid,null,IntPtr.Zero,Present|DeviceInterface);
                if(set==Invalid) throw Error("Поиск интерфейса "+driver);
                try {
                    for(uint i=0;;i++) {
                        var info=new InterfaceInfo { Size=Marshal.SizeOf(typeof(InterfaceInfo)) };
                        if(!SetupDiEnumDeviceInterfaces(set,IntPtr.Zero,ref guid,i,ref info)) { if(Marshal.GetLastWin32Error()!=259) throw Error("Перечисление USB-интерфейсов"); break; }
                        var device=new DeviceInfo { Size=Marshal.SizeOf(typeof(DeviceInfo)) }; uint required;
                        SetupDiGetDeviceInterfaceDetail(set,ref info,IntPtr.Zero,0,out required,ref device);
                        if(required<8||required>65536) throw new IOException("Некорректный размер пути USB.");
                        IntPtr detail=Marshal.AllocHGlobal((int)required);
                        try {
                            Marshal.WriteInt32(detail,IntPtr.Size==8?8:6);
                            if(!SetupDiGetDeviceInterfaceDetail(set,ref info,detail,required,out required,ref device)) throw Error("Путь USB");
                            if(String.Equals(InstanceId(set,ref device),selected.Id,StringComparison.OrdinalIgnoreCase)) paths.Add(Marshal.PtrToStringUni(IntPtr.Add(detail,4)));
                        } finally { Marshal.FreeHGlobal(detail); }
                    }
                } finally { SetupDiDestroyDeviceInfoList(set); }
            }
            return NativeTransport.SelectOnly(paths);
        }
    }
}
