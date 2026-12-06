using System;
using System.IO;
namespace PhoneKeyboard.Wch {
    internal sealed class FakeRom : ITransport {
        internal byte Chip=0x73;
        internal byte[] Config=new byte[26], Flash=new byte[4096];
        internal int Writes, Erases, ProgramCommands;
        internal bool CorruptReadback, RejectVerify, RejectWrite, FakeWriteSuccess;
        internal FakeRom() { Config[10]=0xD5; Config[11]=0x0F; Config[12]=0xFF; Config[13]=0x4F; Config[15]=2; Config[16]=9; }
        public byte[] Exchange(byte command,byte[] body) {
            if(command==0xA1) return new byte[]{Chip,0x13};
            if(command==0xA7) return (byte[])Config.Clone();
            if(command==0xA3) return new byte[]{0x73};
            if(command==0xA8) { ++Writes; if(body.Length!=14 || body[0]!=7 || body[1]!=0) throw new Exception("Bad mask"); Buffer.BlockCopy(body,2,Config,2,12); if(CorruptReadback) Config[3]^=1; return new byte[2]; }
            if(command==0xA4) { ++Erases; Array.Clear(Flash,0,Flash.Length); return new byte[2]; }
            int offset=BitConverter.ToInt32(body,0);
            if(command==0xA5) {
                ++ProgramCommands;
                if(RejectWrite) return new byte[]{1,0};
                if(!FakeWriteSuccess) for(int i=5;i<body.Length;++i) Flash[offset+i-5]=(byte)(body[i] ^ ((i-5)%8==7?0x73:0));
                return new byte[]{0xFE,0};
            }
            if(command==0xA6) {
                if(RejectVerify) return new byte[]{0x0E,0};
                for(int i=5;i<body.Length;++i) if(Flash[offset+i-5]!=(byte)(body[i] ^ ((i-5)%8==7?0x73:0))) return new byte[]{0x0E,0};
                return new byte[2];
            }
            throw new Exception("Unexpected command");
        }
        public void Dispose() {}
    }
    internal static class RomConfigTests {
        static void Assert(bool value) { if(!value) throw new Exception("Assertion failed"); }
        static void Reject(Action action) { try { action(); } catch(IOException) { return; } throw new Exception("Expected rejection"); }
        public static int Main() {
            var rom=new FakeRom(); var original=(byte[])rom.Config.Clone(); var p=new Programmer(rom);
            p.Identify(); p.EnableProgramming(); Assert(rom.Writes==1 && rom.Config[10]==0x4D);
            for(int i=0;i<original.Length;++i) Assert(i==10 || rom.Config[i]==original[i]);
            Assert((rom.Config[10]&0x40)!=0); p.EnableProgramming(); Assert(rom.Writes==1);
            rom=new FakeRom{Chip=0x82}; p=new Programmer(rom); Reject(p.Identify); Assert(rom.Writes==0 && rom.Erases==0);
            rom=new FakeRom(); rom.Config[16]=4; p=new Programmer(rom); Reject(p.Identify);
            rom=new FakeRom(); rom.Config[10]&=0xBF; p=new Programmer(rom); p.Identify(); Reject(p.EnableProgramming); Assert(rom.Writes==0);
            rom=new FakeRom{CorruptReadback=true}; p=new Programmer(rom); p.Identify(); Reject(p.EnableProgramming);
            byte[] image=new byte[1024]; for(int i=0;i<image.Length;++i) image[i]=(byte)(i*17+3);
            rom=new FakeRom(); p=new Programmer(rom); p.Identify(); Reject(()=>p.WriteImage(new byte[0])); Reject(()=>p.WriteImage(new byte[0x70000])); Assert(rom.Erases==0);
            p.WriteImage(image); p.VerifyImage(image); Assert(rom.Erases==1 && rom.ProgramCommands>1);
            image[200]^=1; Reject(()=>p.VerifyImage(image)); image[200]^=1;
            rom=new FakeRom{RejectWrite=true}; p=new Programmer(rom); p.Identify(); Reject(()=>p.WriteImage(image));
            rom=new FakeRom{FakeWriteSuccess=true}; p=new Programmer(rom); p.Identify(); p.WriteImage(image); Reject(()=>p.VerifyImage(image));
            rom=new FakeRom{RejectVerify=true}; p=new Programmer(rom); p.Identify(); p.WriteImage(image); Reject(()=>p.VerifyImage(image)); Reject(()=>p.VerifySecond(image));
            Console.WriteLine("PASS: CH573 identity, ROM, BOOT preservation, config readback, bounds, full-image verification and false-success rejection."); return 0;
        }
    }
}
