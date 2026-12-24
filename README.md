# Speed Limit

Shows the speed limit of the road you are on, over wireless CarPlay on an Android head unit. UAE only.

![Settings](docs/settings.png)

- The sign sits right below the speed of Google Maps, and can show your own speed too, in four shapes.
- It turns red over the limit, by a margin you choose, and dark after sunset.
- In Arabic and English.
- It works without internet. The limits of the whole UAE are on the head unit.
- When CarPlay shows a small map beside the music, the sign moves onto the small map.
- New speed limits arrive every two weeks, and new versions of the app install from its own settings.

Limits come from a map and can be missing or out of date. **The road sign always wins.**

## Install

1. Download the newest `SpeedLimit-….apk` from [Releases](../../releases/latest) and open it on the head unit (Android 8 or later).
2. Open the app (it starts in Arabic; **English** is at the top) and follow **Finish the setup**: location *all the time*, and the accessibility switch.
3. On head units that close apps while the car sleeps, add Speed Limit to the list of apps to keep.

It shows over [DiPlay](https://github.com/shihabal3amri/DiPlay). CarPlay is only a video on the head unit, so moving
with the split screen needs a DiPlay that reports the layout: broadcast `com.shalaboka.speedlimit.LAYOUT` to
`com.shalaboka.speedlimit` with the boolean extra `split`.

## Privacy

Your position never leaves the head unit. The app goes online only to this repository, for new limits and versions.
**Record my drives** is off until you turn it on; the log stays on the head unit until you share it. Before posting one in an
issue, know that it shows where you drove.
The accessibility service learns which screen is open, not what is on it (`canRetrieveWindowContent` is off).

## Speed limits

[A workflow](.github/workflows/roads.yml) builds them on the 1st and 15th of each month from
[OpenStreetMap](https://www.openstreetmap.org/copyright), plus [corrections](data/corrections.json) for officially
announced changes that are not on the map yet. A correction needs an official or press source, and stops by itself once
the map is updated. Wrong limit? [Open an issue](../../issues) with the road and what its sign says.
`tools/read_log.py` explains a drive log: each road, the limit shown, and the places marked by tapping the sign.

## Build

`./build.sh` needs a JDK 17, the Android SDK (build-tools 34, platform 29) and your own signing key; no Gradle.
Put `roads.bin` (unpacked) and `roads.json` from the [roads release](../../releases/tag/roads) in `assets/`.

Map data © OpenStreetMap contributors, available under the [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/).
Not affiliated with Apple, Google, DiPlay or any authority.
