# FuelHere guide

Everything the app does, where its data comes from, and how to build it. For the download and a short overview, see the [README](../README.md).

## Features

The [work plan](../PLAN.md) (in Italian) lists what is done and what comes next. The app keeps a copy of the MIMIT station registry and daily prices on the phone and shows every station on an OpenStreetMap map, with the price of the chosen fuel, the brand and, close up, whether it is open as declared. Filters choose the fuel, the service, highways, brands, prices below the average in view or no older than a week. Nearest, Cheapest and Favorites list the stations around the chosen place; each opens its details, opening hours and directions in the phone's maps app.

From a map popup or a station in a list, tap **Check price on MIMIT** to compare the daily price with the latest applicable offer for the selected fuel and service. Portal responses are reused for five minutes. The map and rankings keep using daily data.

Open **Price history** from the map popup or station sheet to choose a period ending today, from a week to two years. FuelHere saves daily MIMIT snapshots for stations whose history you open, whenever the app imports prices. History opens at 90 days. Choosing a period automatically retrieves overlapping [MIMIT archives](https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-archivio-prezzi) and available [daily copies of MIMIT exports](https://github.com/LucaDDDD/benzina-data) for missing dates on unmetered connections. To use mobile data or other metered networks, enable **Download history on metered networks** in the history sheet; this choice is remembered. National files are cached locally (about 50 MB per quarter). To free the space, use **Clear history cache** in the settings; prices already saved for your charts stay. Saved history and cached quarterly and daily archives remain available without enabling metered downloads. The app checks the station on the portal for today and prefers that observation over the daily snapshot. Dashed segments span missing observations and do not enter statistics. The percentage compares the means of available days in consecutive periods of equal length.

## Data sources

Stations and prices come from the daily open data of MIMIT’s Osservaprezzi carburanti, published under IODL 2.0. [MIMIT open data](https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti) · [IODL 2.0](https://www.dati.gov.it/iodl/2.0/)

Prices abroad appear on the map and come from:

- France: Prix des carburants, Open Licence 2.0
- Denmark: OK Danmark
- Romania: PretCarburant.ro, CC BY 4.0
- Spain: MITECO Geoportal
- Portugal: DGEG
- United Kingdom: Fuel Finder via Cheap Fuel Near Me. Contains public sector information licensed under the Open Government Licence v3.0
- Slovenia: goriva.si, the official fuel price portal, via Pumperly
- Other European countries: Pumperly and its data sources

The app links to each source in **Settings → Credits**. The map is from [OpenStreetMap](https://www.openstreetmap.org/copyright). Place search uses Open-Meteo and GeoNames.

## Build and run

Use JDK 17 and Android SDK Platform 35. The app runs on Android 8.0 (API 26) or later. Set `ANDROID_HOME` to your SDK directory or open the project in Android Studio to configure it.

```sh
./gradlew test :app:assembleDebug
```

The debug build installs as **FuelHere Debug** (`it.fuelhere.app.debug`) and can run beside a release build (`it.fuelhere.app`). To build and install Debug on every connected device and running emulator:

```sh
./gradlew :app:installDebug
```

The app bundles the Roboto typeface. [Roboto](https://github.com/googlefonts/roboto-classic) · [SIL Open Font License](../app/src/main/assets/licenses/roboto.txt)
