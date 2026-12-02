# JePlay Wi‑Fi Manager

<p>
  <img src="docs/icon-preview.png" alt="Иконка JePlay Wi‑Fi" width="96" align="left" hspace="18" vspace="4" />
</p>

`com.obukhow.jaecoo.wifimanager` — менеджер Wi‑Fi для головок **Jaecoo / Chery** на платформе Desay (Android 9).

Обычные настройки Wi‑Fi на этих ГУ неудобны или конфликтуют с автомобильной точкой доступа. Это приложение повторяет рабочую логику DriveLabs WiFi Helper и оформлено в палитре JePlay / DiPlay.

<br clear="all" />

<p align="center">
  <img src="docs/screenshot.png" alt="Скриншот JePlay Wi‑Fi Manager" width="900" />
</p>

Интерактивный макет экрана: откройте [`docs/preview.html`](docs/preview.html) в браузере.

Язык UI: русский по умолчанию, английский при системной локали `en` (`values-en`).

## Зачем отдельно для Jaecoo

На Desay-головках STA (клиент Wi‑Fi) и SoftAP (раздача машины) часто **мешают друг другу**:

1. `setWifiEnabled(true)` молча не срабатывает, пока активна раздача.
2. После включения клиента раздачу иногда нужно вернуть (если HU умеет STA+AP concurrency) или оставить выключенной.
3. Система шлёт car-signal’ы сна/пробуждения, которые роняют Wi‑Fi.

Приложение учитывает это явно.

### SoftAP dance

При включении / выключении Wi‑Fi:

1. Сначала обычный `WifiManager.setWifiEnabled`.
2. Если не помогло и hotspot активен — временно гасим раздачу:
   - broadcast `com.desay.systemui.set_ap_status` (`ap_status=false|true`);
   - reflection `ConnectivityManager.stopTethering(0)`;
   - reflection `WifiManager.setWifiApEnabled(...)`.
3. Повторяем переключение STA.
4. При успехе пытаемся восстановить SoftAP, если `isStaApConcurrencySupported`.

### Удержание Wi‑Fi

`WifiMonitorService` в фоне следит, чтобы Wi‑Fi не «отваливался», и реагирует на Desay-сигналы:

| Intent | Поведение |
| --- | --- |
| `dsv.intent.action.carsignal.DISCONNECT_WIFI` | пауза авто‑включения (сон) |
| `dsv.intent.action.carsignal.RESTORE_WIFI` | снова включать Wi‑Fi после пробуждения |

### Скан и подключение на Android 9

- `minSdk` / `targetSdk` **28** — чтобы работали legacy-API `WifiConfiguration` / `addNetwork` / `enableNetwork` (на новых targetSdk они обрезаны).
- Для скана нужны геолокация + `ACCESS_FINE_LOCATION`.
- Если выдано `WRITE_SECURE_SETTINGS` (через ADB), приложение само включает `location_mode`.
- Поддерживаются **открытые** и **WPA/WPA2 Personal (PSK)** сети. WPA3 / Enterprise — только если сеть уже сохранена системой.

### UI

Тёмная automotive-палитра JePlay / DiPlay (`#0C111B`, accent `#A6C8FF`), крупные переключатели и кнопки под экран ГУ.

Масштаб интерфейса (density): по умолчанию **150%** системного dpi, чтобы текст и контролы были читаемы с места водителя. Настройка `ui_scale_percent` в SharedPreferences `com.obukhow.jaecoo.wifimanager.ui_config` (`0` = auto как в JePlay, либо `100`/`125`/`150`/`175`/`200`).

## Сборка

```bash
./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/JePlay-WifiManager-0.1.0-debug.apk`

## Установка на ГУ

```bash
adb install -r app/build/outputs/apk/debug/JePlay-WifiManager-0.1.0-debug.apk
adb shell pm grant com.obukhow.jaecoo.wifimanager android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.obukhow.jaecoo.wifimanager android.permission.WRITE_SECURE_SETTINGS
```

Открыть:

```bash
adb shell am start -n com.obukhow.jaecoo.wifimanager/.WifiManagerActivity
```

или action `com.obukhow.jaecoo.wifimanager.action.OPEN`.

## Структура

```
app/src/main/java/com/obukhow/jaecoo/wifimanager/
  WifiManagerActivity.kt   # экран
  wifi/WifiController.kt   # scan / connect / SoftAP dance
  repair/WifiMonitorService.kt
  ui/Widgets.kt            # DiPlay-подобные виджеты
  ui/theme/Palette.kt
```

## Ограничения

- Рассчитано на привилегированную / ADB-установку на ГУ, не на Play Store.
- Без `WRITE_SECURE_SETTINGS` сканирование потребует вручную включённой геолокации.
- Полноценный эмулятор Android с SoftAP Desay не имитирует car-signal’ы — для проверки логики нужен аппарат/ГУ; UI можно смотреть в `docs/preview.html`.
