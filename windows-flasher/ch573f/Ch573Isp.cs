// SPDX-License-Identifier: MIT
// Chip validation and configuration; USB I/O and Flash protocol are shared.
using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;

namespace PhoneKeyboard.Wch
{
    internal interface ITransport : IDisposable { byte[] Exchange(byte command, byte[] body); }

    internal sealed class Programmer
    {
        private readonly ITransport transport;
        private byte[] key;
        private byte[] configuration;
        internal string UsbSerial { get { return BitConverter.ToString(configuration,18,6).Replace("-",""); } }
        internal Programmer(ITransport transport) { this.transport = transport; }
        internal void Identify()
        {
            byte[] message = new byte[18];
            // Factory ISP discovery token, common to the WCH ISP protocol.
            message[0] = 0x52; message[1] = 0x11;
            Encoding.ASCII.GetBytes("MCU ISP & WCH.CN").CopyTo(message, 2);
            byte[] identity = transport.Exchange(0xA1, message);
            if (identity.Length != 2 || identity[0] != 0x73 || identity[1] != 0x13)
                throw new IOException("Device is not CH573; no memory was changed.");
            byte[] config = transport.Exchange(0xA7, new byte[] {0x1F, 0});
            if (config.Length < 26 || config[14] != 0 || config[15] != 2 || config[16] != 9 || config[17] != 0)
                throw new IOException("This CH573 programmer is validated for BootROM 2.90 only.");
            configuration = config;
            int sum = 0; for (int i=18; i<26; ++i) sum += config[i];
            key = new byte[8]; for (int i=0; i<7; ++i) key[i] = (byte)sum; key[7] = (byte)(sum + 0x73);
            Console.WriteLine("CH573; BootROM 2.90; application 448 KiB; DataFlash preserved.");
            SetKey(); // Confirm the full UID-derived key before the first erase.
        }
        private void SetKey()
        {
            byte[] response = transport.Exchange(0xA3, new byte[30]);
            int sum = 0; foreach (byte value in key) sum += value;
            if (response.Length < 1 || response[0] != (byte)sum) throw new IOException("ISP encryption-key checksum mismatch.");
        }
        private static int Status(byte[] response)
        {
            if (response.Length != 2) throw new IOException("Malformed ISP status.");
            return BitConverter.ToUInt16(response, 0);
        }
        internal byte[] BackupDataFlash() { return IspFlashProtocol.ReadDataFlash(transport); }
        internal byte[] Configuration { get { return (byte[])configuration.Clone(); } }
        internal void WriteImage(byte[] image) { if((configuration[10]&0x40)==0) throw new IOException("BOOT recovery disabled."); IspFlashProtocol.Write(transport,image,key,true); }
        internal void VerifyImage(byte[] image) { IspFlashProtocol.Verify(transport,image,key); }
        internal void VerifySecond(byte[] image) { IspFlashProtocol.VerifySecond(transport,image,key); }
        internal void VerifyDataFlash(byte[] image) { IspFlashProtocol.CheckDataFlash(transport,image); }
        internal void Reset() { IspFlashProtocol.Reset(transport); }
        internal void EnableProgramming()
        {
            // CH573 factory debug mode can reject program/verify. Use the known
            // CH573 programming options: reset pin enabled, debug off, readout off.
            // Preserve BOOT recovery and every unrelated configuration bit.
            if ((configuration[10] & 0x40) == 0) throw new IOException("BOOT recovery is disabled.");
            byte desired=(byte)((configuration[10]&~0x98)|0x08);
            if(configuration[10]==desired) return;
            byte[] body=new byte[14]; body[0]=7;
            Buffer.BlockCopy(configuration,2,body,2,12); body[10]=desired;
            if(Status(transport.Exchange(0xA8,body))!=0) throw new IOException("CH573 programming configuration failed.");
            byte[] check=transport.Exchange(0xA7,new byte[]{0x1F,0});
            if(check.Length!=configuration.Length || check[10]!=desired) throw new IOException("CH573 configuration readback failed.");
            for(int i=0;i<check.Length;++i) if(i!=10 && check[i]!=configuration[i]) throw new IOException("Unrelated option changed.");
            configuration=check;
            Console.WriteLine("CH573 programming options set; BOOT and unrelated bits preserved.");
        }
    }

    internal static class Entry
    {
        private static int Main(string[] args)
        {
            try
            {
                if (args.Length != 1 || (args[0] != "info" && args[0] != "protect"))
                {
                    Console.Error.WriteLine("Usage: Ch573RomConfig.exe info | protect"); return 2;
                }
                using (var transport = new NativeTransport())
                {
                    var programmer = new Programmer(transport);
                    programmer.Identify();
                    if (args[0] == "protect") programmer.EnableProgramming();
                }
                return 0;
            }
            catch (Exception error) { Console.Error.WriteLine(error.Message); return 1; }
        }
    }
}
