using System;
using System.IO;

namespace PhoneKeyboard.Wch
{
    internal sealed class FakeRom : ITransport
    {
        internal byte Chip = 0x82;
        internal byte[] Config = new byte[26];
        internal bool CorruptReadback;
        internal int Writes;
        internal FakeRom()
        {
            Config[10] = 0xD5; Config[11] = 0x0F; Config[12] = 0xFF; Config[13] = 0x4F;
            Config[15] = 2; Config[16] = 4;
            for (int i=2; i<10; ++i) Config[i] = 255;
        }
        public byte[] Exchange(byte command, byte[] body)
        {
            if (command == 0xA1) return new byte[] { Chip, 0x16 };
            if (command == 0xA7) return (byte[])Config.Clone();
            if (command == 0xA3) return new byte[] {0x82};
            if (command != 0xA8) throw new Exception("Unexpected ROM command: " + command);
            if (body.Length != 14 || body[0] != 7 || body[1] != 0) throw new Exception("Invalid config mask.");
            ++Writes; Buffer.BlockCopy(body, 2, Config, 2, 12);
            if (CorruptReadback) Config[3] ^= 1;
            return new byte[2];
        }
        public void Dispose() { }
    }
    internal static class RomConfigTests
    {
        static void Assert(bool value) { if (!value) throw new Exception("Assertion failed."); }
        static void Reject(Action action) { try { action(); } catch (IOException) { return; } throw new Exception("Expected rejection."); }
        public static int Main()
        {
            var rom = new FakeRom(); var initial = (byte[])rom.Config.Clone(); var config = new Programmer(rom);
            config.Identify(); config.EnableProgramming(); Assert(rom.Writes == 1);
            for (int i=0; i<initial.Length; ++i) Assert(rom.Config[i] == (i == 10 ? (initial[i] & ~0x90) : initial[i]));
            config.EnableProgramming(); Assert(rom.Writes == 1);
            foreach(byte options in new byte[]{0x45,0x55,0xC5,0xD5,0x4D,0x5D,0xCD,0xDD}) {
                rom=new FakeRom();rom.Config[10]=options;initial=(byte[])rom.Config.Clone();config=new Programmer(rom);
                config.Identify();config.EnableProgramming();
                for(int i=0;i<initial.Length;++i) Assert(rom.Config[i]==(i==10?(initial[i]&~0x90):initial[i]));
                int writes=rom.Writes;Assert(writes==(options==(options&~0x90)?0:1));
                config.EnableProgramming();Assert(rom.Writes==writes);
            }
            rom = new FakeRom(); rom.Chip = 0x83; config = new Programmer(rom); Reject(config.Identify); Assert(rom.Writes == 0);
            rom = new FakeRom(); rom.Config[16] = 3; config = new Programmer(rom); Reject(config.Identify); Assert(rom.Writes == 0);
            rom = new FakeRom(); rom.Config[10] &= 0xBF; config = new Programmer(rom); config.Identify(); Reject(config.EnableProgramming); Assert(rom.Writes == 0);
            rom = new FakeRom(); rom.CorruptReadback = true; config = new Programmer(rom); config.Identify(); Reject(config.EnableProgramming);
            Console.WriteLine("ROM config: preserved bits, idempotence, chip/version/recovery guards, readback corruption: PASS");
            return 0;
        }
    }
}
