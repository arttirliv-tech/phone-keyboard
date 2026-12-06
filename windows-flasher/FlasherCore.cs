using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Text.RegularExpressions;
using System.Threading.Tasks;

namespace PhoneKeyboardFlasher
{
    internal sealed class FirmwareImage
    {
        internal readonly byte[] Bytes;
        internal readonly string Version;
        internal readonly int Protocol;
        internal readonly string Hash;

        internal FirmwareImage(byte[] bytes, string version, int protocol, string expectedHash)
        {
            Validate(bytes);
            using (var sha = SHA256.Create())
                Hash = BitConverter.ToString(sha.ComputeHash(bytes)).Replace("-", "");
            if (!String.Equals(Hash, expectedHash, StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("Контрольная сумма встроенной прошивки не совпадает.");
            Bytes = (byte[])bytes.Clone();
            Version = version;
            Protocol = protocol;
        }

        internal static void Validate(byte[] bytes)
        {
            if (bytes == null || bytes.Length == 0 || bytes.Length % 512 != 0 || bytes.Length > 2 * 1024 * 1024)
                throw new InvalidDataException("Неверный размер UF2.");
            int count = bytes.Length / 512;
            var numbers = new HashSet<uint>();
            var addresses = new HashSet<uint>();
            bool hasVector = false;
            for (int offset = 0; offset < bytes.Length; offset += 512)
            {
                uint flags = BitConverter.ToUInt32(bytes, offset + 8);
                uint address = BitConverter.ToUInt32(bytes, offset + 12);
                uint size = BitConverter.ToUInt32(bytes, offset + 16);
                uint number = BitConverter.ToUInt32(bytes, offset + 20);
                if (BitConverter.ToUInt32(bytes, offset) != 0x0A324655 ||
                    BitConverter.ToUInt32(bytes, offset + 4) != 0x9E5D5157 ||
                    BitConverter.ToUInt32(bytes, offset + 508) != 0x0AB16F30 ||
                    flags != 0x2000 || BitConverter.ToUInt32(bytes, offset + 28) != 0xADA52840 ||
                    size != 256 || address % 256 != 0 || address < 0x26000 || address > 0xED000 - size ||
                    BitConverter.ToUInt32(bytes, offset + 24) != count || number >= count ||
                    !numbers.Add(number) || !addresses.Add(address))
                    throw new InvalidDataException("UF2 повреждён или выходит за область приложения nRF52840/S140.");
                hasVector |= address == 0x26000;
            }
            if (!hasVector) throw new InvalidDataException("В UF2 отсутствует начало приложения 0x26000.");
        }
    }

    internal sealed class BoardTarget
    {
        internal string Id;
        internal string Label;
        internal bool IsDrive;
        internal bool IsIsp;
        internal BoardModel Model;
        public override string ToString() { return Label; }
    }

    internal static class BoardIdentity
    {
        internal static bool IsCompatible(string info)
        {
            return info != null && info.Length <= 4096 &&
                Regex.IsMatch(info, @"(?m)^Board-ID:\s*nRF52840-nicenano\s*\r?$") &&
                Regex.IsMatch(info, @"(?m)^SoftDevice:\s*S140 version 6\.1\.1\s*\r?$");
        }

        internal static bool IsPhoneKeyboard(string status)
        {
            return status != null && status.Length <= 4096 && Regex.IsMatch(status, @"^PhoneKeyboard \d+\.\d+(?:\.\d+)?(?:-[A-Za-z0-9.]+)?; protocol=\d+;");
        }

        internal static bool IsExpected(string status, FirmwareImage image)
        {
            if (BoardProfiles.FromStatus(status) != BoardModel.Nrf52840 || !status.StartsWith("PhoneKeyboard " + image.Version + "; protocol=" + image.Protocol + ";", StringComparison.Ordinal))
                return false;
            return new[] { "parserTest", "securityTest", "planTest", "USB" }.All(
                key => Regex.IsMatch(status, @"(?:^|;\s*)" + key + @"=1(?:;|$)"));
        }
    }

    internal interface IBoardTransport
    {
        Task<List<BoardTarget>> GetTargets();
        Task<string> ReadStatus(string port);
        Task EnterBootloader(string port);
        Task WriteFirmware(string drive, byte[] bytes, Action<int> progress);
        Task Delay(int milliseconds);
    }

    internal sealed class FlashResult
    {
        internal bool Verified;
        internal string Status;
    }

    internal sealed class FlashService
    {
        private readonly IBoardTransport transport;
        internal FlashService(IBoardTransport transport) { this.transport = transport; }

        internal async Task<FlashResult> Flash(BoardTarget target, FirmwareImage image, Action<string, int> report)
        {
            if (target.IsIsp || target.Model == BoardModel.Ch582f)
                throw new IOException("CH582F требует прошивку BIN через WCH ISP; запись UF2 запрещена.");
            // Snapshot before reset: never use another board already in UF2 mode.
            var before = await transport.GetTargets();
            string drive = target.IsDrive ? target.Id : null;
            if (drive == null)
            {
                report("Проверка платы на " + target.Id + "…", 5);
                string status = await transport.ReadStatus(target.Id);
                if (BoardProfiles.FromStatus(status) != BoardModel.Nrf52840)
                    throw new IOException("Порт не ответил как PhoneKeyboard. Проверьте выбор порта. Для восстановления используйте RST–GND.");
                report("Переход в загрузчик UF2…", 12);
                await transport.EnterBootloader(target.Id);
                var waitForDrive = Stopwatch.StartNew();
                for (int attempt = 0; attempt < 60 && waitForDrive.ElapsedMilliseconds < 30000; attempt++)
                {
                    await transport.Delay(500);
                    var current = await transport.GetTargets();
                    var candidates = current.Where(t => t.IsDrive && !before.Any(b => b.IsDrive && b.Id == t.Id)).ToList();
                    if (candidates.Count > 1)
                        throw new IOException("Появилось несколько плат в UF2. Подключите только нужную плату и повторите.");
                    if (candidates.Count == 1) { drive = candidates[0].Id; break; }
                }
                if (drive == null)
                    throw new IOException("Диск загрузчика не появился за 30 секунд. Дважды быстро замкните RST и GND, нажмите «Обновить» и выберите диск UF2.");
            }
            // Recheck identity immediately before the only filesystem write.
            var ready = await transport.GetTargets();
            if (!ready.Any(t => t.IsDrive && t.Id == drive))
                throw new IOException("Совместимый диск UF2 больше недоступен. Нажмите «Обновить».");
            report("Запись прошивки. Не отключайте USB…", 20);
            await transport.WriteFirmware(drive, image.Bytes, p => report("Запись прошивки. Не отключайте USB…", 20 + p * 60 / 100));
            report("Запись завершена. Ожидание перезагрузки и проверка…", 85);
            string lastStatus = null;
            var waitForFirmware = Stopwatch.StartNew();
            for (int attempt = 0; attempt < 30 && waitForFirmware.ElapsedMilliseconds < 20000; attempt++)
            {
                await transport.Delay(500);
                var current = await transport.GetTargets();
                var ports = current.Where(t => !t.IsDrive &&
                    ((!target.IsDrive && t.Id == target.Id) || !before.Any(b => !b.IsDrive && b.Id == t.Id))).ToList();
                // Do not send commands to an unrelated newly connected serial device.
                ports = ports.Where(t => t.Label.IndexOf("PhoneKeyboard", StringComparison.OrdinalIgnoreCase) >= 0 || t.Id == target.Id).ToList();
                if (ports.Count != 1) continue;
                try
                {
                    lastStatus = await transport.ReadStatus(ports[0].Id);
                    if (BoardIdentity.IsExpected(lastStatus, image))
                    {
                        report("Готово: прошивка " + image.Version + " запущена, самопроверки пройдены.", 100);
                        return new FlashResult { Verified = true, Status = lastStatus };
                    }
                }
                catch (IOException) { }
                catch (UnauthorizedAccessException) { }
                catch (TimeoutException) { }
            }
            report("Файл записан; запуск прошивки подтвердить не удалось.", 100);
            return new FlashResult { Verified = false, Status = lastStatus };
        }
    }
}
