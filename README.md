# Tripper Bridge · Android 0.3

An experimental, local bridge from English Google Maps navigation notifications to the Royal Enfield **Tripper navigation pod** (`RE_DISP`). It does not support the full-screen Tripper Dash TFT.

## Install and first test

Download the [version 0.3 test APK](dist/TripperBridge-0.3-debug.apk?raw=true). Android 8.0 or newer and Bluetooth LE are required. Transfer the file to your phone and open it. If Android asks, allow installation for the file manager used to open this APK; you can revoke that permission afterward.

1. Close or force-stop the Royal Enfield app so it does not compete for the pod connection.
2. Open Tripper Bridge and grant Bluetooth/Nearby devices permission. Android 8–11 requires location permission and enabled location services for BLE scans. The bridge never requests GPS fixes. Notification permission on Android 13+ keeps the connection notification visible.
3. Open notification access settings and enable **Tripper Bridge — Google Maps**. Android grants broad notification access, but the listener filters for ongoing Google Maps notifications and retains only the current turn in memory. Some phones restrict notification access for sideloaded applications; review the app's source and permissions before enabling access.
4. While parked, cycle ignition, scan, and choose your `RE_DISP` pod within its brief advertising window.
5. Enter the six-digit PIN displayed on the pod. Tap **Send PIN**, then **Test: right turn in 200 m**. Confirm that the pod actually shows that turn before saving pairing. The test expires after 15 seconds.
6. Start a driving or motorcycle route in Google Maps. Its navigation notification must contain a recognizable English instruction and distance.
7. Stop the bridge using its button or persistent notification when finished. Test screen-off operation on your particular phone before relying on it.

No Android phone or Tripper pod was connected during development. APK compilation and static checks establish build correctness, not hardware compatibility, reliable riding navigation, or reduced heat.

## What works in this build

- User-selected BLE discovery, client connection, and local GATT reply server.
- Pod PIN entry, explicit display-test confirmation, and remembered pod address.
- Serialized 20-byte navigation packets, CRC, time synchronization and two-second keepalives.
- English text-based left/right, sharp/slight turns, keep left/right, straight/headings, U-turn and rerouting instructions, with metric and imperial distance conversion.
- Foreground connection service so the phone display need not stay on for the bridge itself. Google Maps and the phone's battery policies control their own background behavior.
- Direction clearing for unrecognized/removed notifications or after two minutes without a fresh notification. The pod may take about five seconds to drop its old screen; the bridge reconnects to return to its native clock after a saved pairing.
- No internet permission, analytics, notification storage, location tracking, accounts or Maps API key. Google Maps itself still uses its normal permissions and network services.

## Current limits

Google Maps notifications vary between Android and Maps releases. Some expose only a maneuver **image**, with a street name rather than a textual instruction. This version deliberately does not guess those images. If the app says an update is unrecognized, the next development input is the exact notification title/text and an image of that notification with private destination details removed. No notification diagnostic files are collected automatically.

Roundabout exit mapping, lane guidance, arrival screens, route ETA and the small following-turn arrow are not implemented. Unrecognized updates clear the previous direction instead of retaining it. Temporary GPS or Maps notification outages may also clear guidance. Version 0.2 retries temporary Bluetooth loss using six attempts with backoff (2, 4, 8, 16, 30, 30 seconds between attempts, plus connection timeouts). Once a saved session is active, Android is asked to restart the service after process eviction. A restart restores the saved pod address and reads fresh notifications; no route or PIN is saved. Explicit Stop clears the active-session marker. Retries stop after consecutive unsuccessful attempts; reopen the app if the pod remains unavailable. Firmware variations and the PIN exchange require a real pod test. PIN delivery is not presented as proof of acceptance; only the user's on-screen test confirmation saves pairing. To replace an incorrect saved pairing, connect, tap **Pair again — show PIN**, and repeat PIN entry and the display test.

The bridge adds no separate map renderer or GPS stream, but battery/temperature improvement has not been measured. Google Maps, sunlight, charging and phone placement can still contribute to heat.

## Add-on backlog and display limits

| Feature | Phone app | Tripper pod |
| --- | --- | --- |
| Incoming call | Possible future integration | Community notes document a call icon; not implemented yet |
| Caller name | Requires suitable phone/contact access | Arbitrary text not established |
| Playing song/title | Possible through media-session integration | Arbitrary text not established |
| Weather forecast / UV during idle | Possible future weather view; requires location choice and a weather source | No documented weather/UV fields; cannot promise a display mode |

Idle priority for future work: navigation → call indication → supported media indication → supported weather view → clock. Numeric weather values will not be disguised as navigation distances. This build requests no call/contact/media/weather permissions and implements none of these add-ons.

