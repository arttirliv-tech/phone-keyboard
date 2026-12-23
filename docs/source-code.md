# Исходный код и готовые файлы

В репозитории находится собственный код всех компонентов PhoneKeyboard:

| Компонент | Исходники | Сборка |
| --- | --- | --- |
| Android APK | android/app/src/main, ресурсы, Manifest и Gradle | scripts/build-apk.ps1 |
| Общий графический Windows EXE | windows-flasher/*.cs и app.manifest | scripts/build-flasher.ps1 |
| Модуль CH582F для Windows | windows-flasher/ch582f/*.cs | scripts/build-ch582f-flasher.ps1 |
| Модуль CH573F для Windows | windows-flasher/ch573f/*.cs | scripts/build-ch573f-flasher.ps1 |
| Прошивка nRF52840 | firmware/PhoneKeyboard, board/phonekeyboard | scripts/build.ps1 |
| Прошивки CH582F/CH573F | firmware/ch582f, firmware/ch573f; часть кода общая | scripts/build-ch582f.ps1, scripts/build-ch573f.ps1 |

Сгенерированные файлы с версиями, хешами и ресурсами создают скрипты сборки.
Приватный ключ подписи APK, SDK, компиляторы и кеши не являются отсутствующим
прикладным кодом: они подготавливаются отдельно и не входят в Git.

Исходники текущей прошивки nRF52840 с ядром Adafruit находятся в
`dist/PhoneKeyboard-fw0.6-sources.zip`, Windows-прошивальщика — в
`dist/PhoneKeyboard-flasher-1.4.2-sources.zip`. Flasher 1.4.2 использует
собственные транспорты WinUSB и прямой CH375 без закрытой DLL; драйверы и сторонние исполняемые утилиты не поставляются.
Условия сторонних компонентов: [лицензии](licenses.md).

## Скачать

[Актуальный выпуск](https://github.com/arttirliv-tech/phone-keyboard/releases/latest):
для телефона — Android APK, для подготовки платы на Windows —
PhoneKeyboard-Flasher.exe и инструкция.
