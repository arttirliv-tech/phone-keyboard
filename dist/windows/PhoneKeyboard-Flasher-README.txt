# PhoneKeyboard Flasher 1.4.1

На Windows запустите `PhoneKeyboard-Flasher.exe`.
Встроенные прошивки: nRF52840 0.6, CH582F 0.5.0-ch582f.2, CH573F 0.5.0-ch573f.1.

## Требования

Windows 10 1607+ или Windows 11, x64 Intel/AMD, .NET Framework 4.x.
Используйте USB-кабель с передачей данных и подключайте одну плату за раз.
Для nRF52840 нужны загрузчик nice!nano UF2 и SoftDevice S140 6.1.1.
Пустой чип подготовьте SWD-программатором.

## Драйвер CH582F / CH573F

Загрузите и установите драйвер отдельно. Если WinUSB или поддерживаемый
WCH CH375 уже установлен, менять его не нужно.

- Вариант 1: WinUSB через [официальный Zadig](https://zadig.akeo.ie/).
- Вариант 2: [официальный драйвер WCH CH372DRV](https://www.wch-ic.com/downloads/CH372DRV_ZIP.html)
  для Windows x64; x86 и ARM64 не заявлены.

Поддерживаются WinUSB и WCH CH375_A64 3.3.2022.08 / 3.6.2026.04.
[Пошаговая установка драйвера](https://github.com/arttirliv-tech/phone-keyboard#драйвер-ch582f--ch573f).

## Прошивка

1. Выберите точную модель платы.
2. nRF52840: дважды быстро замкните только RST–GND, отпуская между замыканиями,
   или дважды нажмите Reset. Выберите появившийся диск NICENANO.
   Для работающей PhoneKeyboard можно выбрать COM-порт: программа переведёт её в UF2.
3. CH582F / CH573F: зажмите BOOT, подключите плату к компьютеру по USB,
   затем отпустите BOOT. Альтернатива на подключённой плате: удерживайте BOOT,
   нажмите и отпустите RESET, затем отпустите BOOT.
   Нажмите «Обновить», выберите USB Module и нажмите «Проверить».
4. Нажмите «Прошить плату» и дождитесь подтверждения завершения и запуска.
   Не отключайте USB во время записи. Файл прошивки выбирать не нужно.
5. При ошибке сохраните журнал, повторите вход в загрузчик и запустите запись.

[Привязка телефона и отвязка](https://github.com/arttirliv-tech/phone-keyboard#привязка-телефона).
[Скриншоты USB Module](https://github.com/arttirliv-tech/phone-keyboard#драйвер-ch582f--ch573f).

## Консольные помощники

Сборка: `scripts/build-ch573f-flasher.ps1` и `scripts/build-ch582f-flasher.ps1`.
Помощники встраиваются в основной EXE и используют транспорты WinUSB / CH375.
`Ch573Isp.cs` / `Ch582Isp.cs` проверяют ROM и конфигурацию;
`FlashApp.cs` сохраняет DataFlash, записывает и сверяет Flash, подтверждает запуск.

Параметры: `--self-test` — проверка образа, `--probe` — чтение чипа и ROM,
`--flash` — запись, `--status` — проверка запуска. После `--status` допускается
USB-серийный номер из 12 шестнадцатеричных цифр.
Копии и журналы: `%LOCALAPPDATA%/PhoneKeyboard/CH573F/backups` или
`%LOCALAPPDATA%/PhoneKeyboard/CH582F/backups`; рабочие файлы — в соседнем `runs`.

[Описание проекта, исходники и лицензии](https://github.com/arttirliv-tech/phone-keyboard#readme).
