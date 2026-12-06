using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Threading;
using System.Threading.Tasks;
using PhoneKeyboardFlasher;

internal static class FlasherTests
{
    private const string GoodStatus = "PhoneKeyboard 0.5; protocol=4; parserTest=1; securityTest=1; planTest=1; reports=0; USB=1; BLE=0; owner=0; pairing=0";
    private static int passed;
    private static FirmwareImage image;
    private static readonly BoardTarget Port = new BoardTarget { Id = "COM26", Label = "PhoneKeyboard (COM26)" };
    private static readonly BoardTarget Drive = new BoardTarget { Id = "X:\\", Label = "nice!nano UF2", IsDrive = true };

    private static int Main(string[] args)
    {
        try
        {
            byte[] bytes = File.ReadAllBytes(args[0]);
            image = new FirmwareImage(bytes, "0.5", 4, args[1]);
            Test("packaged firmware", () => Assert(image.Bytes.Length > 0));
            Test("empty UF2", () => Reject(() => FirmwareImage.Validate(new byte[0])));
            Test("truncated UF2", () => Reject(() => FirmwareImage.Validate(new byte[513])));
            Mutated("bad start magic", bytes, 0, 0);
            Mutated("bad end magic", bytes, 508, 0);
            Mutated("wrong family", bytes, 28, 1);
            Mutated("bootloader range", bytes, 12, 0xF0000);
            Mutated("SoftDevice range", bytes, 12, 0x25000);
            Mutated("oversized block", bytes, 16, 512);
            Mutated("unrecognized flags", bytes, 8, 0x2001);
            Mutated("wrong block count", bytes, 24, 1);
            Mutated("duplicate number", bytes, 512 + 20, 0);
            Mutated("duplicate address", bytes, 512 + 12, BitConverter.ToUInt32(bytes, 12));
            Test("payload integrity", () => { var copy = (byte[])bytes.Clone(); copy[40] ^= 1; Reject(() => new FirmwareImage(copy, "0.5", 4, args[1])); });
            string info = "UF2 Bootloader 0.6.0\r\nModel: nice!nano\r\nBoard-ID: nRF52840-nicenano\r\nSoftDevice: S140 version 6.1.1\r\n";
            Test("compatible bootloader", () => Assert(BoardIdentity.IsCompatible(info)));
            Test("different board", () => Assert(!BoardIdentity.IsCompatible(info.Replace("nicenano", "feather"))));
            Test("different SoftDevice", () => Assert(!BoardIdentity.IsCompatible(info.Replace("6.1.1", "7.3.0"))));
            Test("missing SoftDevice", () => Assert(!BoardIdentity.IsCompatible("Board-ID: nRF52840-nicenano\r\n")));
            Test("exact board id", () => Assert(!BoardIdentity.IsCompatible(info.Replace("nicenano", "nicenano-other"))));
            Test("healthy firmware status", () => Assert(BoardIdentity.IsExpected(GoodStatus, image)));
            Test("wrong version", () => Assert(!BoardIdentity.IsExpected(GoodStatus.Replace("0.5", "0.4"), image)));
            Test("wrong protocol", () => Assert(!BoardIdentity.IsExpected(GoodStatus.Replace("protocol=4", "protocol=3"), image)));
            Test("security self-test failed", () => Assert(!BoardIdentity.IsExpected(GoodStatus.Replace("securityTest=1", "securityTest=0"), image)));
            Test("USB not mounted", () => Assert(!BoardIdentity.IsExpected(GoodStatus.Replace("USB=1", "USB=0"), image)));
            Test("value prefix rejected", () => Assert(!BoardIdentity.IsExpected(GoodStatus.Replace("USB=1", "USB=10"), image)));
            Test("unrelated serial response", () => Assert(!BoardIdentity.IsPhoneKeyboard("AT OK")));
            string chStatus="PhoneKeyboard 0.5.0-ch582f.2; protocol=4; platform=ch582f; parserTest=1; securityTest=1; planTest=1; USB=1; bleInit=0";
            Test("CH582 semantic version parsed",()=>Assert(BoardIdentity.IsPhoneKeyboard(chStatus)));
            Test("CH582 status model",()=>Assert(BoardProfiles.FromStatus(chStatus)==BoardModel.Ch582f));
            Test("legacy NRF status model",()=>Assert(BoardProfiles.FromStatus(GoodStatus)==BoardModel.Nrf52840));
            Test("CH582 cannot verify as NRF",()=>Assert(!BoardIdentity.IsExpected(chStatus,image)));
            Test("unrelated WCH product",()=>Assert(BoardProfiles.FromUsb(@"USB\VID_1A86&PID_8040&MI_02\X","Other device")==BoardModel.Unknown));
            Test("confirmed WCH product",()=>Assert(BoardProfiles.FromUsb(@"USB\VID_1A86&PID_8040&MI_02\X","PhoneKeyboard CH582F")==BoardModel.Ch582f));
            Test("NRF USB identity",()=>Assert(BoardProfiles.FromUsb(@"USB\VID_239A&PID_8029\X",null)==BoardModel.Nrf52840));
            Test("CH573 ISP not guessed as CH582",()=>Assert(BoardProfiles.FromUsb(@"USB\VID_4348&PID_55E0\X","USB Module")==BoardModel.Unknown));
            var chTarget=new BoardTarget{Id="COM13",Model=BoardModel.Ch582f};
            var ch573=new BoardTarget{Id="COM30",Model=BoardModel.Ch573f};
            Test("CH573 product identified",()=>Assert(BoardProfiles.FromUsb(@"USB\VID_1A86&PID_8040&MI_02\X","PhoneKeyboard CH573F")==BoardModel.Ch573f));
            Test("CH573 status identified",()=>Assert(BoardProfiles.FromStatus("PhoneKeyboard 0.5.0-ch573f.1; protocol=4; platform=ch573f;")==BoardModel.Ch573f));
            Test("CH573 auto resolution",()=>Assert(BoardProfiles.Resolve(BoardModel.Unknown,ch573)==BoardModel.Ch573f));
            Test("CH582 image rejected for CH573",()=>RejectIo(()=>BoardProfiles.Resolve(BoardModel.Ch582f,ch573)));
            Test("CH573 image rejected for CH582",()=>RejectIo(()=>BoardProfiles.Resolve(BoardModel.Ch573f,chTarget)));
            Test("CH573 image rejected for NRF",()=>RejectIo(()=>BoardProfiles.Resolve(BoardModel.Ch573f,Drive)));
            Test("CH573 boot instructions",()=>Assert(BoardProfiles.BootHint(BoardModel.Ch573f).Contains("CH573F") && !BoardProfiles.BootHint(BoardModel.Ch573f).Contains("RST")));
            Test("auto selects known model",()=>Assert(BoardProfiles.AutoSelect(new[]{Port,chTarget})==chTarget));
            Test("auto never selects generic COM",()=>Assert(BoardProfiles.AutoSelect(new[]{Port})==null));
            Test("ambiguous models not auto selected",()=>Assert(BoardProfiles.AutoSelect(new[]{Drive,chTarget})==null));
            Test("manual model waiting without port",()=>Assert(BoardProfiles.Resolve(BoardModel.Ch582f,null)==BoardModel.Ch582f));
            Test("auto resolves CH582",()=>Assert(BoardProfiles.Resolve(BoardModel.Unknown,chTarget)==BoardModel.Ch582f));
            Test("manual mismatch rejected",()=>RejectIo(()=>BoardProfiles.Resolve(BoardModel.Nrf52840,chTarget)));
            Test("unknown auto rejected",()=>RejectIo(()=>BoardProfiles.Resolve(BoardModel.Unknown,Port)));
            RunAsyncTests().GetAwaiter().GetResult();
            Console.WriteLine("PASS: " + passed + " checks. No real hardware was accessed.");
            return 0;
        }
        catch (Exception error) { Console.Error.WriteLine(error); return 1; }
    }

