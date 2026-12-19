# Couch HA — Android TV launcher with Home Assistant

Two pages:

1. **Apps** — big clock behind a mountain scene (day / dusk / night by the hour),
   date · HA location · weather, people home/away, up to 4 quick Home Assistant cards,
   and one long row of your apps. The orange house tile opens page 2.
2. **Home Assistant** — room tabs from your HA areas and a grid of tiles
   (lights, switches, fans, climate, covers, locks, scenes, scripts, sensors, cameras).
   When HA can't be reached it shows an **Offline** pill and a banner with the last update
   time, greys the tiles out, pauses controls and retries (2 s → 30 s backoff).

Single Home Assistant instance, no PIN.

## Build

No Android SDK is needed on your machine if you use GitHub:

1. Push this folder to a GitHub repository.
2. The **Build APK** workflow runs on every push (or start it from the Actions tab).
3. Download `CouchHA-apk` from the run's artifacts.

Or open the folder in Android Studio and run `./gradlew assembleRelease`.
The release APK is signed with the debug key so it sideloads; use your own keystore before handing it to clients.

Stack: Kotlin 2.0, Jetpack Compose (BOM 2024.09), AGP 8.5, Gradle 8.9, minSdk 26, OkHttp WebSocket, ZXing for the QR code.

## Install and make it the home screen

```
adb connect <tv-ip>
adb install -r CouchHA-release.apk
```

Most Android TV boxes ask which launcher to use when you press Home.
Google TV devices often don't; set it with:

```
adb shell cmd package set-home-activity mk.velmar.couchha/.MainActivity
```

## Connect Home Assistant

Open the house tile (or hold the Settings tile in the dock). Either type the address and a
long-lived access token (HA → your profile → Security), or scan the QR code with a phone on
the same network and paste them on the page it opens. That page (port 8765) only runs while
the setup screen is open.

## Choose what shows (labels in Home Assistant)

| Label         | Where it shows                                   |
|---------------|--------------------------------------------------|
| `tv_launcher` | Tiles on page 2, grouped by the entity's area    |
| `tv_quick`    | Up to 4 quick cards on page 1                    |

With no `tv_launcher` label anywhere, page 2 shows every light, switch, fan, climate, cover,
lock, scene and camera that has an area. People come from `person.*`, weather from the first
`weather.*` entity, location from HA's location name.

## Remote

- OK: toggle (lights, switches, fans, covers), run (scenes, scripts), lock (locks).
- Hold OK or press Menu: details — brightness, target temperature, presets and modes,
  cover open/stop/close, lock/unlock, full-screen camera.
- Unlocking and climate changes always go through the details sheet.
- Back: returns to the apps page. In All apps, hold OK to add/remove an app from the row.

## Not in this version

- "Keep watching" row (needs the TV provider's Watch Next API).
- Video wallpapers or photo scenes — the scene is drawn in code.
- The token is stored in the app's private preferences, not encrypted.
- Camera tiles are snapshots (every 10 s on the tile, every 2 s full screen), not a live stream.

## Layout

```
app/src/main/java/mk/velmar/couchha/
  App.kt            application, holds prefs and the HA client
  HaClient.kt       WebSocket: auth, states, registries, state_changed, call_service, reconnect
  HaModels.kt       entity, registry and connection models
  AppsRepo.kt       installed apps (TV apps first)
  PairingServer.kt  phone pairing page
  ui/Launcher.kt    screen switching, dock favourites
  ui/Scene.kt       sky, clock, mountains
  ui/HomeScreen.kt  page 1
  ui/HaScreen.kt    page 2, offline banner
  ui/Tiles.kt       tiles and tile actions
  ui/Details.kt     details sheet and full-screen camera
  ui/SetupScreen.kt address/token form and QR
```
