[Português (Brasil)](README.md) · [English](README.en.md)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark.en.svg">
  <img alt="KrunchyTV v0.9.17. A Crunchyroll client for Google TV and Android TV." src="assets/banner-light.en.svg" width="100%">
</picture>

# <img src="assets/logo.svg" width="36" height="36" alt=""> KrunchyTV

![Version 0.9.17](assets/badge-version.svg) ![License Apache-2.0](assets/badge-license.svg) ![Projeto Brasileiro Open-Source](assets/badge-brasil.svg)

A Crunchyroll client for Google TV and Android TV: browse the catalog, manage profiles, and watch episodes in the built-in player. Your session is stored on the device, encrypted. The interface is in Brazilian Portuguese for now.

### KrunchyTV on TV

The images below are real TV captures from v0.9.14 using a test profile. The Player image is an app render with sample data.

<p align="center"><img src="docs/telas/01-inicio.jpg" alt="KrunchyTV home screen" width="48%"></p>

<p align="center"><img src="docs/telas/04-anime-episodios.jpg" alt="Anime page and episodes" width="48%"> <img src="docs/telas/15-player-controles.jpg" alt="Player controls, rendered with sample data" width="48%"></p>

<p align="center"><img src="docs/telas/06-buscar.jpg" alt="Anime search" width="48%"></p>

<p align="center"><a href="docs/telas/README.md"><picture><source media="(prefers-color-scheme: dark)" srcset="assets/botao-galeria-dark.svg"><img src="assets/botao-galeria-light.svg" alt="See all 17 screens: real TV captures and sample data renders for Profiles and Player" width="100%"></picture></a></p>


## What it does

- **Home:** recommendation rows and Continue watching, plus genres and search for anime, characters and studios.
- **Anime pages:** seasons, episodes, dubbed or subtitled labels, cast and related titles. Mark episodes or seasons as watched.
- **Your area:** My list, History and your own lists: create, rename, delete them, or add an anime from its page.
- **Profiles:** pick, add and edit Crunchyroll profiles (name, avatar, background).
- **Sign-in:** e-mail and password, or a QR code and activation code on your phone.
- **Player:** subtitle, audio and quality tabs, skip intro and credits (button or automatic), next episode with optional autoplay, a configurable seek step, and the remote control media buttons.
- **Subtitles:** style, size, colors, background, outline and position, with a preview. You can also use the TV's own caption editor.
- **Ratings:** Crunchyroll or AniList as the source.
- **Reduce motion:** a setting that turns off focus scaling and long transitions.

## Where it runs

Google TV and other Android TV devices with Android 9 (API 28) or newer, with a remote. It uses the TV (Leanback) launcher and a landscape layout. A Crunchyroll account and an Internet connection are required.

## Install (APK)

1. Download the latest APK from [Releases](../../releases/latest).
2. On the TV, turn on Developer options and enable network or USB debugging.
3. From a computer on the same network, run:

   ```bash
   adb connect <tv-address>
   adb install krunchytv.apk
   ```

   No computer? Copy the APK to a USB drive, open it with a file manager app on the TV, and allow installs from that app when asked.

## Build

Requirements: Android SDK with compileSdk 37 and a JDK supported by the Android Gradle plugin. The Gradle wrapper is included.

1. Create `local.properties` with `sdk.dir` and `CLIENT_AUTH`, the Crunchyroll client credential the app uses to sign in. It is not part of this repository. The file is ignored by Git.
2. Build the app for the TV:

   ```bash
   ./gradlew assembleRelease
   ```

   The APK is written to `app/build/outputs/apk/release/`. It is signed with the local debug key, so it is meant for installing on your own devices.
3. Run the unit tests:

   ```bash
   ./gradlew test
   ```

`./gradlew assembleDebug` builds a debug app that uses built-in sample data and does not talk to Crunchyroll.

## Remote controls

| Key | What it does |
| --- | --- |
| Arrows | Move the focus |
| OK | Open or select |
| OK (hold) | On a cover, episode or season: opens a menu, for example mark as watched. On the sign-in screen: shows the password while held |
| Back | Go back or close a panel |

In the player:

| Key | What it does |
| --- | --- |
| Any arrow or OK | Show the controls. While a skip prompt is on screen, OK skips it |
| Left and Right, on the progress bar | Seek back or forward by the step set in Settings |
| OK, on the progress bar | Play or pause |
| Up | Open the tabs: Info, Subtitles, Audio, Quality, Settings |
| OK (hold), on Info | Open the anime page |
| Back | Close the panel, or leave the player |

## Privacy

Your Crunchyroll session is stored on the device, encrypted with a key held by the Android Keystore. The password is never stored. The app connects to Crunchyroll servers, and to AniList only if you choose it as the rating source or press the AniList button in Search. There is no analytics, advertising or crash reporting, and the app uses only basic permissions: Internet, network state and wake lock. Read [PRIVACY.md](PRIVACY.md).

## Known limits

- The interface is in Brazilian Portuguese only.
- Catalog, languages, video quality and the number of simultaneous streams follow your Crunchyroll account and region.
- Playback uses the device's standard Widevine DRM. There is no workaround.
- The AniList rating is per series, taken from the first season. It is not per episode.
- It is built for a remote. There is no touch support.
- Version 0.9.17 is still before 1.0.

## Code layout

```text
app/src/main/java/dev/krunchytv/tv/
  MainActivity.kt, App.kt   entry point and navigation
  dados/                    Crunchyroll client, sign-in, secure storage, playback sources
  ui/                       TV screens, player and settings (Jetpack Compose)
app/src/test/               unit and screen tests
licencas/                   font licenses
```

## License

Distributed under the [Apache License 2.0](LICENSE). Third-party notices are in [NOTICE](NOTICE) and `licencas/`.

## Disclaimer

Independent project, not affiliated with Crunchyroll. "Crunchyroll" and the artwork it shows belong to their respective owners. The images in this README are real TV captures except for the Player image, which is an app render with sample data. Artwork belongs to its respective rights holders.