    private static async Task RunAsyncTests()
    {
        var isp=new BoardTarget{Id="ISP",IsIsp=true,Model=BoardModel.Ch582f};
        var bootFake=new FakeTransport { Discovery=()=>new List<BoardTarget>{Drive,isp} };
        var chosen=await BootWaitService.Wait(bootFake,BoardModel.Ch582f,CancellationToken.None);
        Test("wait chooses ISP rather than other UF2",()=>Assert(chosen==isp));
        var isp573=new BoardTarget{Id="ISP573",IsIsp=true,Model=BoardModel.Ch573f};
        bootFake.Discovery=()=>new List<BoardTarget>{Drive,isp573};
        chosen=await BootWaitService.Wait(bootFake,BoardModel.Ch573f,CancellationToken.None);
        Test("CH573 wait selects confirmed CH573",()=>Assert(chosen==isp573));
        bool wrongWch=false;
        try { await BootWaitService.Wait(bootFake,BoardModel.Ch582f,CancellationToken.None); } catch(IOException) { wrongWch=true; }
        Test("CH582 wait rejects CH573",()=>Assert(wrongWch));
        bootFake.Discovery=()=>new List<BoardTarget>{Drive,isp};
        chosen=await BootWaitService.Wait(bootFake,BoardModel.Nrf52840,CancellationToken.None);
        Test("wait chooses UF2 rather than ISP",()=>Assert(chosen==Drive));
        bootFake.Discovery=()=>new List<BoardTarget>{isp,new BoardTarget{Id="ISP2",IsIsp=true}};
        bool rejected=false;
        try { await BootWaitService.Wait(bootFake,BoardModel.Ch582f,CancellationToken.None); } catch(IOException) { rejected=true; }
        Test("multiple ISP devices rejected",()=>Assert(rejected));
        bootFake.Discovery=()=>new List<BoardTarget>{new BoardTarget{Id="CH573",IsIsp=true}};
        rejected=false;
        try { await BootWaitService.Wait(bootFake,BoardModel.Ch582f,CancellationToken.None); } catch(IOException) { rejected=true; }
        Test("unconfirmed ISP rejected",()=>Assert(rejected));
        using(var cancellation=new CancellationTokenSource())
        {
            bootFake.Discovery=()=>{cancellation.Cancel();return new List<BoardTarget>{isp};};
            bool cancelled=false;
            try { await BootWaitService.Wait(bootFake,BoardModel.Ch582f,cancellation.Token); } catch(OperationCanceledException) { cancelled=true; }
            Test("cancel during detection never returns a flash target",()=>Assert(cancelled));
        }
        var fake = new FakeTransport();
        var result = await new FlashService(fake).Flash(Port, image, (s, p) => { });
        Test("COM reset/write/verify", () => Assert(result.Verified && fake.ResetCount == 1 && fake.WriteCount == 1 && fake.WrittenDrive == Drive.Id));
        fake = new FakeTransport { InitialStatus="PhoneKeyboard 0.5.0-ch582f.2; protocol=4; platform=ch582f;" };
        await MustFail("CH582 response never gets NRF boot command",fake,Port);
        Test("cross-platform no reset or write",()=>Assert(fake.ResetCount==0&&fake.WriteCount==0));
        fake = new FakeTransport();
        await MustFail("WCH ISP cannot receive UF2",fake,new BoardTarget{Id="ISP",IsIsp=true,Model=BoardModel.Ch582f});
        Test("ISP cross-platform no writes",()=>Assert(fake.ResetCount==0&&fake.WriteCount==0));
        fake = new FakeTransport { InitialStatus = "unrelated device" };
        await MustFail("wrong port never resets or writes", fake, Port);
        Test("wrong port no side effects", () => Assert(fake.ResetCount == 0 && fake.WriteCount == 0));
        fake = new FakeTransport { NoBootDrive = true };
        await MustFail("boot timeout", fake, Port);
        Test("boot timeout no write", () => Assert(fake.WriteCount == 0));
        fake = new FakeTransport { TwoNewDrives = true };
        await MustFail("multiple new boards", fake, Port);
        Test("ambiguous boards no write", () => Assert(fake.WriteCount == 0));
        fake = new FakeTransport { WriteError = true };
        await MustFail("disconnected during write", fake, Port);
        Test("failed write not retried", () => Assert(fake.WriteCount == 1 && fake.PostReadCount == 0));
        fake = new FakeTransport { AlreadyInBoot = true };
        result = await new FlashService(fake).Flash(Drive, image, (s, p) => { });
        Test("manual UF2 recovery", () => Assert(result.Verified && fake.ResetCount == 0 && fake.WriteCount == 1));
        fake = new FakeTransport { MissingAtWrite = true };
        await MustFail("drive disappears before write", fake, Port);
        Test("missing target no write", () => Assert(fake.WriteCount == 0));
        fake = new FakeTransport { AfterStatus = GoodStatus.Replace("securityTest=1", "securityTest=0") };
        result = await new FlashService(fake).Flash(Port, image, (s, p) => { });
        Test("failed self-test never green", () => Assert(!result.Verified && result.Status.Contains("securityTest=0")));
        fake = new FakeTransport { NoReturn = true };
        result = await new FlashService(fake).Flash(Port, image, (s, p) => { });
        Test("no post-flash response not verified", () => Assert(!result.Verified));
        fake = new FakeTransport { PreexistingOnly = true };
        await MustFail("preexisting other board ignored", fake, Port);
        Test("other board never written", () => Assert(fake.WriteCount == 0));
    }

