// SPDX-License-Identifier: MIT
using System;
using System.IO;
using System.Text;

namespace PhoneKeyboard.Wch
{
    internal static class IspProbe
    {
        // Read-only detection for the UI: one session for both models, no reopen on an I/O error.
        internal static string Detect(ITransport usb)
        {
            byte[] request=new byte[18];request[0]=0x52;request[1]=0x11;
            Encoding.ASCII.GetBytes("MCU ISP & WCH.CN").CopyTo(request,2);
            byte[] identity=usb.Exchange(0xA1,request);
            if(identity==null||identity.Length!=2) throw new IOException("Неполный ответ идентификации USB ISP; запись запрещена.");
            string model,rom;byte minor;
            if(identity[0]==0x73&&identity[1]==0x13) { model="CH573";rom="2.90";minor=9; }
            else if(identity[0]==0x82&&identity[1]==0x16) { model="CH582";rom="2.40";minor=4; }
            else throw new IOException("Неподдерживаемый чип USB ISP; запись запрещена.");
            byte[] config=usb.Exchange(0xA7,new byte[]{31,0});
            if(config==null||config.Length<26||config[14]!=0||config[15]!=2||config[16]!=minor||config[17]!=0)
                throw new IOException("Неподдерживаемая или неподтверждённая ROM "+model+" (ожидается "+rom+"); запись запрещена.");
            return "PKISP MODEL="+model+" ROM="+rom;
        }
    }
}
