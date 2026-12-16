# BusLogger · Mobile

**A personal transit journal for Novi Sad and Belgrade.** Record the bus you spotted, the ride you took, or a whole year of commutes. Browse routes and stations offline. Sign in only if you want to sync.

[Android](#android) · [iOS](#ios) · [How to log a ride](#on-the-bus) · [Web app and backend](https://github.com/milosvuksan/buslogger) · [Project page](https://losmi.rs/projects/app/fmb)

| Platform | Interface | Minimum version |
| --- | --- | --- |
| [Android](app/) | Kotlin and Jetpack Compose | Android 7.0 · API 24 |
| [iPhone and iPad](iosApp/) | SwiftUI and XcodeGen | iOS 16 |
| [Shared core](shared/) | Kotlin Multiplatform and SQLDelight | Used by both clients |

## On the bus

1. **Choose your network.** Use Novi Sad, Belgrade or both. Existing journals start in Novi Sad. Enable a second city under **Settings → Transport networks**.
2. **Start a ride.** Enter a line or vehicle number. Choose a stop on the map, search for it, or allow a single foreground location fix. The app filters by line before suggesting up to five nearby stations. Coordinates stay on the device.
3. **Get off.** Choose **Close log**, check the exit time and optionally select an exit stop. The app updates the original entry. For a completed trip, enter both times together. A sighting never starts a ride.
4. **Review your travel.** Compare lines and vehicles by frequency or time on board. Vehicles are grouped by city, mode and operator. An unnumbered BG Voz trip counts toward travel time without adding a vehicle.

Stats use local clock times. Weeks start Monday. A ride from 23:55 to 00:10 counts as 15 minutes on the boarding date after you confirm **Exit next day**. Trips with missing or equal times only count toward frequency. Older entries can be classified in Logbook.

## Build the apps

Clone the repository and copy the public endpoint template once. Both builds read `POCKETBASE_URL` from the root `.env`. Use your own HTTPS endpoint for development against a separate server. The URL is embedded in the apps. Keep credentials out of it.

```sh
git clone https://github.com/milosvuksan/FindMyBusApp.git
cd FindMyBusApp
cp -n .env.example .env
```

### Android

Install Android SDK Platform 36 and configure the SDK in Android Studio or through `ANDROID_HOME`. Use the included Gradle wrapper.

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

## Data and sync

Both builds package [the same offline maps and fleet snapshots](web/public/network/). The folder name is part of the mobile build configuration. No Node installation is required to build the apps.

- [Novi Sad catalog](transit/README.md) · [Belgrade coverage and attribution](docs/BELGRADE.md) · [Fleet sources](docs/FLEET-CATALOG.md)
- [Mobile interface notes](docs/MOBILE-UX.md) · [Interactive design preview](https://github.com/milosvuksan/buslogger/tree/main/prototype)
- [Current web source and combined PocketBase backend](https://github.com/milosvuksan/buslogger) · [Server rollout](https://github.com/milosvuksan/buslogger/blob/main/docs/PRODUCTION.md)

Guest journals work offline. Optional sync includes conflict resolution and collection history. JSON exports preserve local boarding and exit times as `timeOfSighting` and `exitTime`, plus the open ride flag `isOpen`. Older records default to closed. Back up important journals before switching devices.

Check the pinned transit data with Python 3.

```sh
python3 transit/catalog.py validate
python3 -m unittest discover -s transit/tests
```

## Independence and credits

BusLogger is an independent, non-commercial educational and research project. JGSP Novi Sad, NSMART, BusLogic, Grad Beograd, GSP Beograd and Srbijavoz have no affiliation with the project and do not endorse it. Trademarks and source data belong to their respective owners. Respect provider terms and the licenses listed in the source notes. The software is supplied as is, without warranty. Use it at your own risk.
