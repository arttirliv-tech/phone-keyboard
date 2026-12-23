// SPDX-License-Identifier: MIT
// Uses only the Windows USB API. No vendor DLL or bundled kernel driver.
using System;
using System.ComponentModel;
using System.IO;
using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

namespace PhoneKeyboard.Wch
{
    internal sealed class WinUsbTransport : ITransport
    {
        SafeFileHandle file;
        IntPtr usb;

        [StructLayout(LayoutKind.Sequential, Pack=1)] struct InterfaceDescriptor { public byte Length,Type,Number,Alternate,Endpoints,Class,SubClass,Protocol,String; }
        [StructLayout(LayoutKind.Sequential)] struct PipeInfo { public uint Type; public byte Id; public ushort MaximumPacket; public byte Interval; }
        [DllImport("kernel32.dll", CharSet=CharSet.Unicode, SetLastError=true)] static extern SafeFileHandle CreateFile(string path,uint access,uint share,IntPtr security,uint disposition,uint flags,IntPtr template);
        [DllImport("winusb.dll", SetLastError=true)] static extern bool WinUsb_Initialize(SafeFileHandle file,out IntPtr handle);
        [DllImport("winusb.dll")] static extern bool WinUsb_Free(IntPtr handle);
        [DllImport("winusb.dll", SetLastError=true)] static extern bool WinUsb_QueryInterfaceSettings(IntPtr handle,byte alternate,out InterfaceDescriptor descriptor);
        [DllImport("winusb.dll", SetLastError=true)] static extern bool WinUsb_QueryPipe(IntPtr handle,byte alternate,byte index,out PipeInfo pipe);
        [DllImport("winusb.dll", SetLastError=true)] static extern bool WinUsb_SetPipePolicy(IntPtr handle,byte pipe,uint policy,uint length,ref uint value);
        [DllImport("winusb.dll", SetLastError=true)] static extern bool WinUsb_WritePipe(IntPtr handle,byte pipe,byte[] buffer,uint size,out uint written,IntPtr overlapped);
        [DllImport("winusb.dll", SetLastError=true)] static extern bool WinUsb_ReadPipe(IntPtr handle,byte pipe,byte[] buffer,uint size,out uint read,IntPtr overlapped);
        [DllImport("winusb.dll", SetLastError=true)] static extern bool WinUsb_GetDescriptor(IntPtr handle,byte type,byte index,ushort language,byte[] buffer,uint size,out uint written);

        static IOException Error(string operation) { return new IOException(operation+": "+new Win32Exception(Marshal.GetLastWin32Error()).Message); }
        internal WinUsbTransport(string path)
        {
            try {
                file=CreateFile(path,0xC0000000,0,IntPtr.Zero,3,0x40000000,IntPtr.Zero);
                if(file.IsInvalid) throw Error("Открытие USB ISP");
                if(!WinUsb_Initialize(file,out usb)) throw Error("Инициализация WinUSB");
                byte[] descriptor=new byte[18]; uint got;
                if(!WinUsb_GetDescriptor(usb,1,0,0,descriptor,18,out got)||got!=18 || (BitConverter.ToUInt16(descriptor,8)!=0x4348 && BitConverter.ToUInt16(descriptor,8)!=0x1A86) || BitConverter.ToUInt16(descriptor,10)!=0x55E0) throw new IOException("Неподходящий USB-дескриптор ISP.");
                InterfaceDescriptor settings;
                if(!WinUsb_QueryInterfaceSettings(usb,0,out settings)) throw Error("Дескриптор интерфейса ISP");
                bool input=false,output=false;
                for(byte i=0;i<settings.Endpoints;i++) { PipeInfo p; if(!WinUsb_QueryPipe(usb,0,i,out p)) throw Error("USB endpoints"); if(p.Type==2 && p.Id==0x82)input=true; if(p.Type==2 && p.Id==2)output=true; }
                if(!input||!output) throw new IOException("Не найдены bulk endpoints 02/82.");
                uint timeout=5000; if(!WinUsb_SetPipePolicy(usb,2,3,4,ref timeout)||!WinUsb_SetPipePolicy(usb,0x82,3,4,ref timeout)) throw Error("Таймаут WinUSB");
            } catch { Dispose(); throw; }
        }
        public byte[] Exchange(byte command,byte[] body)
        {
            if(usb==IntPtr.Zero) throw new IOException("WinUSB уже закрыт.");
            byte[] packet=NativeTransport.Packet(command,body); uint size;
            if(!WinUsb_WritePipe(usb,2,packet,(uint)packet.Length,out size,IntPtr.Zero)) throw Error("Запись USB ISP");
            if(size!=packet.Length) throw new IOException("Неполная передача USB ISP; повторная запись автоматически не выполняется.");
            byte[] response=new byte[64];
            if(!WinUsb_ReadPipe(usb,0x82,response,64,out size,IntPtr.Zero)) throw Error("Чтение USB ISP");
            return NativeTransport.Payload(command,response,(int)size);
        }
        public void Dispose() { if(usb!=IntPtr.Zero){WinUsb_Free(usb);usb=IntPtr.Zero;} if(file!=null){file.Dispose();file=null;} }
    }
}
