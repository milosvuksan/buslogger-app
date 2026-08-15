## Find My Bus

## Disclaimer

This project is an independent, non-commercial open-source initiative developed for **educational and research purposes** only. 

* **No Affiliation:** This project is not affiliated with, authorized, maintained, sponsored, or endorsed by JGSP Novi Sad, NSMART, BusLogic, or any of their affiliates or subsidiaries.
* **Data Ownership:** All trademarks, service marks, and transit data remain the property of their respective owners. 
* **Use at Your Own Risk:** This software is provided "as is," without warranty of any kind. The developer is not responsible for any consequences resulting from the use of this software, including but not limited to service interruptions or account suspensions by the data provider.
* **Compliance:** Users are encouraged to respect the official Terms of Service of the transit provider.


I built this app as a way to automate and make my bus journaling easier. 

This app uses the NSmart API to find all the buses currently driving, allowing the user to check what buses are on each line or where a specific garage number is. 

The user can also log every bus they've been in or seen using the journal feature.

## Platforms

- `app/`: Android application
- `shared/`: Kotlin Multiplatform shared models, serializers, and analytics
- `iosApp/`: SwiftUI iOS host scaffold generated through XcodeGen on macOS

## iOS setup

On a Mac:

1. Install XcodeGen: `brew install xcodegen`
2. Run `./iosApp/generate-project.sh`
3. Open `iosApp/FindMyBusIOS.xcodeproj`
4. Build the `FindMyBusIOS` scheme in Xcode

The generated Xcode project runs `:shared:embedAndSignAppleFrameworkForXcode` before each build so the SwiftUI app uses the current Kotlin framework.

## Optional cloud sync

The app includes an offline-first PocketBase sync layer with email accounts, conflict handling, and whole-journal version history. Guest mode remains fully usable. Both platform builds read the public endpoint from the root `.env` file.

- Set `POCKETBASE_URL` in `.env`; it is a public endpoint, not a credential.
- Build Android normally with `./gradlew :app:assembleDebug`.
- Generate the iOS project with `./iosApp/generate-project.sh`; it exports `.env` for XcodeGen and places the same URL into the processed Info.plist.
- Never commit `pb_data`, PocketBase binaries, encryption keys, SMTP credentials, or object-storage credentials.

To learn more about the app visit https://losmi.rs/projects/app/fmb
