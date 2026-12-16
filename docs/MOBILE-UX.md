# Mobile UX review

13 December 2026 · Bus Logger

This review covers the Compose and SwiftUI source, mobile web styles and 390 px browser captures of Logbook, Routes and the Belgrade guide. These are expert observations. No participant study was performed.

## Log details · 14 December 2026

Android and iOS use the [same three levels as the web app](https://github.com/milosvuksan/buslogger/blob/main/README.md#log-details) in onboarding, registration and Settings. New logs default to Recommended. The Logbook opens in Entries with direct editing. By vehicle keeps the separate history view.

The 360 × 725 dp Android emulator checks covered offline line-only entries in both cities, a number-only save with the keyboard open, a BG Voz corridor without a marking, and editing a Detailed trip after choosing Minimum. Its two stops and both times survived the edit. Registration was checked without creating a live account. Repeat these checks on iOS with Xcode and VoiceOver before release.

## Accessibility review · 14 December 2026

- [ChoicePicker.kt:53](../app/src/main/java/com/losmi/findmybus/ui/screens/ChoicePicker.kt#L53) gives long Android collection names room to wrap. Search matches words in the title and details, and selection uses the original record even when several names share a prefix. The list opens at the selected item.
- [JournalEntryDialogs.kt:295](../app/src/main/java/com/losmi/findmybus/ui/screens/JournalEntryDialogs.kt#L295) makes recent vehicles searchable beyond the original six suggestions. Logbook filters scroll with the content to leave room for entries on compact displays.
- [ChoiceField.swift:23](../iosApp/Sources/UI/ChoiceField.swift#L23) keeps short choices inline when they fit. Long lists, accessibility text sizes and VoiceOver use a searchable sheet with selection and focus restoration. Collection details distinguish the networks.
- [Sheets.swift:683](../iosApp/Sources/UI/Sheets.swift#L683) returns VoiceOver focus to the map or list control that opened the station chooser. See the [iOS device checklist](../iosApp/README.md#accessibility-checks-on-ios) for the remaining interactive checks.
- The [shared map](https://github.com/milosvuksan/buslogger/blob/main/docs/WEB-UX.md#accessibility-review--14-december-2026) includes a direct route from search to stops and preserves the selected stop across list expansion.

## Changes in this build

- **Recognize a vehicle while logging.** Both native forms use a public model and size catalog per city. A reviewed vehicle match can fill the operator and model. A model supplies its size only when the applicable records agree. Explicit edits and recorded history take precedence over new suggestions. Unknown vehicles remain editable. The size breakdown reflects the saved labels, including previous values, and excludes trains and trams.
- **Remember an unlisted model.** In [Android](../app/src/main/java/com/losmi/findmybus/ui/screens/JournalEntryDialogs.kt), type a name and use **Add to my city models**. In [iOS](../iosApp/Sources/UI/Sheets.swift), use **Add a personal model**. A personal preset is saved immediately and can be removed later in Settings. These additions belong to the user's selected city and stay separate from the public directory.
- **Keep working offline.** The [shared catalog client](../shared/src/commonMain/kotlin/com/losmi/findmybus/transit/TransitCatalog.kt) uses a validated SQLite snapshot or bundled catalog, then checks the enabled cities for updates. Each city's settings show the fleet version, update status and retry action. A failed response leaves the previous snapshot in place.
- **Distinguish cities and directions.** Android’s station list now prioritizes the entry's line, reuses an existing direction when valid, supports direction search by line or destination, and shows the terminus. Both clients explain approximate Belgrade stops. A settings hint distinguishes hiding a city locally from changing public visibility.
- **Make controls easier to use.** Selected pills expose selection state and provide at least 48 dp height on Android and 44 pt on iOS. Android's bottom tabs announce their role and selection without repeating the icon label. SwiftUI's preset removal hit area now measures 44 pt square.

## Selected improvements

- **Quick entry on Android.** The editor fills the screen, keeps Save at the top and shows a compact vehicle summary. Expand the timing section to change the date, boarding time or exit time. Switching from a bus to BG Voz asks for confirmation and clears the bus number so it cannot become a train marking.
- **Review and reset.** Android and iOS identify the source of model and size values, including saved entries, personal choices, history and fleet data. Reset one field at a time. An explicit size stays in place when the model is reset.
- **Restore a personal model.** Settings offers Undo for the most recent removal and names the city and model. Restoring checks the account, original city and current presets. It leaves saved journeys alone. On iOS the action lasts eight seconds, extended to 25 seconds with VoiceOver or Switch Control.
- **Keep the selected stop in reach.** The shared Routes map keeps the stop name and boarding action together when scrolling through connections. See the [web checks](https://github.com/milosvuksan/buslogger/blob/main/docs/WEB-UX.md#verification) for viewport coverage.

## Original priorities and acceptance checks

| Priority | Observed friction | Recommended next change and acceptance check |
| --- | --- | --- |
| High | The mobile web Logbook had two add buttons. The extra floating button has been removed. In the 390 px capture the floating one covered a date at the lower right. | Keep one reachable primary action and ensure it never covers a focused row or metadata. Check the last two cards and keyboard focus at 320 and 390 px. See [web review](https://github.com/milosvuksan/buslogger/blob/main/docs/WEB-UX.md). |
| High | The Android [entry dialog](../app/src/main/java/com/losmi/findmybus/ui/screens/JournalEntryDialogs.kt) combines city, mode, collection, entry type, operator, vehicle, line, dates and stops in one scrolling dialog. A keyboard leaves little room to compare the selected vehicle and station. | Test a full-height editor with a persistent Save action, a compact vehicle summary and optional timing details below. A returning user should be able to record a simple bus trip by entering its number and saving without scrolling. Confirm rail can still be saved with no marking. |
| High | Editing a previous model or manually setting a size should remain predictable when an update arrives. A historical model, vehicle-specific observation and personal preset can share a label. | Identify the origin of the active suggestion next to the model. Offer a reset-to-suggestion action after a manual correction. Test against an update that changes size while an entry is open. The user's explicit size and prior journals must remain unchanged. |
| Medium | Android's [collection choices](../app/src/main/java/com/losmi/findmybus/ui/screens/NetworkControls.kt) and SwiftUI's [recent vehicles](../iosApp/Sources/UI/Sheets.swift) use horizontal rows. Long names and accessibility font sizes can hide the selected option. | Scroll the selected chip into view on return, switch to a searchable list for long choices, and check that focus survives an orientation change. Test six collections with duplicate prefixes at 200% font scale. |
| Medium | The mobile web map shares a short viewport with a long connection list, status messages and navigation. Expanding a transfer hub can push the boarding action several screenfuls away. | Keep a compact selected-stop heading and a persistent **Board here** action above the safe area. Verify location denial, landscape and keyboard-open layouts in [the shared map](../web/public/network/network.css). |
| Medium | The [city guides](https://github.com/milosvuksan/buslogger/blob/main/app/components/CityHubs.tsx) fit a 390 px view, but a separate destination would make mobile navigation crowded. | Keep discoverable links inside Routes and Community. Check that opening a guide for a hidden city never changes personal defaults and that Back restores the previous route search. |
| Medium | Personal model deletion in Settings takes effect immediately on both native clients. | Add a short Undo action naming the city and model. Check that it restores the preset exactly once after sync and does not edit old journeys. |

## Verification

The Kotlin and Android tests include three [fleet tests](../shared/src/androidUnitTest/kotlin/com/losmi/findmybus/cloud/FleetCatalogTest.kt). They cover the real Ktor route against a temporary local HTTP fixture, cache persistence and rejection of wrong-city or incomplete updates, ambiguous operators, new size labels, personal model de-duplication and both packaged snapshots. The debug APK contains all 13 shared network assets byte for byte. Android lint reported 0 errors and 53 warnings.

On the Android emulator a returning user entered `93006` and saved with the keyboard open without scrolling. Additional checks covered recent history, a manual model, expanded timing, deletion and Undo. Switching from `93006` to BG Voz and saving without a train marking produced one log and zero unique vehicles. Independent reset controls were added after the emulator pass and checked separately in unit tests.

The shared Kotlin iOS simulator target compiled. All 18 Swift files parsed using a Swift grammar. This Linux environment cannot build or launch SwiftUI. A disposable, read-only Android emulator with network access disabled exercised the Belgrade guest workflow. Vehicle 93006 filled GSP, Solaris Urbino 18 and Double. An inline personal model and a manually chosen Single size survived a process restart. Searching the picker in a fresh entry found the personal model. Settings showed the bundled fleet version and offline fallback. This device check did not use a signed-in account or a live backend.

The compact Android pass used a 320 × 568 dp emulator and 200% font scale. Six collections had the same prefix. Searching by suffix, rotating to landscape, submitting the search and choosing a result preserved the selection when the list reopened. The [picker tests](../app/src/test/java/com/losmi/findmybus/ui/screens/ChoicePickerTest.kt) exercise Serbian Latin and Cyrillic search, duplicate numbers across operators and distinct line choices.

The 14 December build passed 18 Android and 68 shared tests. The emulator kept the garage number and Save visible above the keyboard after rotation. In short landscape windows, press the keyboard’s Search key to reveal collection results when the keyboard fills the rest of the screen.

TalkBack focus reached the Logbook heading on the emulator. Spoken output and full traversal still need testing, along with VoiceOver and SwiftUI on iOS. On each device, try the same garage number in both cities, add a personal model offline, retry a failed refresh, return online and check that the model appears only in the appropriate private picker.
