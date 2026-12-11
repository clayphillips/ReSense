# CleanFrame for Fire TV

A Fire TV version of CleanFrame, built for a Hisense 43" QD65 (43QD65SFC, Fire OS 8 / Android 14). It replaces the Fire TV home screen with four things:

| Tile | What it does |
| --- | --- |
| **Apple TV** | Switches the TV to HDMI 1, where the Apple TV box is plugged in. |
| **YouTube TV** | Opens YouTube TV. |
| **Art Mode** | Hides the home screen and leaves only the art. Any button brings it back. The same art is the home screen's background and the TV's screensaver. |
| **Screen Share** | Steps for iPhone (AirPlay) and Windows (Windows + K / Miracast), with this TV's name. |

The home screen shows the time and live weather over the art. The weather sets the mood of the picture and moves across it: drifting layers of cloud, rain with splashes, blowing snow, a sun with turning rays and lens flare, stars and shooting stars at night, rolling fog, and storms with lightning bolts. An animated icon sits beside the temperature.

The three small controls at the top right open the art picker, list all apps, and open Fire TV Settings.

### Choosing art

The art picker shows the collections first: **Automatic** (follows the seasons and holidays), each season and holiday, Favourites, and the CleanFrame photographs. Open a collection to see its pictures. Choose one to show it straight away, or **Play all** to rotate through the collection. The button at the top sets how often the art changes: every 5 minutes, 15 minutes, hour, or never.

Art changes with the calendar: holiday collections around New Year, Valentine's Day, St Patrick's Day, Easter, the Fourth of July, Halloween, Thanksgiving and Christmas, and seasonal ones (winter, spring, summer, autumn) the rest of the year. Each collection mixes high-resolution photographs with public-domain paintings.

This is separate from the Tizen app in `app/`. It reuses that app's photographs, pre-rendered glass and Geist font at build time. It is plain Java with no libraries, built without Gradle.

## Remote

| Where | Button | Action |
| --- | --- | --- |
| Home | Arrows, OK | Move, open |
| Home | Back | Hide the home screen (art only) |
| Home | Menu (☰) | Keep the home screen on, or hide it after a minute idle |
| Art only | Left / Right | Previous / next picture |
| Art only | Any other button | Show the home screen again |
| Anywhere | TV | Art Mode; press again in Art Mode for the home screen |
| Any app | Home | Back to CleanFrame |
| Apps screen | Fire TV home | Amazon's own home screen, until you next press Home |

The power button can't be used for Art Mode: Fire TV turns the TV off before any app sees it.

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

`HomeGuard` is an accessibility service. A press of Home opens CleanFrame. Holding Home does too: Fire OS keeps its quick menu for system apps only, so Settings lives on the gear icon. If anything shows Fire TV's own home screen (power-on, an update), it switches to CleanFrame. Nothing of Amazon's is disabled or removed. If CleanFrame fails to open four times within 8 seconds, it stops redirecting for 5 minutes, so the TV stays usable.

**Switching inputs.** Fire OS lets only Amazon's own apps change the TV input (the Live TV, input-preference and input-switch routes all require Amazon's signature). So the Apple TV tile asks `HomeGuard` to do what the remote would: open Fire TV home, move to **Inputs**, press OK, move to **HDMI1**, press OK. It reads what is selected after each press and sends D-pad presses through `performGlobalAction` (Android 13+). It takes about 3–5 seconds, with Fire TV home visible meanwhile. If it can't finish within 25 seconds, it leaves Fire TV home up and asks you to pick the input. Keys sent with `adb shell input keyevent` skip accessibility key filtering, so test the Home button with the real remote.

### Art Mode as the screensaver

```sh
adb shell settings put secure screensaver_components com.cleanframe.firetv/com.cleanframe.firetv.ArtDream
```

It starts after the TV's normal idle time (`screen_off_timeout`, 5 minutes by default).

### Seasonal and holiday art

Art lives on the TV in the app's art folder, one subfolder per collection: `winter`, `spring`, `summer`, `autumn`, `newyear`, `valentines`, `stpatricks`, `easter`, `july4`, `halloween`, `thanksgiving`, `christmas`. During a holiday Art Mode shows that holiday's pictures, then the season's. Pictures placed directly in `art/` are favourites and always included. Until any art is copied over, it uses the fifteen bundled CleanFrame photographs.

Holiday dates: New Year Dec 27–Jan 3, Christmas Dec 1–26, Valentine's Feb 7–14, St Patrick's Mar 10–17, Easter week, Fourth of July Jun 28–Jul 5, Halloween Oct 15–31, and Thanksgiving week.

`firetv/tools/fetch_art.py` collects art from Wikimedia Commons. It keeps only public-domain and Creative Commons pictures and records each one's author and licence in `CREDITS.md`:

```sh
python firetv/tools/fetch_art.py scout              # small previews of candidates, to review
python firetv/tools/fetch_art.py pick winter 1 4 7  # 4K downloads of the ones you like
adb push .local/firetv/art/. /sdcard/Android/data/com.cleanframe.firetv/files/art/
```

Your own pictures (JPG, PNG or WebP) work the same way: push them into a collection's folder, or straight into `art/`.

### Weather

To preview an animation, pass a weather code: `adb shell am start -n com.cleanframe.firetv/.HomeActivity --ei wxcode 63` (rain; 73 snow, 0 clear, 2 partly cloudy, 3 cloudy, 45 fog, 95 storm). Use `--ei wxcode -1` to go back to the live weather.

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
- **Windows:** Fire TV only accepts Miracast while its *Display Mirroring* screen is open. The Screen Share tile's **Start mirroring** button opens it directly (`com.amazon.miracast.sink/.DisplayMirroringSinkActivity`, which Amazon exports); the quick menu that normally leads there is closed to other apps. Then press Windows + K on the laptop. The TV's Wi-Fi is busy while that screen is up, so network adb drops until you leave it (Back, then confirm).

## Limits

- Fire OS has no supported way to replace the home screen. An Amazon update could stop `HomeGuard` from working. The TV then just shows the Fire TV home screen again.
- The Apple TV tile relies on Fire TV home's layout (a nav item named "Inputs" and an input tile named "HDMI1"). A redesign by Amazon could break it; the tile then leaves Fire TV home open so you can pick the input.
