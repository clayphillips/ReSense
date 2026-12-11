# CleanFrame for Fire TV

A Fire TV version of CleanFrame, built for a Hisense 43" QD65 (43QD65SFC, Fire OS 8 / Android 14). It replaces the Fire TV home screen with four things:

| Tile | What it does |
| --- | --- |
| **Apple TV** | Opens the Apple TV app (or its Appstore page if it isn't installed). |
| **YouTube TV** | Opens YouTube TV. |
| **Art Mode** | Full-screen photographs with a slow cross-fade and a small clock. Also the TV's screensaver. |
| **Screen Share** | Steps for iPhone (AirPlay) and Windows (Windows + K / Miracast), with this TV's name. |

The home screen also shows the time and live weather. The three small controls at the top right change the photograph, list all apps, and open Fire TV Settings.

This is separate from the Tizen app in `app/`. It reuses that app's photographs, pre-rendered glass and Geist font at build time. It is plain Java with no libraries, built without Gradle.

## Remote

| Where | Button | Action |
| --- | --- | --- |
| Home | Arrows, OK | Move, open |
| Home | Menu (☰) | Next photograph |
| Any app | Home | Back to CleanFrame |
| Any app | Hold Home | Fire TV quick menu (Settings, Display Mirroring, Sleep…) |
| Art Mode | Left / Right | Previous / next picture |
| Art Mode | OK | Clock on/off |
| Art Mode | Up / Down / Menu | Change every 5 min → 15 min → hour |

## Build

Needs a JDK 17+ and the Android SDK (platform 34+, build-tools). Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
python firetv/build.py
```

Output: `dist/CleanFrame-firetv.apk`. The first build creates a signing key in `.local/firetv/` (ignored by Git). Keep it: updates must be signed with the same key.

## Install on the TV

On the TV: **Settings → My Fire TV → About**, press Select on the TV's name 7 times, then in **Developer Options** turn on **ADB Debugging**. The laptop and TV must be on the same network.

```sh
adb connect <tv-ip>:5555                # accept the prompt on the TV the first time
adb install -r dist/CleanFrame-firetv.apk
```

Or `CLEANFRAME_TV=<tv-ip>:5555 python firetv/build.py --install`.

### Make Home open CleanFrame

```sh
adb shell settings put secure enabled_accessibility_services com.cleanframe.firetv/com.cleanframe.firetv.HomeGuard
adb shell settings put secure accessibility_enabled 1
```

`HomeGuard` is an accessibility service. On a short press of Home it opens CleanFrame. A long press still opens Fire TV's quick menu. If anything shows Fire TV's own home screen (power-on, an update), it switches to CleanFrame. Nothing of Amazon's is disabled or removed. If CleanFrame fails to open four times within 8 seconds, it stops redirecting for 5 minutes, so the TV stays usable.

### Art Mode as the screensaver

```sh
adb shell settings put secure screensaver_components com.cleanframe.firetv/com.cleanframe.firetv.ArtDream
```

It starts after the TV's normal idle time (`screen_off_timeout`, 5 minutes by default).

### Your own art

Copy pictures (JPG, PNG or WebP) into the app's art folder. Art Mode then shows those instead of the bundled photographs:

```sh
adb shell mkdir -p /sdcard/Android/data/com.cleanframe.firetv/files/art
adb push my-painting.jpg /sdcard/Android/data/com.cleanframe.firetv/files/art/
```

### Weather

Current conditions and today's high/low come from [Open-Meteo](https://open-meteo.com), which needs no account or key. They refresh every 15 minutes while the home screen is open. Location is chosen in this order:

1. A place you set: `adb shell am start -n com.cleanframe.firetv/.HomeActivity --es place "Austin, TX"` (a city or ZIP; use `auto` to go back to automatic).
2. The TV's own location, if it has one and the app is allowed: `adb shell pm grant com.cleanframe.firetv android.permission.ACCESS_COARSE_LOCATION`.
3. An estimate from the internet connection, via ipapi.co (or ipwho.is as backup). These services see the TV's public IP address. Set a place to avoid them.

## Undo

Each line undoes one part. Running all of them returns the TV to stock.

```sh
adb shell settings put secure enabled_accessibility_services null    # Home opens Fire TV again
adb shell settings put secure accessibility_enabled 0
adb shell settings put secure screensaver_components ""              # Amazon's screensaver again
adb uninstall com.cleanframe.firetv                                  # remove the app
```

Without a computer: **Settings → Accessibility** and turn off *CleanFrame Home button*, or **Settings → Applications → Manage Installed Applications → CleanFrame → Uninstall**.

## Screen sharing notes

- **iPhone / Mac:** the TV has Apple's AirPlay receiver built in and is always ready. Control Center → Screen Mirroring → the TV.
- **Windows:** Fire TV only accepts Miracast while its *Display Mirroring* screen is open (hold Home → Display Mirroring, or the Screen Share tile → Start mirroring). The TV's Wi-Fi is busy while that screen waits, so network adb drops until you leave it (Back, then confirm).

## Limits

- Fire OS has no supported way to replace the home screen. An Amazon update could stop `HomeGuard` from working. The TV then just shows the Fire TV home screen again.
- The Apple TV app has to be installed from the Appstore by the owner (it needs their Amazon account).
