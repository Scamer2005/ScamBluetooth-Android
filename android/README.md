# ScamBluetooth – Native Android-Anwendung

**ScamBluetooth** ist ein nativer Android Bluetooth-Audio-Redirector und -Converter auf Basis von **Kotlin**, **Jetpack Compose**, **C++20 / NDK** und **Google Oboe (AAudio / OpenSL ES)**.

## Technische Machbarkeit unter Standard-Android (ohne Root)

- **Vollständig umsetzbar**:
  - **Physisch → Bluetooth**: Aufnahme über internes Mikrofon, Kabel-Headset oder USB-Audio via Oboe/AAudio → Wiedergabe über Bluetooth A2DP, BLE Audio, HFP/SCO oder die ScamBluetooth SPP-Bridge.
  - **Bluetooth (HFP/SCO / BLE Headset) → Physisch**: Aufnahme über gekoppeltes Bluetooth-Mikrofon → physische Audio-Ausgabe.
  - **Bluetooth-SPP-Audio-Bridge (RFCOMM)**: Echte Bluetooth-Socket-Audioübertragung für **ScamBluetooth Speaker** und **ScamBluetooth Microphone** zwischen zwei gekoppelten Geräten ohne Root.
  - **Hintergrundbetrieb**: Android-14+-konformer `ForegroundService` (`connectedDevice | microphone | mediaPlayback`) mit permanenter Statusbenachrichtigung und direkter *Übertragung stoppen*-Aktion.
- **Eingeschränkt durch Android**:
  - **Bluetooth → Bluetooth (klassisches HFP/SCO + klassisches A2DP)**: Androids Audio-Policy deaktiviert klassisches A2DP, sobald HFP/SCO aktiv ist. Die App erkennt dies automatisch und blockiert ungültige Kombinationen mit klarer Begründung; über BLE Audio oder die SPP-Bridge ist BT → BT weiterhin möglich.
- **Ohne Root / Systemprivilegien nicht möglich**:
  - **Systemweites A2DP Sink & HFP Client**: `BluetoothA2dpSink` und `BluetoothHeadsetClient` sind `@SystemApi`-Profile und auf regulären Smartphones/Tablets deaktiviert. ScamBluetooth prüft diese Profile ehrlich zur Laufzeit und täuscht keine Systemprofile vor.
  - **Systemweite virtuelle Hardware-Audiotreiber**: *ScamBluetooth Input* und *ScamBluetooth Output* arbeiten als saubere interne Audio-Bus-Schnittstellen innerhalb von ScamBluetooth.

## APK bauen & installieren

```bash
cd android
./gradlew testDebugUnitTest assembleDebug
```

Die installierbare APK liegt unter:
`android/app/build/outputs/apk/debug/app-debug.apk`

Installation per ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
