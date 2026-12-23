// SPDX-License-Identifier: GPL-2.0-only
using System;
using System.IO;
using System.Linq;

namespace PhoneKeyboard.Wch
{
    internal sealed class MemoryRom : ITransport
    {
        internal readonly byte[] Code=new byte[0x70000], Data=new byte[32768];
        internal readonly byte[] Key={1,3,5,7,9,11,13,15};
        internal bool IgnoreWrites,RejectErase,ShortRead,RejectVerify,CorruptData;
        internal byte WriteStatus;
        internal int Erases,ResetCount,VerifiedBytes;
        internal MemoryRom() { for(int i=0;i<Data.Length;i++)Data[i]=(byte)(i*31+7); }
        public byte[] Exchange(byte command,byte[] body)
        {
            if(command==0xA3) return new byte[]{64};
            if(command==0xA4) { if(body.Length!=4||BitConverter.ToInt32(body,0)<8)throw new Exception("Bad erase bounds"); Erases++;if(RejectErase)return new byte[]{1,0};for(int i=0;i<Code.Length;i++)Code[i]=255;return new byte[2]; }
            if(command==0xA2) { if(body.Length!=1||body[0]!=1)throw new Exception("Bad reset");ResetCount++;return new byte[2]; }
            int at=BitConverter.ToInt32(body,0);
            if(command==0xAB) {
                if(body.Length!=6)throw new Exception("Bad read packet");int count=BitConverter.ToUInt16(body,4);
                if(count<1||count>58||at<0||at+count>Data.Length)throw new Exception("Read bounds");
                var result=new byte[count+2];Buffer.BlockCopy(Data,at,result,2,count);if(CorruptData)result[2]^=1;
                return ShortRead?new byte[count+1]:result;
            }
            if(command==0xA5||command==0xA6) {
                if(body.Length<5||body.Length>61||at%8!=0||at<0||at+body.Length-5>0x6FC00)throw new Exception("Transfer bounds");
                for(int i=5;i<body.Length;i++) {
                    byte value=(byte)(body[i]^Key[(i-5)%8]);
                    if(command==0xA5&&!IgnoreWrites)Code[at+i-5]=value;
                    if(command==0xA6&&(RejectVerify||Code[at+i-5]!=value))return new byte[]{0x0E,0};
                }
                if(command==0xA6){VerifiedBytes+=body.Length-5;return new byte[2];}
                return new byte[]{WriteStatus,0};
            }
            throw new Exception("Unexpected command "+command);
        }
        public void Dispose() { }
    }
    internal static class WinUsbProtocolTests
    {
        static int count;
        static void Check(bool value) { count++;if(!value)throw new Exception("Check "+count); }
        static void Reject(Action call) { count++;try { call(); }catch(IOException){return;}catch(ArgumentOutOfRangeException){return;}throw new Exception("Expected rejection "+count); }
        internal static int Main()
        {
            Check(NativeTransport.IsIspId(@"USB\VID_4348&PID_55E0\123"));
            Check(NativeTransport.IsIspId(@"usb\vid_1a86&pid_55e0\123"));
            Check(!NativeTransport.IsIspId(@"USB\VID_1A86&PID_8040&MI_02\123"));
            Check(!NativeTransport.IsIspId(@"USB\VID_239A&PID_8029\123"));
            Reject(()=>NativeTransport.SelectOnly(new string[0]));Reject(()=>NativeTransport.SelectOnly(new[]{"a","b"}));
            Check(NativeTransport.SelectOnly(new[]{"PATH","path"})=="PATH");
            var packet=NativeTransport.Packet(0xA7,new byte[]{31,0});Check(packet.SequenceEqual(new byte[]{0xA7,2,0,31,0}));
            Reject(()=>NativeTransport.Packet(0xA5,new byte[62]));Reject(()=>NativeTransport.Payload(0xA7,new byte[3],3));
            Reject(()=>NativeTransport.Payload(0xA7,new byte[]{0xA8,0,0,0},4));Reject(()=>NativeTransport.Payload(0xA7,new byte[]{0xA7,0,1,0},4));
            Check(NativeTransport.Payload(0xA7,new byte[]{0xA7,0,2,0,7,8},6).SequenceEqual(new byte[]{7,8}));
            Reject(()=>IspFlashProtocol.Pad(new byte[255]));Reject(()=>IspFlashProtocol.Pad(new byte[0x70000]));
            byte[] source=new byte[2360];for(int i=0;i<source.Length;i++)source[i]=(byte)(i*17+3);
            byte[] image=IspFlashProtocol.Pad(source);Check(image.Length==3072);Check(image.Take(source.Length).SequenceEqual(source));Check(image.Skip(source.Length).All(b=>b==0));
            var rom=new MemoryRom();byte[] before=IspFlashProtocol.ReadDataFlash(rom);Check(before.SequenceEqual(rom.Data));
            IspFlashProtocol.Write(rom,image,rom.Key,false);Check(rom.Erases==1);Check(rom.Code.Take(image.Length).SequenceEqual(image));Check(rom.Data.SequenceEqual(before));
            IspFlashProtocol.Verify(rom,image,rom.Key);Check(rom.VerifiedBytes==image.Length);rom.VerifiedBytes=0;
            IspFlashProtocol.VerifySecond(rom,image,rom.Key);Check(rom.VerifiedBytes==image.Length);
            IspFlashProtocol.CheckDataFlash(rom,before);IspFlashProtocol.Reset(rom);Check(rom.ResetCount==1);
            rom.Code[0]^=1;Reject(()=>IspFlashProtocol.Verify(rom,image,rom.Key));Reject(()=>IspFlashProtocol.VerifySecond(rom,image,rom.Key));
            rom=new MemoryRom{ShortRead=true};Reject(()=>IspFlashProtocol.ReadDataFlash(rom));Check(rom.Erases==0);
            rom=new MemoryRom{RejectErase=true};Reject(()=>IspFlashProtocol.Write(rom,image,rom.Key,false));Check(rom.ResetCount==0);
            rom=new MemoryRom{IgnoreWrites=true};IspFlashProtocol.Write(rom,image,rom.Key,false);Reject(()=>IspFlashProtocol.Verify(rom,image,rom.Key));Check(rom.ResetCount==0);
            rom=new MemoryRom{WriteStatus=0xFE};Reject(()=>IspFlashProtocol.Write(rom,image,rom.Key,false));
            rom=new MemoryRom{WriteStatus=0xFE};IspFlashProtocol.Write(rom,image,rom.Key,true);IspFlashProtocol.Verify(rom,image,rom.Key);Check(rom.Code.Take(image.Length).SequenceEqual(image));
            rom.RejectVerify=true;Reject(()=>IspFlashProtocol.VerifySecond(rom,image,rom.Key));
            rom=new MemoryRom{CorruptData=true};Reject(()=>IspFlashProtocol.CheckDataFlash(rom,before));Check(rom.ResetCount==0);
            Reject(()=>IspFlashProtocol.Write(rom,new byte[257],rom.Key,false));Reject(()=>IspFlashProtocol.VerifySecond(rom,new byte[257],rom.Key));
            Console.WriteLine("PASS: "+count+" WinUSB framing, device filtering, image, DataFlash and false-success checks. No hardware accessed.");return 0;
        }
    }
}
