# ScamBluetooth – Native Android-Anwendung

**ScamBluetooth** ist ein nativer Android Bluetooth-Audio-Redirector auf Basis von **Kotlin**, **Jetpack Compose**, **C++20 / NDK** und **Google Oboe (AAudio / OpenSL ES)**.

## Bluetooth-Rollen & technische Realität unter Standard-Android

### 1. Ohne fremde App über öffentliche Android-APIs nutzbar
- **A2DP Source (Physisch → Bluetooth-Lautsprecher/Kopfhörer)**: Vollständig nutzbar. Android sendet hochwertiges Stereo-Audio (via Oboe/AAudio) an beliebige externe Bluetooth-Lautsprecher oder Kopfhörer ohne Gegen-App.
- **HFP Audio Gateway (Bluetooth-Headset-Mikrofon ↔ Physisch)**: Nutzbar über öffentliche `BluetoothHeadset`- / `AudioManager`-APIs (`SCO` / Kommunikationsrouting, typisch max. 16 kHz Sprachbandbreite).
- **LE Audio (Android 13+, API 33+)**: Über öffentliche APIs abfragbar und je nach SoC, Firmware und gekoppeltem Headset/Kopfhörer für bidirektionales Audio nutzbar.

### 2. Durch Android-Systemprivilegien gesperrt (kein direkter Empfang ohne Gegen-App)
- **A2DP Sink (`ScamBluetooth Speaker`)**: Android markiert `BluetoothA2dpSink` als `@SystemApi` und schützt das Profil über `BLUETOOTH_PRIVILEGED`. Eine gewöhnliche Drittanbieter-App auf Standard-Smartphones oder -Tablets kann Android **nicht** als regulären Bluetooth-Lautsprecher für einen Windows-PC, TV oder ein fremdes Smartphone ohne Gegen-App anmelden (nur auf signierten System-/Automotive-Builds möglich).
- **HFP Hands-Free (`ScamBluetooth Microphone`)**: Android schützt `BluetoothHeadsetClient` ebenfalls mit `BLUETOOTH_PRIVILEGED`. Ein Standard-Smartphone kann sich ohne Systemrechte nicht als Bluetooth-Mikrofon für fremde Geräte ausgeben.
- **Ehrliche Anzeige**: ScamBluetooth prüft diese Rollen zur Laufzeit (`PackageManager`, `BluetoothAdapter.getSupportedProfiles()`, `BluetoothPrivileged`) und zeigt `ScamBluetooth Speaker` bzw. `ScamBluetooth Microphone` sichtbar mit Sperr-Status und Erklärung an – ohne Fake-Schalter.

### 3. Getrennter vierter Modus: App-to-App-Bridge (Bluetooth RFCOMM)
- Der Modus **App-to-App-Bridge** arbeitet bewusst getrennt von den Standard-Bluetooth-Audioprofilen (A2DP/HFP).
- Über eine eigene RFCOMM-Datenverbindung (`SBR2`-Audio-Frames mit Paketsequenz und Keepalive) können **zwei Android-Geräte mit installiertem ScamBluetooth** Audio in beide Richtungen senden oder empfangen – ohne Root, jedoch ausschließlich zwischen zwei ScamBluetooth-Installationen.

## Vier Betriebsmodi

1. **BT → Physisch**: Externes Bluetooth-Mikrofon (HFP Audio Gateway / LE Audio) → physischer Ausgang.
2. **BT → BT**: Zwischen zwei kompatiblen Bluetooth-Geräten (klassisches HFP/SCO + A2DP wird wegen Android-Audio-Policy sauber blockiert; LE Audio geräteabhängig).
3. **Physisch → BT**: Internes Mikrofon / USB-Interface → externer Bluetooth-Lautsprecher (A2DP Source / HFP / LE Audio).
4. **App-Bridge**: Getrennte RFCOMM-Audio-Brücke zwischen zwei ScamBluetooth-Apps.

## APK bauen & testen

```bash
cd android
gradle testDebugUnitTest assembleDebug
```

Die installierbare APK liegt unter:
`android/app/build/outputs/apk/debug/app-debug.apk`

Installation per ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
