<div align="center">
  <img src="docs/images/icone.png" width="104" alt="Idfmium icon">
  <h1>Idfmium</h1>
  <p><b>Public transport for all of Île-de-France, live, in a free and open Android app.</b><br>Bus, metro, RER, train, tram, cable car, night bus. And the rest of France too.</p>
  <p><a href="https://github.com/joynix28/idfmium/releases/latest"><b>Download the APK</b></a> · <a href="#the-key-you-need">Add your key</a> · <a href="README.md">Français</a> · <a href="NOTICE.md">Sources and licences</a></p>
</div>

> [!IMPORTANT]
> **You must add your Île-de-France Mobilités key, or almost nothing works.** It is free, and the app walks you through it the first time you open it. Without it there are no official live times, no official trips and no traffic state: only a fallback service remains. The “Later” button lets you look around first.

## What it does

**Get there.** Door to door, from an address, a stop, a shop, a school or a point on the map. Every trip is drawn like a line map: the bus, train or metro in the colour of its line, the minutes on foot, the platform, the right carriage, the exit to take.

**Be guided.** Guidance always starts: with or without location, with or without a network, and underground. It speaks, vibrates, shows the next stops, tells you when to get off, and warns you about a delay or a cancellation. The current step stays visible on the lock screen.

**Wait less.** Every departure from a stop, and your station's own screen, full size: time, platform, delay, stops served.

**See the network.** The state of each line, works to come, broken lifts, maps and timetables. A map made for transport, with every line and moving vehicles.

**Stop thinking about it.** Idfmium checks your trips for you, every morning or every two hours, and tells you when to leave and what has changed.


### Widgets

Eight families (trip, countdown, departures, station screen, one line, traffic, search, places) and eleven looks: eighty-eight widgets. Place as many as you want, each with its own trip, stop, line or direction. A button refreshes them without opening the app.


### For everyone

- **Simple mode**: large text, strong contrast, essentials only. Text goes up to 175%, on top of the phone's own setting.
- **Wheelchair**: accessible trips, and broken lifts reported.
- **Search that understands**: “mureau”, “chatlet” or “bone nouvelle” find the right stop, even offline.
- **Optional assistant**: “I need to be at Nation at 9 tomorrow, no bus”. It understands the sentence; times always come from the transport services, never from the AI.
- Light, dark or black theme, your wallpaper's colours, French and English.

## The key you need

Idfmium has no server. Your phone talks directly to the transport services, with your personal key.

1. Create a free account on [prim.iledefrance-mobilites.fr](https://prim.iledefrance-mobilites.fr) (in French).
2. In your account, open **Mes jetons d'authentification**, then generate a token.
3. Paste it into the app, when you first open it or in **More, Access keys**. It is checked at once.

| Key | What it brings | |
|---|---|---|
| [Île-de-France Mobilités](https://prim.iledefrance-mobilites.fr) | Live times, trips, traffic, vehicles | **Required** |
| [SNCF](https://numerique.sncf.com/startup/api/token-developpeur/) | Trains in the rest of France, when Transitous finds nothing | Optional |
| [Gemini](https://aistudio.google.com/apikey) | The assistant and search with Google Maps | Optional |

Keys are encrypted by the phone and only go to the service they belong to. The APK published here contains none: the automatic build checks this before every release.

## Install

Take the APK from [Releases](https://github.com/joynix28/idfmium/releases/latest) and open it on your phone. Android 9 or later. Every version is opened on simulated phones, from Android 9 to Android 17, before it is published.

## Good to know

- **Times say where they come from.** Green waves mark a departure announced live. A scheduled time stays grey, and a time kept from offline shows its age.
- **Vehicle positions are estimated** from their live times: the networks do not publish GPS positions.
- **The carriage to board** is known for the metro and part of the RER, not for buses or most trains.
- **Outside Île-de-France**, quality depends on what each network publishes.
- **One key allows 1,000 requests a day** to each Île-de-France Mobilités service. The app keeps count and slows down by itself when few are left.

## Privacy

No account, no ads, no tracking. Your places, trips and settings stay on the phone. Your location only goes to the service that computes a trip, when you ask for one. Nothing goes to Google unless you turn AI on.

## Build

You need JDK 21 and the Android SDK.

```sh
./gradlew :app:assembleRelease
```

To make yourself a version with your keys already inside, keep them in a file **outside the repository**:

```json
{ "PRIM_KEY": "…", "SNCF_KEY": "…", "GEMINI_KEY": "…" }
```

```sh
./gradlew :app:assembleRelease -Pprive=/path/outside/the/repo/keys.json
```

It installs beside the public version, as “Idfmium privé”. Do not share it: anyone can read the keys inside an APK.

<details>
<summary>How it is made</summary>

Kotlin and Jetpack Compose, MapLibre for the map, and nothing else at run time but the Android and Kotlin libraries.

| Folder | Content |
|---|---|
| `app/src/main/kotlin/…/core` | Models, geography, stop search, guidance. No Android, and tested. |
| `…/net`, `…/data` | The services used, trip ranking, embedded data |
| `…/ui/kit`, `…/ui/view` | The drawing: trip strip, vehicles, line badges, screens |
| `…/ui/screen`, `…/ui/map` | What links the screens to the phone, and the map |
| `…/guide`, `…/notify`, `…/widget` | Background guidance, watched trips, widgets |
| `tools/apercu` | Draws the screens as pictures on a computer, without a phone |
| `tools/donnees`, `tools/carte` | Rebuild the embedded data and the map styles |
| `tools/appareil` | Opens and tours the app on a simulated phone |

</details>

## Licence

[MIT](LICENSE): use, change, share, sell, as long as you credit **joynix28** and keep the licence text. Data and libraries have their own licences, all listed in [NOTICE.md](NOTICE.md).

Idfmium is not affiliated with Île-de-France Mobilités, RATP, SNCF or Citymapper.
