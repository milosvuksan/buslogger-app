# iOS Host

This folder contains a SwiftUI host scaffold for the Kotlin Multiplatform `shared` module.

## Generate the Xcode project on macOS

1. Install XcodeGen: `brew install xcodegen`
2. From `iosApp/`, run: `xcodegen generate`
3. Open `FindMyBusIOS.xcodeproj` in Xcode.
4. Build and run the `FindMyBusIOS` scheme.

The project spec includes a pre-build phase that runs:

```sh
./gradlew :shared:embedAndSignAppleFrameworkForXcode
```

That keeps the SwiftUI app linked against the latest Kotlin framework from `shared`.
