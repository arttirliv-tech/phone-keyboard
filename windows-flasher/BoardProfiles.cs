using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;

namespace PhoneKeyboardFlasher
{
    internal enum BoardModel { Unknown, Nrf52840, Ch582f, Ch573f }

    internal static class BoardProfiles
    {
        internal static bool IsWch(BoardModel model) { return model==BoardModel.Ch582f || model==BoardModel.Ch573f; }
        internal static string Name(BoardModel model)
        {
            return model == BoardModel.Nrf52840 ? "nRF52840 / nice!nano" : model == BoardModel.Ch573f ? "CH573F" : model == BoardModel.Ch582f ? "CH582F" : "Автоопределение";
        }
        internal static BoardModel FromUsb(string id, string product)
        {
            id = (id ?? "").ToUpperInvariant();
            if (id.StartsWith(@"USB\VID_239A&PID_8029")) return BoardModel.Nrf52840;
            if (id.StartsWith(@"USB\VID_1A86&PID_8040&MI_02\") && product == "PhoneKeyboard CH573F") return BoardModel.Ch573f;
            if (id.StartsWith(@"USB\VID_1A86&PID_8040&MI_02\") && product == "PhoneKeyboard CH582F") return BoardModel.Ch582f;
            return BoardModel.Unknown;
        }
        internal static BoardModel FromStatus(string status)
        {
            if (!BoardIdentity.IsPhoneKeyboard(status)) return BoardModel.Unknown;
            if (status.Contains("platform=ch573f;")) return BoardModel.Ch573f;
            if (status.Contains("platform=ch582f;")) return BoardModel.Ch582f;
            if (!status.Contains("platform=")) return BoardModel.Nrf52840;
            return BoardModel.Unknown;
        }
        internal static BoardModel Resolve(BoardModel choice, BoardTarget target)
        {
            var detected = target == null ? BoardModel.Unknown : target.IsDrive ? BoardModel.Nrf52840 : target.Model;
            if (choice != BoardModel.Unknown && detected != BoardModel.Unknown && choice != detected)
                throw new IOException("Выбранная плата — " + Name(detected) + ", а модель прошивки — " + Name(choice) + ". Исправьте выбор.");
            if (choice != BoardModel.Unknown) return choice;
            if (detected == BoardModel.Unknown) throw new IOException("Тип платы не определён. Выберите модель вручную или нажмите «Проверить».");
            return detected;
        }
        internal static BoardTarget AutoSelect(IEnumerable<BoardTarget> targets)
        {
            var known = targets.Where(t => t.Model != BoardModel.Unknown || t.IsDrive).ToList();
            return known.Count == 1 ? known[0] : null;
        }
        internal static string BootHint(BoardModel model)
        {
            const string nrf = "nRF52840 / nice!nano: выберите COM-порт — программа переведёт плату в UF2. Для новой или неотвечающей платы дважды быстро замкните только RST и GND (замкнуть → отпустить → замкнуть → отпустить). Появится диск NICENANO.";
            const string wch = "CH582F: отключите USB, зажмите BOOT/B22 и подключите USB. Удерживайте до появления WCH USB ISP, затем отпустите. COM-порта в загрузчике нет; WinUSB или WCH/CH375 выбирается автоматически, драйвер менять не нужно. Можно заранее нажать «Прошить плату» — ожидание до 3 минут.";
            return model == BoardModel.Nrf52840 ? nrf : IsWch(model) ? wch.Replace("CH582F", Name(model)) : nrf + "\r\n\r\n" + wch.Replace("CH582F", "CH582F / CH573F");
        }
    }
}
