# Лицензии и уведомления компонентов

Собственный код PhoneKeyboard, интерфейс и USB-транспорты прошивальщика —
[MIT](https://github.com/arttirliv-tech/phone-keyboard/blob/main/LICENSE). ISP-реализация `IspFlashProtocol.cs`, её тесты и собранные
из неё консольные помощники CH573F / CH582F — [GPL-2.0-only](GPL-2.0.txt).

| Компонент | Лицензия | Текст |
| --- | --- | --- |
| Adafruit nRF52 core 1.7.0 | LGPL-2.1-or-later | [LGPL-2.1.txt](LGPL-2.1.txt), [Adafruit-nRF52-LICENSE.txt](Adafruit-nRF52-LICENSE.txt) |
| Bluefruit52Lib | MIT | [Bluefruit52Lib-MIT.txt](Bluefruit52Lib-MIT.txt) |
| TinyUSB | MIT | [TinyUSB-LICENSE](TinyUSB-LICENSE) |
| Adafruit LittleFS, InternalFileSystem | MIT | [Adafruit-LittleFS-MIT.txt](Adafruit-LittleFS-MIT.txt), [InternalFileSystem-MIT.txt](InternalFileSystem-MIT.txt) |
| littlefs | BSD-3-Clause | [littlefs-BSD-3.txt](littlefs-BSD-3.txt) |
| FreeRTOS | MIT | [FreeRTOS-MIT.txt](FreeRTOS-MIT.txt) |
| nrfx | BSD-3-Clause | [nrfx-BSD-3.txt](nrfx-BSD-3.txt) |
| CMSIS 5.7.0 | Apache-2.0 | [CMSIS-Apache-2.0.txt](CMSIS-Apache-2.0.txt) |
| SEGGER RTT / SystemView | условия SEGGER | [SEGGER-RTT-BSD.txt](SEGGER-RTT-BSD.txt) |
| Заголовки SoftDevice API | Nordic 5-clause BSD | [Nordic-SoftDevice-API-BSD-5.txt](Nordic-SoftDevice-API-BSD-5.txt) |
| newlib | уведомления newlib | [newlib-NOTICES.txt](newlib-NOTICES.txt) |
| GNU Arm toolchain | не распространяется, уведомления приложены | [GNU-Arm-toolchain-NOTICES.txt](GNU-Arm-toolchain-NOTICES.txt) |
| WCH SDK и BLE-библиотеки | условия WCH | [WCH-CH57x-CH58x-NOTICE.txt](WCH-CH57x-CH58x-NOTICE.txt) |
| ISP-протокол (ch32-rs/wchisp) | GPL-2.0-only | [GPL-2.0.txt](GPL-2.0.txt) |

Исходники обеих частей прошивальщика: `PhoneKeyboard-flasher-1.4.1-sources.zip`.
Исходники nRF52840 и ядра Adafruit: `PhoneKeyboard-fw0.6-sources.zip`.
Архивы доступны в [выпуске](https://github.com/arttirliv-tech/phone-keyboard/releases/latest).

SDK WCH: CH573EVT 2.6 и CH583EVT; BLE-библиотеки 2.20 и 1.50.
Версии и SHA-256 SDK закреплены в `scripts/setup-ch573f.ps1` и
`scripts/setup-ch582f.ps1`. Код WCH используется с микроконтроллерами WCH.
ISP-протокол основан на `ch32-rs/wchisp`, ревизия
`f51b1ce729d1b3e85e3756ce41c1fb29f1a39dd8`.

[Оригинальные заголовки ядра nRF52](nRF52-ORIGINAL-NOTICES.txt) и
[перечень MIT-файлов ядра](Adafruit-nRF52-MIT-files.txt) сохранены отдельно.

В поставку не входят SoftDevice S140, UF2-загрузчик nice!nano,
CryptoCell / nRFCrypto, WCH DLL и драйверы, компиляторы и сторонние утилиты.
[Описание проекта и сборки](https://github.com/arttirliv-tech/phone-keyboard#исходный-код-и-сборка).