    private static async Task MustFail(string name, FakeTransport fake, BoardTarget target)
    {
        bool failed = false;
        try { await new FlashService(fake).Flash(target, image, (s, p) => { }); }
        catch (IOException) { failed = true; }
        Test(name, () => Assert(failed));
    }

    private static void Test(string name, Action body)
    {
        try { body(); passed++; }
        catch (Exception error) { throw new Exception("FAIL: " + name, error); }
    }
    private static void Assert(bool condition) { if (!condition) throw new Exception("Assertion failed"); }
    private static void Reject(Action body)
    {
        try { body(); } catch (InvalidDataException) { return; }
        throw new Exception("Invalid data accepted");
    }
    private static void RejectIo(Action body)
    {
        try { body(); } catch(IOException) { return; }
        throw new Exception("Unsafe model accepted");
    }
    private static void Mutated(string name, byte[] bytes, int offset, uint value)
    {
        Test(name, () => { var copy = (byte[])bytes.Clone(); Buffer.BlockCopy(BitConverter.GetBytes(value), 0, copy, offset, 4); Reject(() => FirmwareImage.Validate(copy)); });
    }

    private sealed class FakeTransport : IBoardTransport
    {
        internal string InitialStatus = GoodStatus;
        internal string AfterStatus = GoodStatus;
        internal bool NoBootDrive, TwoNewDrives, WriteError, AlreadyInBoot, MissingAtWrite, NoReturn, PreexistingOnly;
        internal int ResetCount, WriteCount, PostReadCount;
        internal string WrittenDrive;
        private int bootScans;
        internal Func<List<BoardTarget>> Discovery;
        public Task<List<BoardTarget>> GetTargets()
        {
            if(Discovery!=null) return Task.FromResult(Discovery());
            var list = new List<BoardTarget>();
            // Another board is always attached. It must never become the flash destination.
            list.Add(new BoardTarget { Id = "Y:\\", Label = "Other UF2 board", IsDrive = true });
            list.Add(new BoardTarget { Id = "COM99", Label = "PhoneKeyboard other (COM99)" });
            if (WriteCount > 0) { if (!NoReturn) list.Add(Port); }
            else if (ResetCount > 0)
            {
                bootScans++;
                if (!NoBootDrive && !PreexistingOnly && !(MissingAtWrite && bootScans > 1)) list.Add(Drive);
                if (TwoNewDrives) list.Add(new BoardTarget { Id = "Z:\\", IsDrive = true });
            }
            else if (AlreadyInBoot) list.Add(Drive);
            else list.Add(Port);
            return Task.FromResult(list);
        }
        public Task<string> ReadStatus(string port)
        {
            Assert(port == Port.Id);
            if (WriteCount > 0) PostReadCount++;
            return Task.FromResult(WriteCount > 0 ? AfterStatus : InitialStatus);
        }
        public Task EnterBootloader(string port) { Assert(port == Port.Id); ResetCount++; return Task.FromResult(0); }
        public Task WriteFirmware(string drive, byte[] bytes, Action<int> progress)
        {
            WriteCount++; WrittenDrive = drive;
            Assert(drive == Drive.Id && bytes.Length == image.Bytes.Length);
            if (WriteError) throw new IOException("Simulated USB disconnect");
            progress(100);
            return Task.FromResult(0);
        }
        public Task Delay(int milliseconds) { return Task.FromResult(0); }
    }
}
