using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;

namespace PhoneKeyboardFlasher
{
    internal static class BootWaitService
    {
        internal static async Task<BoardTarget> Wait(IBoardTransport transport,BoardModel model,CancellationToken cancel)
        {
            var clock=Stopwatch.StartNew();
            while(clock.ElapsedMilliseconds<180000)
            {
                cancel.ThrowIfCancellationRequested();
                var found=await transport.GetTargets();
                // Cancel may arrive while a read-only USB probe is in progress.
                cancel.ThrowIfCancellationRequested();
                var candidates=found.Where(t=>BoardProfiles.IsWch(model)?t.IsIsp:t.IsDrive).ToList();
                if(candidates.Count>1) throw new IOException("Обнаружено несколько загрузчиков. Оставьте подключённой одну нужную плату.");
                if(candidates.Count==1)
                {
                    if(BoardProfiles.IsWch(model) && candidates[0].Model!=model)
                        throw new IOException("WCH ISP найден, но выбранная модель не подтверждена. Закройте другие ISP-программы и проверьте драйвер WinUSB или WCH/CH375. Диагностика: "+candidates[0].Label);
                    return candidates[0];
                }
                await Task.Delay(750,cancel);
            }
            throw new TimeoutException("Загрузчик не появился за 3 минуты. Повторите вход по подсказке выбранной модели.");
        }
    }
}
