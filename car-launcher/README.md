# DashDeck

A home screen app for an Android car head unit. It replaces the stock launcher with three panels you choose (music, Waze, live car data or a clock) and a dock of your own apps.

Built for a GT Zone unit (Allwinner T133, Android 14, 1280x720) in a 2008 Subaru Liberty 2.5i. It should work on any Android 8+ head unit.

## What it does

| Panel | What you get |
|---|---|
| Music | Song, artist, album art, play/pause/skip for Spotify or any music app |
| Navigation | Waze's next turn on the home screen, one-tap **Home** and **Work** trips |
| Car data | Speed, RPM, coolant temp (turns red at 105 °C), battery voltage, throttle, from a Bluetooth OBD-II adapter |
| Clock | Big time and date |

Customise in **Settings** (the sliders icon, top right): accent colour, background picture, which panel goes left/middle/right (or none), OBD adapter. Press and hold a dock app to swap it.

## Install

Get `app-debug.apk` from the latest run under the repo's **Actions** tab (artifact **DashDeck-apk**), or build it with `./gradlew assembleDebug`.

**Option A: USB stick**
1. Copy the APK onto a USB stick and plug it into the head unit.
2. Open the head unit's file manager, tap the APK, allow "install unknown apps" when asked.

**Option B: laptop over Wi-Fi (fastest for updates)**
1. Head unit and laptop on the same Wi-Fi (a phone hotspot works).
2. Head unit: Settings > About, tap **Build number** 7 times to unlock Developer options, then turn on **Wireless debugging**. Some head units hide this; use Option A if so.
3. Laptop: install Android platform-tools, then:
   ```
   adb pair <ip>:<pairing port>      # enter the code shown on the head unit
   adb connect <ip>:<port>
   adb install -r app-debug.apk
   ```

## First-time setup (2 minutes)

1. Open DashDeck > Settings > **Make DashDeck my Home screen**, pick DashDeck, choose "Always".
2. **Allow song and Waze info**: switch DashDeck on in the list. Without this the music panel can't see Spotify.
3. In Waze, save your **Home** and **Work** addresses so the buttons work.
4. Car data: plug the adapter into the OBD port (under the dash, driver's side), pair it in the head unit's Bluetooth settings (PIN 1234 or 0000), then Settings > **Choose OBD adapter**.

## Car data notes (2008 Liberty)

Standard OBD-II gives speed, RPM, coolant, throttle and battery voltage. Fuel level, transmission temp and tyre pressures are not available through standard OBD on this car. Recommended adapters: OBDLink LX (most reliable) or a Vgate iCar / ELM327 v1.5. The cheapest clones drop out often.

The adapter draws a little power with the car off. Unplug it if the car sits for more than a week.

## Code map

- `MainActivity` home screen, panels, dock
- `MediaPanel` music controls via Android media sessions
- `MediaListenerService` permission hook for media sessions and the Waze next-turn notification
- `ObdClient` / `ObdParser` Bluetooth ELM327 reader (parser has unit tests)
- `SettingsActivity`, `AppsActivity` customisation and app drawer
