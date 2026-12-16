# TRRRST Watch

**A free, fully offline Android companion app for the Casio F-B100W**

No account, no ads, no tracking, no proprietary libraries. The app doesn't even ask for the `INTERNET` permission, and Android backup is switched off, so nothing about you or your watch leaves your phone.

This is my own continuation of [TRRRST Watch](https://github.com/taxmeifyoucan/trrrst-watch) by taxmeifyoucan, who reverse-engineered the watch's Bluetooth protocol and wrote the original app. Their work is the foundation of everything here; see [Acknowledgments](#acknowledgments).

<table>
  <tr>
    <td width="50%"><img src="images/steps.png" alt="Steps and history" width="100%"></td>
    <td width="50%"><img src="images/settings.png" alt="Watch settings" width="100%"></td>
  </tr>
</table>

## Features

- **Automatic sync:** the watch calls the phone about four times a day (around 00:30, 06:30, 12:30 and 18:30). The app answers in the background, even when it's closed: it sets the watch's time and reads your steps.
- **Remembers your watch:** it connects only to your own watch, and asks before talking to a different one.
- **Steps:** today's steps, hourly activity, distance and daily history, with a goal ring and stats (weekly and monthly totals, averages, goal streaks, best day and week).
- **Home-screen widget:** your 7-day daily average, the goal ring and your current streak.
- **Step history backup:** export and import as a CSV file you keep yourself.
- **Automatic time zone** (optional): when you travel, the watch's home city follows the phone's time zone, and automatic sync keeps working.
- **Watch settings:** alarms (one-time, snooze, hourly chime), home and world time cities, summer time, 12/24-hour display, key sounds, power saving, backlight, date order, connection time, step goal, height and weight, countdown timer.
- **Find phone:** the watch can make the phone ring while they're connected.
- **Clear messages:** plain English when something fails, with what to do next, plus "Last synced" and a sync history.

## Requirements

- Android 8.0 (API 26) or newer, with Bluetooth Low Energy
- A Casio F-B100W, any colour

The app needs the Bluetooth (nearby devices) permission, and Location on Android 11 and older, where Android requires it for Bluetooth scanning. It never uses your location.

**Connecting:** the watch only shows itself for a few seconds. Hold the bottom-left **C** button on the watch, then press Connect in the app.

**Automatic sync setup:** turn on *Automatic sync* in Settings and follow the checklist there. Some phones stop background apps aggressively, so on Xiaomi (MIUI) and similar phones allow *Autostart* and set battery saver to *No restrictions* for the app.

## Install

There are no ready-made releases yet, so build it yourself (below). It takes a few minutes with Android Studio.

## Build

JDK 17 and the Android SDK (platform 35) are required.

```sh
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Install it on a connected device with:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or copy the APK to your phone and open it there. In Android Studio, open the project and press ▶ Run.

## Acknowledgments

- [taxmeifyoucan/trrrst-watch](https://github.com/taxmeifyoucan/trrrst-watch): the original TRRRST Watch app, which this project continues. The protocol reverse engineering, the app's design and most of the watch features come from there.
- [izivkov/gshock_api](https://github.com/izivkov/gshock_api): the Casio BLE command family, transport behaviour and early F-B100W support were important prior art.
- [taviso/casiosync](https://github.com/taviso/casiosync): independent analysis of the Casio life log record.

Tools used for the original protocol research: [jadx](https://github.com/skylot/jadx) and [blutter](https://github.com/worawit/blutter).

## License

[AGPL-3.0](LICENSE), as the original.

## Disclaimer

This is an independent, unofficial project and is not affiliated with CASIO. CASIO and F-B100W are trademarks of their respective owner. No Casio application code, images or audio are included.

Use at your own risk. The app never writes to the watch's memory or firmware. Bad writes can soft-brick the watch: while exploring its memory, the original author bricked one and had to take it apart to restart it.

![](/images/bricked.jpg)

![](/images/board.jpg)

![](/images/sensorwatchcompare.jpg)
