# FuelHere

FuelHere is an Android app for fuel stations and prices, starting with the official open data of the Italian Ministry of Enterprises and Made in Italy (MIMIT) and extending to other European countries with official sources. The interface follows Android’s language settings and is available in English and Italian.

Status: phase 2 of the [feasibility study and work plan](PLAN.md) (in Italian). The app keeps a copy of the MIMIT station registry and daily prices on the phone, downloading the files only when MIMIT publishes new ones, and shows every station on an OpenStreetMap map: each marker gives the price of the chosen fuel (self service, attended or the lowest of the two), colored from cheapest to priciest among the stations in view, above the station’s brand. Far from the ground, stations are grouped with their lowest price. The nearby list comes next.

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

This program is free software: you can redistribute it and/or modify it under the terms of the [GNU General Public License version 3](LICENSE) or, at your option, any later version. The bundled Roboto typeface keeps its own licence.
