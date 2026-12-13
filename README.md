# FuelHere

FuelHere is an Android app for fuel stations and prices, starting with the official open data of the Italian Ministry of Enterprises and Made in Italy (MIMIT) and extending to other European countries with official sources. The interface follows Android’s language settings and is available in English and Italian.

Status: phase 0 of the [feasibility study and work plan](PLAN.md) (in Italian). The app starts, finds the phone’s location, and has its tabs, settings, themes, languages, and GitHub update checks in place. Station data and the map come next.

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
