# Speed Limit

Shows the speed limit of the road you are on, over wireless CarPlay on an Android head unit. UAE only.

![Settings](docs/settings.png)

- The sign sits right below the speed of Google Maps, just as big, and can show your own speed too, in four shapes.
- It turns red over the limit, by a margin you choose, and dark after sunset.
- In Arabic and English.
- It works without internet. The limits of the whole UAE are on the head unit.
- When CarPlay shows a small map beside the music, the sign moves onto the small map. When it shows another app, the sign hides at once.
- A dash means that the limit of this road is not on the map.
- Wrong or missing limit? Hold the sign and choose the right one. The street keeps it, also after an update of the map,
  until the map itself gets a new limit there. This stays on your head unit.
- New speed limits and new versions of the app install from its own settings. On a head unit without internet, your phone
  downloads them and hands them over: **Updates → Show code**.

Limits come from a map and can be missing or out of date. **The road sign always wins.**

## Install

1. Download the newest `SpeedLimit-….apk` from [Releases](../../releases/latest) and open it on the head unit (Android 8 or later).
2. Open the app (it starts in Arabic; **English** is at the top) and follow **Finish the setup**: location *all the time*, and the accessibility switch.
3. On head units that close apps while the car sleeps, add Speed Limit to the list of apps to keep.

It shows over [DiPlay](https://github.com/shihabal3amri/DiPlay). CarPlay is only a video on the head unit, so
following the map needs a DiPlay that reports what is on screen: broadcast `com.shalaboka.speedlimit.LAYOUT` to
`com.shalaboka.speedlimit`, at every change and every few seconds, with the boolean extras `split` (a small map beside
another app), `maps` (Google Maps is on screen) and `front` (false when the CarPlay screen closes). Leave out what is unknown.

## Privacy

Your position never leaves the head unit. A home screen app called `com.shalaboka.carhome`, if installed, is told the
limit and the length of the trip, not the position. The app goes online only to this repository, for new limits and versions.
The log says when the sign came and went, and why. **Record my drives**, off until you turn it on, adds where you drove, so
think before posting one in an issue. The log stays on the head unit until you send it: **Send to phone or Mac** shows a QR
code and, only while that is open, serves the log to devices on the same Wi-Fi that know its random address.
**Update from your phone** works the same way, and serves no log.
The accessibility service learns which screen is open, not what is on it (`canRetrieveWindowContent` is off).

## Speed limits

[A workflow](.github/workflows/roads.yml) builds them every week, and on the day a correction starts or ends, from
[OpenStreetMap](https://www.openstreetmap.org/copyright), plus [corrections](data/corrections.json) for officially
announced changes that are not on the map yet. A correction needs an official or press source, or a driver's report, and stops by itself once
the map is updated. Wrong limit? [Open an issue](../../issues) with the road and what its sign says.
`tools/read_log.py` explains a log: what the sign did, each road, the limit shown, and the limits corrected on the way.

## Build

`./build.sh` needs a JDK 17, the Android SDK (build-tools 34, platform 29) and your own signing key; no Gradle.
Put `roads.bin` (unpacked) and `roads.json` from the [roads release](../../releases/tag/roads) in `assets/`.

Map data © OpenStreetMap contributors, available under the [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/).
Not affiliated with Apple, Google, DiPlay or any authority.
