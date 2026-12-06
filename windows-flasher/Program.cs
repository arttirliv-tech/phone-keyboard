using System;
using System.Collections.Generic;
using System.Drawing;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

[assembly: AssemblyTitle("PhoneKeyboard Flasher")]
[assembly: AssemblyDescription("Прошивка nRF52840 / nice!nano и WCH CH582F")]
[assembly: AssemblyVersion("1.4.1.0")]

namespace PhoneKeyboardFlasher
{
    internal static class Program
    {
        [STAThread] private static void Main(string[] args)
        {
            Application.EnableVisualStyles(); Application.SetCompatibleTextRenderingDefault(false);
            try { var image=LoadImage(); Ch582Runner.ValidateResources(); Ch573Runner.ValidateResources(); Application.Run(new FlasherForm(image)); }
            catch(Exception error) { MessageBox.Show(error.Message,"PhoneKeyboard Flasher",MessageBoxButtons.OK,MessageBoxIcon.Error); }
        }
        internal static FirmwareImage LoadImage()
        {
            return new FirmwareImage(Ch582Runner.Resource("PhoneKeyboard.uf2"),EmbeddedFirmware.Version,EmbeddedFirmware.Protocol,EmbeddedFirmware.Sha256);
        }
    }

    internal sealed class FlasherForm:Form
    {
        private readonly FirmwareImage image;
        private readonly WindowsBoardTransport transport=new WindowsBoardTransport();
        private readonly ComboBox models=new ComboBox(),targets=new ComboBox();
        private readonly Button refresh=new Button(),check=new Button(),flash=new Button(),export=new Button(),cancel=new Button();
        private readonly Button driver=new Button();
        private readonly ProgressBar progress=new ProgressBar();
        private readonly Label state=new Label(),hint=new Label();
        private readonly TextBox log=new TextBox();
        private readonly System.Windows.Forms.Timer discovery=new System.Windows.Forms.Timer();
        private List<BoardTarget> available=new List<BoardTarget>();
        private bool busy,refreshing,explicitTarget;
        private CancellationTokenSource waiting;
        private BoardModel Choice { get { return (BoardModel)Math.Max(0,models.SelectedIndex); } }
        private BoardTarget Target { get { return targets.SelectedItem as BoardTarget; } }
        internal FlasherForm(FirmwareImage image):this(image,true) { }
        internal FlasherForm(FirmwareImage image,bool discover)
        {
            this.image=image; Text="PhoneKeyboard · Прошивка плат · 1.4.1";
            using(var iconStream=Assembly.GetExecutingAssembly().GetManifestResourceStream("PhoneKeyboard.ico"))
            using(var appIcon=new Icon(iconStream)) Icon=(Icon)appIcon.Clone();
            ClientSize=new Size(760,720); MinimumSize=new Size(700,650);
            Font=new Font("Segoe UI",10); BackColor=Color.FromArgb(250,248,238); ForeColor=Color.FromArgb(35,36,33);
            AutoScaleMode=AutoScaleMode.Dpi; StartPosition=FormStartPosition.CenterScreen;
            var layout=new TableLayoutPanel { Dock=DockStyle.Fill,Padding=new Padding(24),ColumnCount=1,RowCount=10 };
            foreach(int height in new[]{42,30,42,24,42,116,48,45,24}) layout.RowStyles.Add(new RowStyle(SizeType.Absolute,height));
            layout.RowStyles.Add(new RowStyle(SizeType.Percent,100)); Controls.Add(layout);
            layout.Controls.Add(new Label { Text="PhoneKeyboard",Font=new Font("Segoe UI",21,FontStyle.Bold),AutoSize=true },0,0);
            layout.Controls.Add(new Label { Text="nRF52840 · CH582F · CH573F — прошивки встроены в EXE",Dock=DockStyle.Fill },0,1);
            var modelRow=new TableLayoutPanel { Dock=DockStyle.Fill,ColumnCount=2,Margin=Padding.Empty };
            modelRow.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute,82)); modelRow.ColumnStyles.Add(new ColumnStyle(SizeType.Percent,100));
            modelRow.Controls.Add(new Label { Text="Модель",AutoSize=true,Padding=new Padding(0,5,0,0) },0,0);
            models.DropDownStyle=ComboBoxStyle.DropDownList; models.Dock=DockStyle.Fill; models.AccessibleName="Модель платы";
            models.Items.AddRange(new object[]{"Автоопределение","nRF52840 / nice!nano","CH582F (WCH)","CH573F (WCH)"}); models.SelectedIndex=0;
            models.SelectedIndexChanged+=delegate { explicitTarget=false; PopulateTargets(); };
            modelRow.Controls.Add(models,1,0); layout.Controls.Add(modelRow,0,2);
            layout.Controls.Add(new Label { Text="Подключённая плата или загрузчик",AutoSize=true },0,3);
            var deviceRow=new TableLayoutPanel { ColumnCount=3,Dock=DockStyle.Fill,Margin=Padding.Empty };
            deviceRow.ColumnStyles.Add(new ColumnStyle(SizeType.Percent,100)); deviceRow.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute,116)); deviceRow.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute,142));
            targets.DropDownStyle=ComboBoxStyle.DropDownList; targets.Dock=DockStyle.Fill; targets.Margin=new Padding(0,2,8,0); targets.AccessibleName="Плата или COM-порт";
            targets.SelectedIndexChanged+=delegate { UpdateButtons(); };
            targets.SelectionChangeCommitted+=delegate { explicitTarget=true; };
            deviceRow.Controls.Add(targets,0,0); StyleButton(refresh,"Обновить",false); deviceRow.Controls.Add(refresh,1,0); StyleButton(driver,"Драйверы",false); driver.Width=134; driver.AccessibleName="Открыть инструкцию по драйверам"; deviceRow.Controls.Add(driver,2,0); layout.Controls.Add(deviceRow,0,4);
            hint.Dock=DockStyle.Fill; hint.BackColor=Color.FromArgb(255,241,187); hint.Padding=new Padding(8); hint.Font=new Font("Segoe UI",9); hint.AccessibleName="Как войти в загрузчик"; layout.Controls.Add(hint,0,5);
            var actions=new FlowLayoutPanel { Dock=DockStyle.Fill,Margin=new Padding(0,6,0,0),WrapContents=false };
            StyleButton(flash,"Прошить плату",true); flash.Width=174;
            StyleButton(check,"Проверить",false); check.Width=120;
            StyleButton(export,"Сохранить прошивку…",false); export.Width=194;
            StyleButton(cancel,"Отменить",false); cancel.Width=110;
            actions.Controls.AddRange(new Control[]{flash,check,export,cancel}); layout.Controls.Add(actions,0,6);
            state.Dock=DockStyle.Fill; state.Font=new Font(Font,FontStyle.Bold); state.AccessibleName="Состояние прошивки"; state.Text="Подключите плату. Тип определяется автоматически."; layout.Controls.Add(state,0,7);
            progress.Dock=DockStyle.Fill; progress.Margin=new Padding(0,0,0,7); layout.Controls.Add(progress,0,8);
            log.Multiline=true; log.ReadOnly=true; log.ScrollBars=ScrollBars.Vertical; log.Dock=DockStyle.Fill; log.BackColor=Color.White; log.Font=new Font("Consolas",9); log.AccessibleName="Журнал прошивки"; layout.Controls.Add(log,0,9);
            driver.Click+=delegate { try { Process.Start(new ProcessStartInfo("https://github.com/arttirliv-tech/phone-keyboard/blob/main/docs/windows-usb-drivers.md") { UseShellExecute=true }); } catch(Exception error) { MessageBox.Show(error.Message,"Инструкция по драйверам"); } };
            refresh.Click+=async delegate { await RefreshTargets(false); };
            check.Click+=async delegate { await CheckBoard(); };
            flash.Click+=async delegate { await FlashBoard(); };
            export.Click+=delegate { ExportImage(); };
            cancel.Click+=delegate { if(waiting!=null) waiting.Cancel(); };
            discovery.Interval=2000; discovery.Tick+=async delegate { await RefreshTargets(true); };
            Shown+=delegate {
                var area=Screen.FromControl(this).WorkingArea;
                if(Height>area.Height) Height=area.Height;
                if(Width>area.Width) Width=area.Width;
            };
            if(discover) Shown+=async delegate { Append("Прошивальщик 1.4.1: nRF52840, CH582F и CH573F. Прошивки встроены. Драйверы пользователь устанавливает отдельно; кнопка «Драйверы» открывает инструкцию."); await RefreshTargets(false); discovery.Start(); };
            FormClosing+=delegate(object sender,FormClosingEventArgs e) { if(busy) { e.Cancel=true; state.Text=waiting!=null?"Нажмите «Отменить», чтобы закончить ожидание загрузчика.":"Дождитесь завершения записи."; } };
            FormClosed+=delegate { discovery.Dispose(); };
            UpdateButtons();
        }
        private static void StyleButton(Button button,string text,bool primary)
        {
            button.Text=text; button.Height=36; button.Margin=new Padding(0,0,8,0);
            button.BackColor=primary?Color.FromArgb(255,212,70):Color.White; button.FlatStyle=FlatStyle.Flat;
            button.FlatAppearance.BorderColor=Color.FromArgb(70,70,60); button.Cursor=Cursors.Hand; button.UseVisualStyleBackColor=false;
        }
        private BoardModel DisplayModel()
        {
            return Choice!=BoardModel.Unknown?Choice:Target==null?BoardModel.Unknown:Target.IsDrive?BoardModel.Nrf52840:Target.Model;
        }
        private void UpdateButtons()
        {
            var target=Target; models.Enabled=targets.Enabled=!busy&&!refreshing; refresh.Enabled=!busy&&!refreshing;
            cancel.Enabled=busy&&waiting!=null;
            driver.Enabled=!busy&&!refreshing&&(DisplayModel()==BoardModel.Unknown||BoardProfiles.IsWch(DisplayModel()));
            bool mismatch=target!=null && target.Model!=BoardModel.Unknown && Choice!=BoardModel.Unknown && target.Model!=Choice;
            flash.Enabled=!busy&&!refreshing&&!mismatch&&(target!=null || Choice!=BoardModel.Unknown);
            if(Choice==BoardModel.Unknown && target!=null && target.Model==BoardModel.Unknown && !target.IsDrive) flash.Enabled=false;
            check.Enabled=!busy&&!refreshing&&target!=null&&!target.IsDrive;
            export.Enabled=!busy&&!refreshing&&DisplayModel()!=BoardModel.Unknown;
            hint.Text=BoardProfiles.BootHint(mismatch?target.Model:DisplayModel());
            if(mismatch&&!busy) state.Text="Определена "+BoardProfiles.Name(target.Model)+". Исправьте выбранную модель прошивки.";
        }
        private void Append(string text)
        {
            if(IsDisposed) return;
            if(InvokeRequired) { BeginInvoke(new Action(()=>Append(text))); return; }
            log.AppendText(DateTime.Now.ToString("HH:mm:ss")+"  "+text+Environment.NewLine);
        }
        private void Report(string text,int value)
        {
            if(IsDisposed) return;
            if(InvokeRequired) { BeginInvoke(new Action(()=>Report(text,value))); return; }
            if(state.Text!=text) Append(text);
            state.Text=text.Length>140?"Операция выполняется. Подробности — в журнале.":text;
            if(waiting==null) { progress.Style=ProgressBarStyle.Continuous; progress.Value=Math.Max(progress.Value,Math.Min(100,value)); }
        }
        private void PopulateTargets()
        {
            var previous=Target;
            var found=available.Where(t=>Choice==BoardModel.Unknown || t.Model==Choice || t.Model==BoardModel.Unknown).ToList();
            targets.Items.Clear(); targets.Items.AddRange(found.Cast<object>().ToArray());
            var selected=explicitTarget&&previous!=null?found.FirstOrDefault(t=>t.Id==previous.Id):null;
            if(selected==null) selected=BoardProfiles.AutoSelect(found);
            if(selected!=null) targets.SelectedItem=selected;
            UpdateButtons();
        }
        private async Task RefreshTargets(bool quiet)
        {
            if(busy||refreshing || (quiet&&(models.DroppedDown||targets.DroppedDown))) return; refreshing=true; UpdateButtons();
            try
            {
                string previousId=Target==null?null:Target.Id;
                available=await transport.GetTargets(); if(IsDisposed) return; PopulateTargets();
                if(!quiet || previousId!=(Target==null?null:Target.Id)) state.Text=Target!=null?"Определена плата: "+BoardProfiles.Name(DisplayModel())+". Выберите действие.":
                    available.Any(t=>t.Model!=BoardModel.Unknown)?"Подключено несколько плат. Выберите нужную в списке.":"Плата не определена. Выберите модель и следуйте подсказке входа в загрузчик.";
            }
            catch(Exception error) { if(!quiet) ShowError(error); }
            finally { refreshing=false; UpdateButtons(); }
        }
        private async Task CheckBoard()
        {
            var target=Target; if(busy||refreshing||target==null||target.IsDrive) return;
            busy=true; progress.Value=0; UpdateButtons();
            try
            {
                if(target.IsIsp) { target.Model=await Task.Run(()=>WindowsBoardTransport.ProbeWch()); Report(BoardProfiles.Name(target.Model)+": загрузчик готов к записи.",0); }
                else
                {
                    string response=await transport.ReadStatus(target.Id); Append(response);
                    var model=BoardProfiles.FromStatus(response); if(model==BoardModel.Unknown) throw new IOException("Ответ платы не распознан.");
                    target.Model=model;
                    bool expected=model==BoardModel.Ch573f?Ch573Runner.IsExpected(response):model==BoardModel.Ch582f?Ch582Runner.IsExpected(response):BoardIdentity.IsExpected(response,image);
                    Report(expected?BoardProfiles.Name(model)+": встроенная версия работает, самопроверки пройдены.":BoardProfiles.Name(model)+": плата отвечает; версия и проверки — в журнале.",0);
                }
            }
            catch(Exception error) { ShowError(error); }
            finally { busy=false; UpdateButtons(); }
        }
        private async Task<BoardTarget> WaitForBoot(BoardModel model)
        {
            waiting=new CancellationTokenSource(); progress.Style=ProgressBarStyle.Marquee; UpdateButtons();
            try
            {
                Report(BoardProfiles.IsWch(model)?"Ожидаю "+BoardProfiles.Name(model)+": подключите USB с BOOT/B22; после обнаружения отпустите кнопку…":"Ожидаю UF2: дважды быстро замкните RST и GND…",0);
                return await BootWaitService.Wait(transport,model,waiting.Token);
            }
            finally { waiting.Dispose(); waiting=null; progress.Style=ProgressBarStyle.Continuous; UpdateButtons(); }
        }
        private async Task FlashBoard()
        {
            if(busy||refreshing) return;
            var target=Target; var choice=Choice;
            busy=true; progress.Value=0; UpdateButtons();
            try
            {
                var model=BoardProfiles.Resolve(choice,target);
                Append("Выбрана прошивка: "+BoardProfiles.Name(model));
                if(BoardProfiles.IsWch(model))
                {
                    if(target!=null && !target.IsIsp)
                    {
                        string status=await transport.ReadStatus(target.Id);
                        if(BoardProfiles.FromStatus(status)!=model) throw new IOException("COM-порт не подтвердил выбранную модель. Выберите правильную плату.");
                        Append(status);
                    }
                    if(target==null||!target.IsIsp) target=await WaitForBoot(model);
                    await Task.Run(()=>{ if(model==BoardModel.Ch573f) Ch573Runner.Flash(Report); else Ch582Runner.Flash(Report); });
                }
                else
                {
                    if(target==null) target=await WaitForBoot(model);
                    var result=await new FlashService(transport).Flash(target,image,Report);
                    if(result.Status!=null) Append(result.Status);
                    if(!result.Verified) Append("Запуск не подтверждён. Переподключите USB и нажмите «Проверить» для COM-порта этой платы.");
                }
            }
            catch(OperationCanceledException) { Report("Ожидание отменено. Запись не начиналась.",0); }
            catch(Exception error) { ShowError(error); }
            finally { busy=false; UpdateButtons(); }
        }
        private void ExportImage()
        {
            var model=DisplayModel(); if(model==BoardModel.Unknown) return;
            bool wch=BoardProfiles.IsWch(model);
            using(var dialog=new SaveFileDialog { Filter=wch?"Прошивка "+BoardProfiles.Name(model)+" BIN (*.bin)|*.bin":"Прошивка nRF52840 UF2 (*.uf2)|*.uf2",FileName=wch?"PhoneKeyboard-"+BoardProfiles.Name(model)+".bin":"PhoneKeyboard-fw"+image.Version+".uf2" })
            {
                if(dialog.ShowDialog(this)!=DialogResult.OK) return;
                try { File.WriteAllBytes(dialog.FileName,model==BoardModel.Ch573f?Ch573Runner.Firmware():wch?Ch582Runner.Firmware():image.Bytes); Append("Прошивка сохранена: "+dialog.FileName); }
                catch(Exception error) { ShowError(error); }
            }
        }
        private void ShowError(Exception error)
        {
            if(IsDisposed) return;
            progress.Style=ProgressBarStyle.Continuous; state.Text="Операция не завершена. Подробности — в журнале.";
            Append("Ошибка: "+error.Message); Append(BoardProfiles.BootHint(DisplayModel()));
        }
    }
}
