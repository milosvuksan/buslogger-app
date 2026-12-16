# Offline resources for Android and iOS

Both apps ship the [network](network/) folder. Android packages its contents as assets. XcodeGen copies the folder into the iOS bundle as `network`. Keep relative paths and case intact.

| Files | Mobile use |
| --- | --- |
| `index.html`, `belgrade.html`, `network.css`, `network.js`, `picker.js` | Local route diagrams and station selection in Android WebView and iOS WKWebView |
| `catalog.js`, `belgrade/catalog.js` | Offline geometry and stop order |
| `stations.json`, `belgrade/stations.json`, `belgrade/lines.json` | Native station search, nearby suggestions and line choices |
| `fleet.json`, `fleet-*.json` | Vehicle identities and model suggestions |

After refreshing these files, run the app and shared unit tests. Check Routes and both station pickers with connectivity disabled. Regenerate the iOS project after changing its resource list.

## Sources

- **Novi Sad** uses the [reviewed route and station catalog](https://github.com/milosvuksan/buslogger-web/tree/main/transit) derived from JGSP and NSmart data. Stop codes are provider identifiers.
- **Belgrade** uses Grad Beograd, Sekretarijat za javni prevoz [urban](https://data.gov.rs/sr/datasets/gradski-javni-prevoz-u-beogradu-gtfs/) and [suburban](https://data.gov.rs/sr/datasets/prigradski-javni-prevoz-u-u-beogradu-gtfs/) GTFS feeds dated 5 November 2026 under the [Serbian Open Data License](https://data.gov.rs/sr/terms/). See [coverage and limitations](../docs/BELGRADE.md).
- **Supplemental coordinates** © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). The [derived station points](belgrade-points.csv) are distributed under [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Labels were transliterated and points rounded and matched to stops. See the [source inventory](https://github.com/milosvuksan/buslogger-web/tree/main/transit/belgrade) for details.
