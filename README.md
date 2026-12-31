<p align="center">
  <img src="docs/logo.png" width="180" alt="FuelHere logo">
</p>

<h1 align="center">FuelHere</h1>

<p align="center"><b>Fuel prices around you, on a map.</b></p>

<p align="center">
  <a href="https://github.com/bettisfr/fuelhere/releases/latest/download/FuelHere.apk"><img src="docs/download.png" width="260" alt="Download the APK"></a>
</p>

<p align="center">
  <sub>Android 8 or later · less than 1 MB · English and Italian · free, no ads, no account</sub>
</p>

<p align="center">
  <img src="docs/screenshots/map.png" width="250" alt="Map of central Rome with the price at each fuel station">
  <img src="docs/screenshots/cheapest.png" width="250" alt="The cheapest stations within 10 km">
  <img src="docs/screenshots/history.png" width="250" alt="Chart of the price at one station over 90 days">
</p>

FuelHere is a small app I make in my spare time and share as it is. If it is useful to you too, help yourself.

## Install

1. [Download the APK](https://github.com/bettisfr/fuelhere/releases/latest/download/FuelHere.apk) on your phone and open it.
2. If Android asks, allow your browser to install apps.
3. That’s it. The app tells you when a new version is out.

Prefer [Obtainium](https://github.com/ImranR98/Obtainium)? Add `https://github.com/bettisfr/fuelhere`. Older versions are in the [releases](https://github.com/bettisfr/fuelhere/releases).

## What it does

- **Map**: every station with its price, coloured from cheap to expensive
- **Nearest and Cheapest**: lists around you or any place you search
- **Filters**: fuel, self-serve or full-serve, brand, highways, recent prices only
- **Station details**: opening hours, directions, and a live price check in Italy
- **Price history**: up to two years for each Italian station
- **Favorites**: the stations you use, always at hand
- **Abroad**: prices for many other European countries on the map

The [guide](docs/guide.md) covers every feature in detail.

## Data

Italian stations and prices are the official open data of the Ministry of Enterprises and Made in Italy (MIMIT). Other countries use the national sources listed in the guide. See [data sources and credits](docs/guide.md#data-sources).

## Feedback

Something wrong, or an idea? [Open an issue](https://github.com/bettisfr/fuelhere/issues/new). For a bug, add your phone model, Android version and app version.

## Build it yourself

You need JDK 17 and Android SDK Platform 35.

```sh
git clone https://github.com/bettisfr/fuelhere.git
cd fuelhere
./gradlew :app:installDebug
```

The debug build installs beside the released app, with its own data. More in the [guide](docs/guide.md#build-and-run).

## The Here apps

<table>
  <tr>
    <td align="center" width="200"><a href="https://github.com/bettisfr/skyhere"><img src="https://raw.githubusercontent.com/bettisfr/skyhere/main/docs/logo.png" width="72" alt=""><br><b>SkyHere</b></a><br><sub>Weather, sky and earthquakes for the place you are in.</sub></td>
    <td align="center" width="200"><a href="https://github.com/bettisfr/tvhere"><img src="https://raw.githubusercontent.com/bettisfr/tvhere/main/docs/logo.png" width="72" alt=""><br><b>TvHere</b></a><br><sub>What is on TV, now and in the coming days.</sub></td>
  </tr>
</table>

## License

[GNU GPL v3](LICENSE) or later. Bundled third-party components keep their own licenses.
