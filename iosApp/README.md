# BusLogger · iOS

The SwiftUI client uses the [shared Kotlin framework](../shared/) and bundles maps for both cities. The minimum deployment target is iOS 16.

[Setup](#generate-the-xcode-project-on-macos) · [Archive](#archive-checks) · [Offline maps](#offline-maps-and-station-selection) · [Accessibility](#accessibility-checks-on-ios)

Copy `.env.example` to `.env` in the repository root if you have not configured the public HTTPS endpoint yet.

## Generate the Xcode project on macOS

1. Install XcodeGen: `brew install xcodegen`
2. From the repository root, run: `./iosApp/generate-project.sh`
3. Open `BusLogger.xcodeproj` in Xcode.
4. Build and run the `BusLogger` scheme.

The project spec includes a pre-build phase that runs:

```sh
./gradlew :shared:embedAndSignAppleFrameworkForXcode
```

That keeps the SwiftUI app linked against the latest Kotlin framework from `shared`.

## Archive checks

Generate the project again before archiving. Check that the Gradle phase runs
in Release with the [Kotlin direct integration settings](https://kotlinlang.org/docs/multiplatform/multiplatform-direct-integration.html).
Confirm the signing team and build number in Xcode. Inspect the archived
app for the `network` folder and `PrivacyInfo.xcprivacy` at the bundle root.
The manifest declares [CA92.1](https://developer.apple.com/documentation/bundleresources/app-privacy-configuration/nsprivacyaccessedapitypes/nsprivacyaccessedapitypereasons)
for this app’s own user defaults, including appearance, the remembered Routes city, the
sync device ID and legacy journal migration. Review Xcode’s privacy report
and validate the archive for any additional SDK requirements before uploading.

## Offline maps and station selection

Run XcodeGen again after updating the project specification. The app bundles
`../mobileAssets/network` as a folder so the map scripts, route data and station
list work without a connection. The editor's list also checks the catalog server
for newer stations when available.

On a simulator or device, open Logbook and create or edit an entry.

1. Deny location, enter line 4A and tap **Boarded at**. Choose a stop and
   confirm it. The editor should retain the line and the selected stop number.
2. Open **Exited at**. Pick a second stop and cancel. Reopen it and confirm.
   The boarding selection should remain unchanged in both cases.
3. For a sighting, use **Seen at**. Use **Search list** to search without
   requesting location. Check that an existing station can be cleared.
4. Allow location and simulate a position in Novi Sad. Open the picker and
   check that nearby stops are visible. Check **Routes** separately. **Board
   here** should start an entry, while the editor map only sets its own field.

The editor and map use one-time foreground location fixes. The five closest
stops come from the bundled catalog. Choosing a line filters by its routes
before sorting by distance. Coordinates stay on the device. Only selected
stations are saved to the journal.

### Starting and closing logs

1. In airplane mode simulate a position near a Novi Sad interchange. Start a
   new ride in Recommended or Detailed. Verify that the nearest stops appear
   in distance order. Try
   **4**, then **4A** and an unknown line, then clear the line. Check that
   suggestions update without changing the chosen station. Search and the map
   should work if location is unavailable.
2. Start a log with **Keep log open** enabled. Quit and reopen on another tab.
   Simulate a location closer to a different stop and select **Close log**.
   Verify the current exit time and nearby stops on the saved line. Choose a
   stop and cancel. Confirm that the open entry still has no exit.
3. Repeat and select **Save exit**. Confirm one entry with its original ID,
   boarding time and station, the new exit, and no open log bar. Try crossing
   midnight and check that **Exit next day** starts unchecked for a ride boarded
   yesterday with an earlier exit clock. Confirm it to include the duration.
4. Start two logs in different collections. Choose **Keep both open**.
   Use the **Close log** menu outside Overview to
   choose one. Confirm the other remains open after sync and relaunch. Switch
   accounts and ensure the bar only shows the current account's open rides.
5. Save a sighting, a past ride, a ride with a completed exit, and a ride with
   **Keep log open** turned off. None should appear in the bar. Import an older
   entry with only boarding time and check that editing it leaves it closed.

### Direction and exit picker checks

Run with the bundled catalog in airplane mode, then repeat after a catalog refresh.

1. In Novi Sad, enter **4** and open **Boarded at → Search list**. Search
   for Kralja Petra. The two Bulevar Oslobođenja stops have codes **0538B**
   (4A) and **0509A** (4B). Check that the route names identify opposite
   directions. Choose 4A explicitly and search by code. Exit choices should
   retain the unverified catalog order without an **After boarding** section.
2. In Belgrade, choose bus **95** toward Borča 3. Board at Blok 62 (1270).
   The exit list starts at Blok 63 (1268). Earlier stops remain selectable.
   Switch directions or choose **All stations** to remove that ranking.
   Try **860Š**, BG Voz and an older catalog selection. None should rank exits.
3. On Belgrade line **15**, code **333** occurs at route stops 1 and 38.
   Board at the first occurrence and search for 333 when exiting. The later
   occurrence should come first. Save, reopen and check both stop numbers.
4. With **Minimum** detail, use **Board here** in Routes and verify the station
   is visible. Changing the line must leave the original selection intact.
   Confirm that an ordinary quick entry still saves without selecting a stop.

## Two-city release checks

Regenerate the project before testing. The existing folder resource now includes
`belgrade.html`, the Belgrade selector, line list and map, plus `fleet.json`.

1. Start with an old guest database. Check that its entries remain Novi Sad
   buses. On a fresh install try each city choice. Enable both, set different
   default collections, then add an entry from Overview and from each map.
2. Create a mixed collection. Log garage 1000 in each city and verify Logbook,
   Stats and history suggestions keep them separate. In Belgrade, compare
   GSP 3006 and 93006 and confirm they group together. Enter П22529 and P22529.
3. Choose tram, trolleybus, minibus and electric bus. Confirm model choices
   change with mode and custom Belgrade presets stay out of Novi Sad. For BG
   Voz enter a corridor and service number without a train marking and confirm
   there is no phantom vehicle.
4. Check 860S and 860Š stay distinct. Select a repeated stop by occurrence.
   Cancel a city change, then confirm it. Only confirmation should clear
   incompatible station and vehicle fields. Neither city should send a request for vehicles at a station.
5. Reassign selected old entries in Logbook. Review which stations will be
   cleared, cancel once, then confirm. Disable Belgrade, edit a Novi Sad entry,
   relaunch, enable both and confirm all other entries survived. Verify a
   JSON export and import preserve city, operator, service and station fields.
6. Repeat after sign-in, sync and a history restore. Check city defaults and
   custom presets independently across accounts. Inspect station versions
   in Settings both online and in airplane mode.
7. Sign into a verified test account and open Public sharing. Check that
   changing local cities leaves sharing untouched. Require a valid username
   and at least one shared city when public. Save only Novi Sad, then only
   Belgrade and check the public web profile, recent entries and rankings.
   Check that the existing bio and display name survive. Make the profile
   private again and switch accounts. A failed load must not allow saving.

## Accessibility checks on iOS

1. On a compact device, enable the largest accessibility text size, rotate
   during city setup and verify every action remains reachable. Check long
   garage numbers, dates, models and station names in Overview and Logbook.
2. Create six collections with the same prefix and distinct endings. Select
   the last one, rotate, search by suffix and clear the search. Confirm the
   current collection remains selected. Repeat with six recent vehicles and
   check that suggestions stay within the active city and mode.
3. With VoiceOver, navigate by headings, inspect the selected choice, cancel
   and reopen the list. Confirm focus returns to the originating control.
   Check that each boarding and exit action announces the correct field.
4. Refresh models while editing. Check that a manual size remains fixed and
   resetting the model leaves that size alone. Delete a personal model, change
   the preset city, then undo. The original city should regain one copy.

## Log details checks

1. Try Minimum, Recommended and Detailed at onboarding, registration and in
   Settings. Reopen each account and inspect its own selection. Older settings
   without a preference should start at Recommended.
2. With location permission undecided, start a new ride in Minimum. Check
   that line, model and size are visible. No boarding stop, nearby list or
   location prompt should appear. Switch to a sighting and verify the same
   for **Seen at**. Reveal **Time and stop** or **Times and stops** to choose
   a station. In fresh drafts save a line alone twice, then use **Add garage
   number** to save only a garage number. Recommended shows both the number
   and station fields initially. Check exported rides for a boarding clock
   and the open flag. Clear the time and check that the ride saves closed.
3. In Detailed review the visible initial time, add an overnight exit and both
   stops, then edit under Minimum. Check that every value survives the edit.
   Confirm a map-selected boarding stop remains visible under every level.
4. Under Entries open either repeated line-only entry directly. By vehicle
   must keep both separate. Open a numbered vehicle and edit one history row.
   Check that neither editing nor filtering affects other logs.
   Delete a sighting, tap **Undo** and check that it returns once to the
   original collection. Switching accounts must dismiss the Undo action.
5. For BG Voz accept a corridor or a marking, reject a new service-only log
   and allow editing an older service-only entry without fabricating a number.
6. Try 50 and 51 characters for line and vehicle numbers, 300 and 301 for
   the line name, and 200 and 201 for collection name, operator and service
   number. Overlong drafts should remain editable with a visible warning.

## Overview and Stats checks

1. On a compact phone and at large Dynamic Type sizes, switch themes with
   the sun or moon button. Verify the selection under **Dark mode** in
   Settings and after relaunch. Check all four tabs and the central add button.
2. From Overview, use **Repeat commute**. Confirm the new draft retains the
   selected line and boarding stop, starts now and leaves the vehicle blank.
   Cancel and confirm the original is unchanged.
3. Start a second ride with a first ride in progress. Cancel once, then
   transfer. Only the selected ride should close, at the new boarding time.
   For a 23:55 start and a 00:10 transfer the next day, check that the
   transfer option is hidden. Close the original ride separately and confirm
   **Exit next day** to add 15 minutes to the original boarding date.
   When a route diagram is available, choose an exit
   on the map and confirm that saving still requires **Save exit**.
4. In Stats check the most ridden line, busiest month and weekday, median
   duration and popular station pairs against synthetic rides. Open a ranked
   vehicle and edit one entry. Open a sighting and test both canceling and
   confirming **Delete sighting**.
