// SPDX-License-Identifier: MIT
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;

namespace PhoneKeyboard.Wch
{
    internal static class UsbTransportTests
    {
        static int count;
        static void Check(bool value,string reason) { count++;if(!value)throw new Exception(reason); }
        static void Reject(Action action,string reason)
        {
            count++;try { action(); } catch(IOException) { return; }throw new Exception("Expected failure: "+reason);
        }
        static UsbDevice Device(string service="CH375_A64",string version="3.6.2026.04",string serial="one")
        { return new UsbDevice{Id=@"USB\VID_4348&PID_55E0\"+serial,Service=service,Version=version}; }

        sealed class FakeIo : ICh375Io
        {
            internal int Closed, Writes, Reads, Exclusives, Timeouts;
            internal bool BadDescriptor, ShortHeader, NegativeStatus, BadLength, Truncated, PartialWrite, BadCommand, FailWrite, FailRead, RejectTimeout, RejectExclusive;
            internal bool HeaderOnlyWrite, OverreportedWrite;
            internal string LastError;
            internal byte[] LastPacket;
            internal ITransport Rom;
            public int Control(byte[] b,int input,int output)
            {
                uint function=BitConverter.ToUInt32(b,0);int length=BitConverter.ToInt32(b,4);
                byte[] data=new byte[64];int actual=0,returned=8;
                if(function==11) {
                    Check(input==72&&output==72&&length==1&&b[8]==1,"exclusive ABI"); Exclusives++;
                    actual=1; // A header-only setter reply can retain the input mLength.
                    if(RejectExclusive) throw new IOException("busy");
                }
                else if(function==15) {
                    Check(input==72&&output==72&&length==16,"timeout ABI");
                    for(int i=0;i<4;i++) Check(BitConverter.ToInt32(b,8+i*4)==5000,"finite timeout");
                    Timeouts++;if(RejectTimeout)throw new IOException("timeout setup rejected");
                }
                else if(function==4) {
                    Check(input==72&&output==26&&length==8&&b.Skip(8).Take(8).SequenceEqual(new byte[]{128,6,0,1,0,0,18,0}),"descriptor ABI");
                    data[0]=18;data[1]=1;data[8]=0x48;data[9]=0x43;data[10]=0xE0;data[11]=0x55;
                    if(BadDescriptor)data[10]=0;actual=18;returned=26;
                }
                else if(function==7) {
                    Check(input==8+length&&output==8&&length>=3&&length<=64,"bulk OUT ABI");
                    Writes++;LastPacket=b.Skip(8).Take(length).ToArray();actual=PartialWrite?length-1:length;
                    // Real CH375_A64 3.6 returns the input size despite output==8.
                    returned=HeaderOnlyWrite?8:8+actual;
                    if(OverreportedWrite)returned=input+1;
                    if(FailWrite)throw new IOException("write disconnected");
                }
                else if(function==6) {
                    Check(input==8&&output==72&&length==64,"bulk IN ABI");Reads++;
                    if(FailRead)throw new IOException(LastError??"read timeout");
                    data[0]=BadCommand?(byte)0:LastPacket[0];data[2]=2;data[4]=7;data[5]=8;actual=6;returned=14;
                    if(Rom!=null) {
                        byte[] payload=Rom.Exchange(LastPacket[0],LastPacket.Skip(3).ToArray());
                        data[2]=(byte)payload.Length;Buffer.BlockCopy(payload,0,data,4,payload.Length);actual=4+payload.Length;returned=8+actual;
                    }
                    if(Truncated)returned=13;
                    if(BadLength)actual=65;
                    if(ShortHeader)returned=7;
                }
                else throw new Exception("Unexpected driver command "+function);
                Array.Clear(b,0,b.Length);Buffer.BlockCopy(BitConverter.GetBytes(NegativeStatus&&function==6?unchecked((int)0xC0000001):0),0,b,0,4);
                Buffer.BlockCopy(BitConverter.GetBytes(actual),0,b,4,4);Buffer.BlockCopy(data,0,b,8,Math.Min(data.Length,b.Length-8));return returned;
            }
            public void Dispose() { Closed++; }
        }
        sealed class Lease : IDisposable { internal int Closed;public void Dispose(){Closed++;} }
        sealed class Environment : IUsbEnvironment
        {
            internal UsbDevice[] Devices={Device()};
            internal Lease Lock=new Lease(); internal FakeIo Io=new FakeIo();
            internal int Opens, Exchanges, Closes; internal UsbDriver Chosen;
            internal bool FailOpen, FailExchange;
            internal sealed class FakeWinUsb : ITransport
            {
                readonly Environment env;internal FakeWinUsb(Environment env){this.env=env;}
                public byte[] Exchange(byte command,byte[] body){env.Exchanges++;if(env.FailExchange)throw new IOException("WinUSB disconnected");return new byte[]{7,8};}
                public void Dispose(){env.Closes++;}
            }
            public IDisposable Acquire(){return Lock;}
            public IEnumerable<UsbDevice> Scan(){return Devices;}
            public ITransport Open(UsbDevice device,UsbDriver driver){Opens++;Chosen=driver;if(FailOpen)throw new IOException("access denied");return driver==UsbDriver.Ch375?(ITransport)new Ch375Transport(Io):new FakeWinUsb(this);}
        }
        sealed class IdentityRom : ITransport
        {
            internal byte Chip=0x73, Family=0x13, Minor=9;
            internal bool ShortIdentity, ShortConfig, Timeout;
            internal readonly List<byte> Commands=new List<byte>();
            public byte[] Exchange(byte command,byte[] body) {
                Commands.Add(command);if(Timeout)throw new IOException("timeout");
                if(command==0xA1) return ShortIdentity?new byte[1]:new[]{Chip,Family};
                if(command!=0xA7)throw new Exception("Detection must be read-only");
                byte[] config=new byte[ShortConfig?25:26];config[15]=2;config[16]=Minor;return config;
            }
            public void Dispose(){}
        }
        static void Drivers()
        {
            Check(Device("winusb").Driver()==UsbDriver.WinUsb,"case insensitive WinUSB");
            Check(Device().Driver()==UsbDriver.Ch375,"CH375 3.6");
            Check(Device("ch375_a64","3.3.2022.08").Driver()==UsbDriver.Ch375,"CH375 3.3");
            foreach(string version in new[]{"","3.5","3.7.2027.1","3.6.2026.5","invalid"}) Reject(()=>Device("CH375_A64",version).Driver(),"unknown CH375 version");
            foreach(string driver in new[]{"","libusbK","CH375","CH375_M64","usbser"}) Reject(()=>Device(driver).Driver(),"unsupported driver/architecture");
            Reject(()=>UsbDevice.Select(new UsbDevice[0]),"missing device");
            var other=Device();other.Id=@"USB\VID_1A86&PID_8040\runtime";
            Reject(()=>UsbDevice.Select(new[]{other}),"runtime unsupported");
            Check(UsbDevice.Select(new[]{other,Device()}).Id.EndsWith("one"),"filter before selection");
            Reject(()=>UsbDevice.Select(new[]{Device(),Device("WinUSB","10.0","two")}),"mixed driver multiple boards");
            Reject(()=>UsbDevice.Select(new[]{Device(),Device("", "", "two")}),"missing driver still counts as board");
            Check(UsbDevice.Select(new[]{Device(),Device()})!=null,"deduplicate instance");
        }
        static void Sessions()
        {
            foreach(string service in new[]{"WinUSB","CH375_A64"}) {
                var env=new Environment{Devices=new[]{Device(service)}};var usb=new NativeTransport(env);
                Check(usb.Exchange(0xA7,new byte[]{31,0}).SequenceEqual(new byte[]{7,8}),"both transports exchange");
                Check(env.Opens==1&&env.Chosen==(service=="WinUSB"?UsbDriver.WinUsb:UsbDriver.Ch375),"one transport opened");
                usb.Dispose();usb.Dispose();Check(env.Lock.Closed==1,"lease closed exactly once");
                Check(service=="WinUSB"?env.Closes==1:env.Io.Closed==1,"handle closed once");
                Reject(()=>usb.Exchange(1,new byte[0]),"disposed session");
            }
            var failure=new Environment{FailOpen=true};Reject(()=>new NativeTransport(failure),"open failure");Check(failure.Lock.Closed==1&&failure.Opens==1,"no fallback on busy");
            var multiple=new Environment{Devices=new[]{Device(),Device("WinUSB","","two")}};
            Reject(()=>new NativeTransport(multiple),"ambiguity");Check(multiple.Opens==0&&multiple.Lock.Closed==1,"no open before unique selection");
            foreach(string reason in new[]{"timeout","USB disconnected","partial read"}) {
                var env=new Environment{Io=new FakeIo{FailRead=true,LastError=reason}};
                var usb=new NativeTransport(env);Reject(()=>usb.Exchange(0xA7,new byte[]{31,0}),reason);
                Check(env.Io.Closed==1&&env.Lock.Closed==1&&env.Opens==1,"fault closes handle/lease without fallback");
                Reject(()=>usb.Exchange(0xA7,new byte[0]),"faulted session cannot continue");usb.Dispose();Check(env.Io.Closed==1,"idempotent failure cleanup");
                // A new operation starts with a new environment/handle and read-only identification.
                var restart=new Environment();using(var next=new NativeTransport(restart)) Check(next.Exchange(0xA7,new byte[0]).Length==2,"restart new session");
            }
            var winFailure=new Environment{Devices=new[]{Device("WinUSB")},FailExchange=true};
            using(var usb=new NativeTransport(winFailure)) Reject(()=>usb.Exchange(0xA7,new byte[0]),"WinUSB failure");
            Check(winFailure.Opens==1&&winFailure.Closes==1&&winFailure.Lock.Closed==1,"WinUSB no fallback and cleanup");
            using(var held=new IspLease()) {
                bool rejected=false;var thread=new Thread(()=>{try{using(var other=new IspLease()){} }catch(IOException){rejected=true;}});
                thread.Start();thread.Join();Check(rejected,"shared cross-transport process lease");
            }
            using(var reacquired=new IspLease()) Check(true,"lease available after disposal");
        }
        static void DriverFailures()
        {
            foreach(bool headerOnly in new[]{false,true}) {
                var io=new FakeIo{HeaderOnlyWrite=headerOnly};
                using(var usb=new Ch375Transport(io))
                    Check(usb.Exchange(0xA7,new byte[]{31,0}).SequenceEqual(new byte[]{7,8}),"bulk OUT accepts header-only and header-plus-transferred byte counts");
                Check(io.Writes==1&&io.Reads==1&&io.Closed==1,"successful OUT reads its reply and closes once");
            }
            foreach(var io in new[]{new FakeIo{BadDescriptor=true},new FakeIo{RejectTimeout=true},new FakeIo{RejectExclusive=true}}) {
                Reject(()=>new Ch375Transport(io),"initialization failure");Check(io.Closed==1&&io.Writes==0,"no writes after failed initialization");
            }
            foreach(var io in new[]{new FakeIo{ShortHeader=true},new FakeIo{NegativeStatus=true},new FakeIo{BadLength=true},new FakeIo{Truncated=true},new FakeIo{PartialWrite=true},new FakeIo{OverreportedWrite=true},new FakeIo{BadCommand=true},new FakeIo{FailWrite=true},new FakeIo{FailRead=true}}) {
                var usb=new Ch375Transport(io);Reject(()=>usb.Exchange(0xA7,new byte[]{31,0}),"malformed/failed transfer");
                Check(io.Closed==1&&io.Writes==1,"transfer never retried");
                if(io.PartialWrite||io.OverreportedWrite||io.FailWrite)Check(io.Reads==0,"do not read after failed OUT");
                usb.Dispose();Check(io.Closed==1,"transport dispose once");
            }
        }
        static void Detection()
        {
            var rom=new IdentityRom();Check(IspProbe.Detect(rom)=="PKISP MODEL=CH573 ROM=2.90","CH573 detection");
            Check(rom.Commands.SequenceEqual(new byte[]{0xA1,0xA7}),"only read-only commands");
            rom=new IdentityRom{Chip=0x82,Family=0x16,Minor=4};Check(IspProbe.Detect(rom)=="PKISP MODEL=CH582 ROM=2.40","CH582 detection without reopen");
            foreach(var bad in new[]{new IdentityRom{Chip=0x59},new IdentityRom{Family=0},new IdentityRom{Minor=4},new IdentityRom{ShortConfig=true},new IdentityRom{ShortIdentity=true},new IdentityRom{Timeout=true}})
                Reject(()=>IspProbe.Detect(bad),"unsafe/failed identity");
        }
        static void DllIndependence()
        {
            // No vendor DLL lookup exists: missing, x86, stale and malicious DLLs cannot affect this transport.
            foreach(Type type in new[]{typeof(Ch375Io),typeof(UsbDevices),typeof(WinUsbTransport)})
                foreach(var method in type.GetMethods(BindingFlags.Static|BindingFlags.NonPublic)) {
                    var import=(DllImportAttribute)Attribute.GetCustomAttribute(method,typeof(DllImportAttribute));
                    if(import!=null)Check(new[]{"kernel32.dll","setupapi.dll","winusb.dll"}.Contains(import.Value),"only OS DLL imports");
                }
            Check(!typeof(Ch375Io).GetMethods(BindingFlags.Static|BindingFlags.NonPublic).Any(m=>m.Name.Contains("LoadLibrary")),"no optional DLL loader");
        }
        static void FlashOverCh375()
        {
            var rom=new MemoryRom();var io=new FakeIo{Rom=rom};
            using(var usb=new Ch375Transport(io)) {
                byte[] image=IspFlashProtocol.Pad(Enumerable.Range(0,256).Select(i=>(byte)i).ToArray());
                byte[] before=IspFlashProtocol.ReadDataFlash(usb);
                IspFlashProtocol.Write(usb,image,rom.Key,false);IspFlashProtocol.Verify(usb,image,rom.Key);IspFlashProtocol.VerifySecond(usb,image,rom.Key);
                IspFlashProtocol.CheckDataFlash(usb,before);
                Check(rom.Erases==1&&rom.VerifiedBytes==image.Length*2,"CH375 end-to-end simulated Flash and two full verifies");
                Check(rom.Data.SequenceEqual(before),"CH375 preserves DataFlash");
                rom.IgnoreWrites=true;IspFlashProtocol.Write(usb,image,rom.Key,false);
                Reject(()=>IspFlashProtocol.Verify(usb,image,rom.Key),"CH375 successful OUT without Flash change is not success");
                Check(rom.ResetCount==0,"no reset/success after verify failure");
            }
            Check(io.Closed==1,"CH375 full flow releases handle");
        }
        internal static int Main()
        {
            Drivers();Sessions();DriverFailures();Detection();DllIndependence();FlashOverCh375();
            Console.WriteLine("PASS: "+count+" USB driver selection, direct CH375 ABI, errors, lifetime, restart, DLL independence and read-only detection assertions. Simulated; no hardware accessed.");return 0;
        }
    }
}
