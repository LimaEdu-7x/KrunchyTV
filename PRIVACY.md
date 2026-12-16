# Privacy Policy

KrunchyTV is a Crunchyroll client for Google TV and Android TV. This document describes what the app stores on the device and which servers it contacts.

## Sign-in

You can sign in with your Crunchyroll account or with a TV activation code. Credentials go directly to Crunchyroll over HTTPS. The app never stores your password.

## Data kept on the device

- Your Crunchyroll session, encrypted with AES-GCM. The encryption key is created in the Android Keystore and never leaves it.
- Active stream session records, encrypted the same way and discarded after at most one hour.
- App settings, such as audio and subtitle preferences, skip intervals, rating source, caption style, motion preferences, and the selected profile.
- A random device identifier, created on first run and sent to Crunchyroll with requests.
- Image cache and a network error log in the app cache. The log keeps at most 50 lines with time, HTTP method, path without identifiers, status or error class, and attempt count. It does not store request headers, bodies, or account data.

Android backup is disabled, so the system does not copy this data.

The app uses three Android permissions, none of which shows a prompt: Internet, reading the network state, and keeping the device awake during playback. The last two come from the player library. It does not ask for location, contacts, camera, or microphone access.

## Servers contacted

- **Crunchyroll:** www.crunchyroll.com, beta-api.crunchyroll.com, cr-play-service.prd.crunchyrollsvc.com and static.crunchyroll.com. All requests use HTTPS and carry your session, except subtitle files, which are downloaded from crunchyrollcdn.com without any session header.
- **Hosts named by Crunchyroll responses:** cover images and the video stream (manifest and segments) are loaded from the addresses Crunchyroll returns. The app does not attach your session to requests to them.
- **AniList:** graphql.anilist.co, only when you select AniList as the rating source (the default is Crunchyroll). The request is an anonymous search that sends the series title in English. It has no account or cookie, and the user agent is fixed to `KrunchyTV`.

The TV sign-in screen shows the Crunchyroll activation address (crunchyroll.com/activate) as text and as a QR code for your phone. The app itself does not open it. The same applies to the maintainer's GitHub link in Settings > About: it is shown as a QR code only.

The app does not send data to any other server. It has no analytics, advertising, or crash-reporting service.

## Optional rating keys (not active)

Settings > Ratings has fields for optional AniDB and Trakt keys. In this version they are not connected to anything: the text is kept in memory only, is not written to storage, is never sent anywhere, and is lost when the app closes. The app does not contact api.trakt.tv or api.anidb.net.

## Account data

Data sent to Crunchyroll is handled by Crunchyroll under its own privacy policy. KrunchyTV is an independent project, not affiliated with Crunchyroll.

## Contact

Open an issue in this repository.
