# FuelHere

FuelHere is an Android app for fuel stations and prices, starting with the official open data of the Italian Ministry of Enterprises and Made in Italy (MIMIT) and extending to other European countries with official sources. The interface follows Android’s language settings and is available in English and Italian.

The Italian map, station details, favorites and filters cover parts of phases 1–4 of the [work plan](PLAN.md) (in Italian). The app keeps a copy of the MIMIT station registry and daily prices on the phone and shows every station on an OpenStreetMap map, with the price of the chosen fuel, the brand and, close up, whether it is open as declared. Filters choose the fuel, the service, highways, brands, prices below the average in view or no older than a week. Nearest, Cheapest and Favorites list the stations around the chosen place; each opens its details, opening hours and directions in the phone's maps app.

From a map popup or a station in a list, tap **Check price on MIMIT** to compare the daily price with the latest applicable offer for the selected fuel and service. Portal responses are reused for five minutes. The map and rankings keep using daily data.

Open **Price history** from the map popup or station sheet to choose a period ending today, from a week to two years. FuelHere saves daily MIMIT snapshots for stations whose history you open, whenever the app imports prices. History opens at 90 days. Choosing a period automatically retrieves overlapping [MIMIT archives](https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-archivio-prezzi) and available [daily copies of MIMIT exports](https://github.com/LucaDDDD/benzina-data) for missing dates on unmetered connections. To use mobile data or other metered networks, enable **Download history on metered networks** in the history sheet; this choice is remembered. National files are cached locally (about 50 MB per quarter). To free the space, use **Clear history cache** in the settings; prices already saved for your charts stay. Saved history and cached quarterly and daily archives remain available without enabling metered downloads. The app checks the station on the portal for today and prefers that observation over the daily snapshot. Dashed segments span missing observations and do not enter statistics. The percentage compares the means of available days in consecutive periods of equal length.

## Download

To install and track the signed release with [Obtainium](https://github.com/ImranR98/Obtainium), add `https://github.com/bettisfr/fuelhere` as the app source. Each release includes one APK, `FuelHere.apk`. The debug build is a separate app.

Download the signed [FuelHere APK](https://github.com/bettisfr/fuelhere/releases/latest/download/FuelHere.apk) from GitHub Releases. Android asks you to confirm the installation and later updates. FuelHere checks for a new release when opened, at most once a day.

## Data sources

Stations and prices come from the daily open data of MIMIT’s Osservaprezzi carburanti, published under IODL 2.0. [MIMIT open data](https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti) · [IODL 2.0](https://www.dati.gov.it/iodl/2.0/)

## Build and run

Use JDK 17 and Android SDK Platform 35. The app runs on Android 8.0 (API 26) or later. Set `ANDROID_HOME` to your SDK directory or open the project in Android Studio to configure it.

```sh
./gradlew test :app:assembleDebug
```

The debug build installs as **FuelHere Debug** (`it.fuelhere.app.debug`) and can run beside a release build (`it.fuelhere.app`). To build and install Debug on every connected device and running emulator:

```sh
./gradlew :app:installDebug
```

The app bundles the Roboto typeface. [Roboto](https://github.com/googlefonts/roboto-classic) · [SIL Open Font License](app/src/main/assets/licenses/roboto.txt)

## License

This program is free software: you can redistribute it and/or modify it under the terms of the [GNU General Public License version 3](LICENSE) or, at your option, any later version. The bundled Roboto typeface keeps its own license.