## Build

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME` or create an untracked `local.properties` containing `sdk.dir=/your/android/sdk`.

```sh
./gradlew :app:assembleDebug :app:lintDebug
```

The wrapper pins Gradle 8.9; first use requires internet to download Gradle and build dependencies. AGP is pinned to 8.7.3. No third-party runtime libraries are included. The initial build on this workstation used an already installed Gradle and SDK; its wrapper download endpoint timed out here.

Run independent protocol fixtures and synthetic notification cases with:

```sh
mkdir -p build/checks
javac -d build/checks app/src/main/java/dev/tripper/bridge/Navigation.java app/src/main/java/dev/tripper/bridge/TripperProtocol.java app/src/main/java/dev/tripper/bridge/RecoveryPolicy.java tests/ProtocolChecks.java
java -cp build/checks dev.tripper.bridge.ProtocolChecks
```

The checks cover published complete CRC packet fixtures, unit boundaries, malformed PINs, maneuver parsing and ambiguous street/summary text. Real notification samples and hardware tests remain outstanding.

## Protocol reference

Wire layouts were implemented from the [community Tripper Pod protocol notes](https://github.com/jnsdias/wazetripper/blob/main/docs/PROTOCOL.md). This is an unofficial specification with mixed hardware-confirmed and inferred behavior, rather than a vendor-supported SDK. No Waze application modification or vendor application code is included.


## Version 0.2 background reliability

The bridge uses a `connectedDevice` foreground service with an ongoing notification and `START_STICKY` for a user-started ride with a verified pod. Swiping the activity out of Recents does not intentionally stop the service. The service restores only an active saved session after system recreation; an unverified pairing, an explicitly stopped session or missing Bluetooth permissions does not qualify. It requests notification-listener rebinding when disconnected. It observes Bluetooth on/off state during the active session and backs off connection retries. No periodic full scans or process-relaunch loops were added.

Use the new app-details and battery-optimisation shortcuts to allow background operation for the bridge and Google Maps. Phone-specific Auto-start, sleeping-app lists and background restrictions may need separate adjustment. The app does not silently change these settings.

**Limits:** Android or vendor firmware can still kill, defer or refuse to restart the process. Restart may interrupt navigation, and the pod may require an ignition cycle if it stops advertising. Force stop, Android's active-app Stop control, reboot, revoked notification access and persistent Bluetooth loss are not automatically overcome. No boot receiver or exact-alarm restart mechanism is installed. A foreground service does not itself guarantee CPU execution in deep sleep. No wake lock was added because it would introduce a battery tradeoff that needs on-device measurement. Screen-off timing remains a hardware test requirement.

The saved active marker intentionally survives system teardown, but not the app's own Stop action. Retry exhaustion clears it. If Bluetooth is off when a killed service is recreated, that session stops and needs reopening.

### Device validation still needed

While parked, verify: screen-off direction updates; swipe-away behavior; system-driven process eviction and restart; explicit Stop remaining stopped; notification-listener reconnection; short Bluetooth interruptions; and retry exhaustion with the bike turned off. Compare RAM, CPU and battery use before claiming efficiency. A Force stop is not equivalent to an ordinary low-memory process kill and cannot validate sticky restart.

References: [Android foreground services](https://developer.android.com/develop/background-work/services/fgs), [Service.START_STICKY](https://developer.android.com/reference/android/app/Service#START_STICKY), [wake-lock battery considerations](https://developer.android.com/develop/background-work/background-tasks/awake/wakelock).


## License

Project-authored source code and documentation are licensed under [MIT + NO CLAUDE (MITNC-1.0)](LICENSE), SPDX identifier `LicenseRef-MITNC-1.0`, copyright 2026 Nishan Holla. This is a custom source-available license, not standard MIT or an OSI-approved open-source license. Its exclusions and conditions are defined in the license text.

The license template comes from the [frozen MITNC-1.0 text](https://github.com/the-shop/mitnc/blob/8dea197056e82416279401cd7223d6ff8ad0f198/versions/MITNC-1.0/LICENSE). Third-party components, including the Gradle wrapper, retain their existing licenses and notices; the project license does not replace those terms.


## Version 0.3 interface and Google Maps launch

The app now has a dark Ride dashboard with connection status, the current supported turn and distance, and Google Maps launch controls. The separate Setup tab groups permissions, pod discovery, PIN pairing, the parked display test, and battery settings. Pairing feedback appears directly in Setup as well as on Ride. Screen updates follow service events and activity lifecycle changes; no UI polling or additional runtime library was added.

The manifest declares package visibility for `com.google.android.apps.maps`. This fixes the missing declaration that could cause Android 11+ to hide an installed Maps app from the launcher lookup. If the launcher lookup still fails, the app attempts a direct Maps geo intent. Only an actual launch failure shows troubleshooting, without claiming that Maps is necessarily absent.

The APK targets Android API 35 and keeps the existing application ID and debug signing identity so it can update the earlier test build. Compilation, Android lint, packaged-manifest inspection and signing checks are available locally. No phone or emulator was available to validate the visual layout, Maps launch or pod connection at runtime.
