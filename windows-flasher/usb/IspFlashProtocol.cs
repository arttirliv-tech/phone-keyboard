// SPDX-License-Identifier: GPL-2.0-only
// WCH ISP protocol reference: ch32-rs/wchisp, commit f51b1ce729d1b3e85e3756ce41c1fb29f1a39dd8.
// This implementation is distributed under GPL-2.0 to preserve the reference's
// copyleft terms. It calls only our transport, never a proprietary vendor DLL.
using System;
using System.IO;
using System.Threading;

namespace PhoneKeyboard.Wch
{
    internal static class IspFlashProtocol
    {
        internal const int DataFlashSize=32768, MaximumImage=0x6FC00;
        internal static byte[] Pad(byte[] image)
        {
            if(image==null||image.Length<256||image.Length>MaximumImage) throw new IOException("Недопустимый размер образа.");
            int length=(image.Length+1023)&~1023;
            if(length>MaximumImage) throw new IOException("Образ пересекает границу приложения.");
            byte[] result=new byte[length];Buffer.BlockCopy(image,0,result,0,image.Length);return result;
        }
        static void Good(byte[] response,string operation)
        {
            if(response==null||response.Length!=2||response[0]!=0||response[1]!=0) throw new IOException("Ошибка ISP: "+operation);
        }
        internal static byte[] ReadDataFlash(ITransport usb)
        {
            byte[] data=new byte[DataFlashSize];
            for(int offset=0;offset<data.Length;) {
                int count=Math.Min(58,data.Length-offset);byte[] request=new byte[6];
                Buffer.BlockCopy(BitConverter.GetBytes(offset),0,request,0,4);request[4]=(byte)count;request[5]=(byte)(count>>8);
                byte[] reply=usb.Exchange(0xAB,request);
                if(reply==null||reply.Length!=count+2||reply[0]!=0||reply[1]!=0) throw new IOException("Неполная резервная копия DataFlash на "+offset);
                Buffer.BlockCopy(reply,2,data,offset,count);offset+=count;
            }
            return data;
        }
        internal static void Key(ITransport usb,byte[] key)
        {
            if(key==null||key.Length!=8) throw new IOException("Не подтверждён ключ ISP.");
            byte[] reply=usb.Exchange(0xA3,new byte[30]);int expected=0;foreach(byte b in key) expected+=b;
            if(reply==null||reply.Length<1||reply[0]!=(byte)expected) throw new IOException("Не совпадает контрольная сумма ключа ISP.");
        }
        internal static void Write(ITransport usb,byte[] image,byte[] key,bool allowTransientWriteStatus)
        {
            if(image==null||image.Length<256||image.Length>MaximumImage||image.Length%8!=0) throw new IOException("Неверная граница образа.");
            Key(usb,key);int sectors=Math.Max(8,(image.Length+1023)/1024);
            Good(usb.Exchange(0xA4,BitConverter.GetBytes(sectors)),"стирание приложения");
            Thread.Sleep(1000);Key(usb,key);
            for(int offset=0;offset<image.Length;offset+=56) {
                int count=Math.Min(56,image.Length-offset);byte[] command=new byte[5+count];
                Buffer.BlockCopy(BitConverter.GetBytes(offset),0,command,0,4);command[4]=(byte)(image.Length-offset);
                for(int i=0;i<count;i++)command[5+i]=(byte)(image[offset+i]^key[i%8]);
                byte[] reply=usb.Exchange(0xA5,command);
                if(reply==null||reply.Length!=2||reply[1]!=0|| (reply[0]!=0&&!(allowTransientWriteStatus&&(reply[0]==0xFE||reply[0]==0xF5)))) throw new IOException("Запись отклонена ROM на "+offset);
            }
            // Final zero-length data packet completes the ROM programming transaction.
            byte[] end=new byte[5];Buffer.BlockCopy(BitConverter.GetBytes(image.Length),0,end,0,4);
            byte[] final=usb.Exchange(0xA5,end);
            if(final==null||final.Length!=2||final[1]!=0||(final[0]!=0&&!(allowTransientWriteStatus&&(final[0]==0xFE||final[0]==0xF5)))) throw new IOException("Ошибка завершения записи.");
            Thread.Sleep(500);
        }
        internal static void Verify(ITransport usb,byte[] image,byte[] key)
        {
            if(image==null||image.Length<256||image.Length>MaximumImage||image.Length%8!=0) throw new IOException("Неверная граница проверки.");
            Key(usb,key);
            for(int offset=0;offset<image.Length;offset+=56) {
                int count=Math.Min(56,image.Length-offset);byte[] request=new byte[5+count];
                Buffer.BlockCopy(BitConverter.GetBytes(offset),0,request,0,4);
                for(int i=0;i<count;i++)request[5+i]=(byte)(image[offset+i]^key[i%8]);
                Good(usb.Exchange(0xA6,request),"первая сверка Flash на "+offset);
            }
        }
        internal static void VerifySecond(ITransport usb,byte[] image,byte[] key)
        {
            // A separate pass with different boundaries/order and packet construction.
            // This is not advertised as an independent second external implementation.
            if(image==null||image.Length<256||image.Length>MaximumImage||image.Length%8!=0) throw new IOException("Неверная граница второй проверки.");
            Key(usb,key);
            for(int end=image.Length;end>0;) {
                int count=Math.Min(48,end);int start=end-count;
                using(var buffer=new MemoryStream())
                using(var writer=new BinaryWriter(buffer)) {
                    writer.Write(start);writer.Write((byte)0);
                    for(int index=0;index<count;index++)writer.Write((byte)(image[start+index]^key[index&7]));
                    Good(usb.Exchange(0xA6,buffer.ToArray()),"вторая сверка Flash на "+start);
                }
                end=start;
            }
        }
        internal static void CheckDataFlash(ITransport usb,byte[] before)
        {
            byte[] after=ReadDataFlash(usb);
            if(before==null||before.Length!=DataFlashSize) throw new IOException("Нет полной резервной копии.");
            for(int i=0;i<after.Length;i++) if(after[i]!=before[i]) throw new IOException("Изменена DataFlash; резервная копия сохранена, успех не подтверждён.");
        }
        internal static void Reset(ITransport usb) { Good(usb.Exchange(0xA2,new byte[]{1}),"перезапуск"); }
    }
}
