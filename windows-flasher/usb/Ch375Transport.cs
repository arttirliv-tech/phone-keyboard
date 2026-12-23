// SPDX-License-Identifier: MIT
// Direct documented CH375 driver ABI, no WCH user DLL. See docs/windows-usb-drivers.md.
using System;
using System.IO;
using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

namespace PhoneKeyboard.Wch
{
    internal interface ICh375Io : IDisposable
    {
        int Control(byte[] buffer,int inputLength,int outputLength);
    }
    internal sealed class Ch375Io : ICh375Io
    {
        SafeFileHandle file;
        internal const uint Command=0x00223CDC;
        [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)] static extern SafeFileHandle CreateFile(string path,uint access,uint share,IntPtr security,uint disposition,uint flags,IntPtr template);
        [DllImport("kernel32.dll",SetLastError=true)] static extern bool DeviceIoControl(SafeFileHandle file,uint command,[In,Out] byte[] input,int inputLength,[In,Out] byte[] output,int outputLength,out int returned,IntPtr overlapped);
        internal Ch375Io(string path)
        {
            file=CreateFile(path,0xC0000000,0,IntPtr.Zero,3,0,IntPtr.Zero);
            if(file.IsInvalid) { var error=UsbDevices.Error("Открытие WCH/CH375 (возможно, устройство занято)"); Dispose(); throw error; }
        }
        public int Control(byte[] buffer,int inputLength,int outputLength)
        {
            if(file==null) throw new IOException("WCH/CH375 уже закрыт.");
            int returned;
            if(!DeviceIoControl(file,Command,buffer,inputLength,buffer,outputLength,out returned,IntPtr.Zero)) throw UsbDevices.Error("Обмен WCH/CH375 (тайм-аут или отключение USB)");
            return returned;
        }
        public void Dispose() { if(file!=null){file.Dispose();file=null;} }
    }
    internal sealed class Ch375Transport : ITransport
    {
        ICh375Io io;
        internal Ch375Transport(ICh375Io io)
        {
            this.io=io;
            try {
                Call(11,new byte[]{1},1,72,72); // Driver-side exclusive claim in addition to CreateFile sharing.
                // CH375SetTimeoutEx equivalent: four DWORD timeouts, not a guessed DLL ABI.
                byte[] timeouts=new byte[16];for(int i=0;i<4;i++) Buffer.BlockCopy(BitConverter.GetBytes(5000),0,timeouts,i*4,4);
                Call(15,timeouts,16,72,72);
                byte[] descriptor=Call(4,new byte[]{0x80,6,0,1,0,0,18,0},8,72,26);
                if(descriptor.Length!=18||descriptor[0]!=18||descriptor[1]!=1||(BitConverter.ToUInt16(descriptor,8)!=0x4348&&BitConverter.ToUInt16(descriptor,8)!=0x1A86)||BitConverter.ToUInt16(descriptor,10)!=0x55E0)
                    throw new IOException("Неподходящий USB-дескриптор WCH/CH375 ISP.");
            } catch { Dispose(); throw; }
        }
        byte[] Call(uint function,byte[] data,int length,int inputLength,int outputLength)
        {
            if(io==null) throw new IOException("Сеанс WCH/CH375 закрыт.");
            byte[] buffer=new byte[Math.Max(72,Math.Max(inputLength,outputLength))];
            Buffer.BlockCopy(BitConverter.GetBytes(function),0,buffer,0,4);
            Buffer.BlockCopy(BitConverter.GetBytes(length),0,buffer,4,4);
            Buffer.BlockCopy(data,0,buffer,8,data.Length);
            int returned=io.Control(buffer,inputLength,outputLength);
            // CH375_A64 3.6 reports header + transferred bytes for bulk OUT even
            // with an 8-byte output buffer. Only that command may report the
            // input size; reads must still fit the actual output buffer.
            int maximumReturned=function==7?Math.Max(inputLength,outputLength):outputLength;
            if(returned<8||returned>maximumReturned||BitConverter.ToInt32(buffer,0)<0) throw new IOException("Ошибка или неполный заголовок WCH/CH375.");
            int actual=BitConverter.ToInt32(buffer,4);
            if(actual<0||actual>64) throw new IOException("Некорректная длина WCH/CH375.");
            // For writes only the 8-byte header is read, including the transferred count.
            if(function==7) {
                if(actual!=length) throw new IOException("Неполная передача WCH/CH375. Автоматического повтора записи нет.");
                return new byte[0];
            }
            if(function==11||function==15) return new byte[0]; // Setters have no response payload; mLength may retain the input size.
            if(actual>returned-8) throw new IOException("Неполные данные WCH/CH375.");
            byte[] result=new byte[actual];Buffer.BlockCopy(buffer,8,result,0,actual);return result;
        }
        public byte[] Exchange(byte command,byte[] body)
        {
            try {
                byte[] packet=NativeTransport.Packet(command,body);
                Call(7,packet,packet.Length,8+packet.Length,8);
                byte[] response=Call(6,new byte[0],64,8,72);
                return NativeTransport.Payload(command,response,response.Length);
            } catch { Dispose(); throw; }
        }
        public void Dispose() { if(io!=null){var value=io;io=null;value.Dispose();} }
    }
}
