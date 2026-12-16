# BusLogger · Mobile

**A personal transit journal for Novi Sad and Belgrade.** Record a single ride or a whole year of commutes. Browse routes and stations offline. Sign in only if you want to sync.

[Android](#android) · [iOS](#ios) · [How to log a ride](#on-the-bus) · [Project page](https://losmi.rs/projects/app/fmb)

`buslogger-app` contains the Android and iOS apps, their shared Kotlin code and offline resources. The website, PocketBase backend and transit data tools live in [buslogger-web](https://github.com/milosvuksan/buslogger-web).

| Platform | Interface | Minimum version |
| --- | --- | --- |
| [Android](app/) | Kotlin and Jetpack Compose | Android 7.0 · API 24 |
| [iPhone and iPad](iosApp/) | SwiftUI and XcodeGen | iOS 16 |
| [Shared core](shared/) | Kotlin Multiplatform and SQLDelight | Used by both clients |

## On the bus

1. **Choose your network.** Use Novi Sad, Belgrade or both. Existing journals start in Novi Sad. Enable a second city under **Settings → Transport networks**.
2. **Start a ride.** A line or vehicle number is enough to save. To add a stop, open the map, search, or allow a single foreground location fix. Nearby suggestions filter by line. Coordinates stay on the device.
3. **Get off.** Choose **Close log**, check the exit time and optionally select an exit stop. The app updates the original entry. For a completed trip, enter both times together.
4. **Review your travel.** Compare lines and vehicles by frequency or time on board. Vehicles are grouped by city, mode and operator. An unnumbered BG Voz trip counts toward travel time without adding a vehicle.

### Log details

Choose a level at setup or in Settings. You can always expand the other fields.

| Level | Fields shown first |
| --- | --- |
| Minimum | Line, make or model, and size |
| Recommended (default) | Adds garage number and boarding stop |
| Detailed | Also opens the time and exit fields |

A fresh **Minimum** log waits until you open the stop fields to request location. Existing stops and selections from Routes stay visible. **Repeat commute** reuses the line and boarding stop from a completed journey. To change buses, start another ride and choose whether to transfer or keep both open.

### Stats

**Last 7 days** counts every entry, including historical entries. **Top lines** ranks those entries across all dates through today. Only rides with confirmed durations add time on board.

In **Logbook**, filter by collection, date or search, then choose **Mark as rides**. Review the number of matching unclassified entries before confirming. Entries already classified stay unchanged.

Compare your most frequent line, month and weekday. Check the median ride time, open a vehicle’s history or compare stop pairs in each direction.

Stats use local clock times. Weeks start Monday. A ride from 23:55 to 00:10 counts as 15 minutes on the boarding date after you confirm **Exit next day**. Trips with missing or equal times only count toward frequency. Older entries can be classified in Logbook.

## Build the apps

Clone the repository and copy the public endpoint template once. Both builds read the sync service URL from the root `.env`. Use your own HTTPS endpoint for development against a separate server. The URL is embedded in the apps. Keep credentials out of it.

```sh
git clone https://github.com/milosvuksan/buslogger-app.git
cd buslogger-app
cp -n .env.example .env
```

### Android

Install Android SDK Platform 37.2 and configure the SDK in Android Studio or through `ANDROID_HOME`. Use the included Gradle wrapper.

```sh
./gradlew :app:assembleDebug
./gradlew :shared:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug
```

Find the debug APK under `app/build/outputs/apk/debug/`.

### iOS

Use a Mac with Xcode and XcodeGen installed.

```sh
brew install xcodegen
./iosApp/generate-project.sh
open iosApp/BusLogger.xcodeproj
```

Select the **BusLogger** scheme. The pre-build phase runs `:shared:embedAndSignAppleFrameworkForXcode`. See the [iOS guide](iosApp/README.md) for signing, privacy, accessibility and device checks.

## Offline maps and sync

The [mobile asset bundle](mobileAssets/) contains both cities’ route maps, stop lists and fleet snapshots. Android and iOS read these files directly. A fresh checkout can build both apps without a website checkout, a local server or Node.js.

Guest journals work offline. Optional sync includes conflict resolution and collection history. JSON exports preserve local boarding and exit times as `timeOfSighting` and `exitTime`, plus the open ride flag `isOpen`. Older records default to closed. Back up important journals before switching devices.

[Mobile interface notes](docs/MOBILE-UX.md) · [Belgrade coverage](docs/BELGRADE.md) · [Fleet suggestions](docs/FLEET-CATALOG.md) · [Map credits](mobileAssets/README.md#sources)

## Independence and credits

BusLogger is an independent, non-commercial educational and research project. JGSP Novi Sad, NSMART, BusLogic, Grad Beograd, GSP Beograd and Srbijavoz have no affiliation with the project and do not endorse it. Trademarks and source data belong to their respective owners. Respect provider terms and the licenses listed in the source notes. The software is supplied as is, without warranty. Use it at your own risk.

## License

BusLogger’s original source code is available under the [MIT License](LICENSE). Third-party code, data and assets retain their respective licenses and attribution requirements.
