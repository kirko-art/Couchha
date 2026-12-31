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

## Look

The apps page uses couch-tv's five scene photos (dawn, golden, water, fog, night; free to use, see
`app/src/main/assets/scenes/CREDITS.md`). Night shows from 21:00 to 6:00; by day the other four take
turns every 15 minutes. The scenery cut-out is drawn over the clock. Under the date and weather,
info-only badges (smoked glass: the blurred scene photo `scene-<name>-glass.jpg` seen through a dark
52% tint, a thin light edge and a brighter top line) show the entities from the dashboard's `home` view (up to 6). Keep watching runs
across the whole width above the dock.

## TV inputs and Magenta TV

The dock's **TV inputs** tile lists the TV's inputs (HDMI 1–4 and so on, read from Android; Home
Assistant's TV source list if Android lists none) and switches with one OK. **Rename** next to each input sets your own name (empty = the TV's name).
**Magenta TV** is a tile in the app row like Netflix or Spotify (move or remove it the same way);
it switches to the input set on the setup screen (Magenta TV tile opens: … → Change), HDMI 1 by default.

## Updates from Home Assistant

Every push to `main` publishes the APK as the latest GitHub release:
`https://github.com/kirko-art/Couchha/releases/latest/download/couchha.apk` (the repo must be public).

The Home Assistant script `script.couchha_update` downloads it with the Downloader integration,
pushes it to the TV over ADB, installs it, grants Keep watching and usage access, keeps Couch HA as
the home screen and restarts it. Run it from HA, or press **Update app** on the launcher's setup screen.

## Home button

Android TV keeps sending Home to Google's launcher even when another launcher is set as default.
Couch HA's **Home button watcher** (an accessibility service that only listens for Google's
launcher coming to the front and reads no screen content) switches straight back to Couch HA.
`script.couchha_update` switches it on over ADB:

```
s=mk.velmar.couchha/mk.velmar.couchha.HomeWatchService
settings put secure enabled_accessibility_services "$(settings get secure enabled_accessibility_services):$s"
settings put secure accessibility_enabled 1
appops set mk.velmar.couchha SYSTEM_ALERT_WINDOW allow
```

To turn it off: Settings → Accessibility on the TV, or remove it from that list.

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

## Keep watching

Page 1 shows up to 10 shows you were part way through, newest first, from the "continue watching"
rows that apps such as Netflix and YouTube keep for the Android TV home screen. OK opens the show in
its app where you left off. Not every app keeps these rows.

Reading other apps' rows needs one permission, granted once over ADB (Android 10 and later):

```
adb shell pm grant mk.velmar.couchha android.permission.READ_TV_LISTINGS
```

From Home Assistant: `androidtv.adb_command` with that command (without `adb shell`).
Without it the row is simply hidden. The setup screen says whether it is on and how many rows it found.

When no app keeps Watch Next rows, the row shows **Recently opened** apps instead. That needs usage access, also granted once:

```
adb shell appops set mk.velmar.couchha GET_USAGE_STATS allow
```

### Keep watching from what plays

Most apps on this Philips keep no Watch Next rows, so Couch HA also remembers what plays: while an
app plays something, its media session gives the app, the title and usually a picture. The last 20
are kept on the TV; OK opens the app, hold OK (or Menu) removes a card. Needs notification-listener
access, granted once over ADB (the update script does it):

```
cmd notification allow_listener mk.velmar.couchha/mk.velmar.couchha.MediaWatchService
```

## Connect Home Assistant

Open the house tile (or hold the Settings tile in the dock). Either type the address, a
long-lived access token and the dashboard path (HA → your profile → Security), or scan the QR code with a phone on
the same network and paste them on the page it opens. That page (port 8765) only runs while
the setup screen is open.

## Choose what shows

### 1. A dashboard (recommended)

Make a normal dashboard in Home Assistant with the URL path `tv-launcher`
(Settings → Dashboards → Add dashboard; it can stay hidden from the sidebar).
The launcher reads it and draws it in its own style:

| In the dashboard                                   | On the TV                                  |
|----------------------------------------------------|--------------------------------------------|
| Each view                                          | A room tab on page 2, in the same order     |
| A view with path or title `home`                   | The quick cards on page 1 (first 4)        |
| Tile, button, light, thermostat, entity, sensor, gauge, picture-entity cards | One tile each, in card order |
| Entities and glance cards                          | One tile per row/entity                    |
| Vertical/horizontal stacks, grid, conditional cards | Their inner cards                          |
| Picture-glance with a camera                       | A wide camera tile                         |
| A card's `name` / an entities row's `name`         | The tile's name                            |
| Card set to full width (sections view)             | A wide tile (climate and cameras are wide anyway) |

Headings, markdown and other cards without an entity are skipped.
When you save the dashboard, the TV updates within a second.
Another path can be set in the launcher's setup; leave it empty to use labels only.

### 2. Labels (fallback when there is no dashboard)

| Label         | Where it shows                                   |
|---------------|--------------------------------------------------|
| `tv_launcher` | Tiles on page 2, grouped by the entity's area    |
| `tv_quick`    | Up to 4 quick cards on page 1                    |

With neither a dashboard nor a `tv_launcher` label, page 2 shows every light, switch, fan,
climate, cover, lock, scene and camera that has an area.

People come from `person.*`, weather from the first `weather.*` entity, location from HA's
location name. Label, area and dashboard changes are picked up live.

## Remote

- OK: toggle (lights, switches, fans, covers), run (scenes, scripts), lock (locks).
- Hold OK or press Menu: details — brightness, target temperature, presets and modes,
  cover open/stop/close, lock/unlock, full-screen camera.
- Unlocking and climate changes always go through the details sheet.
- Back: returns to the apps page. In All apps, hold OK to add/remove an app from the row.
- **Arrange row** (button at the top of All apps): every action is a plain OK press. Apps in the row have
  ◀ / ▶ / Remove; the other apps have Add. A QR code opens the same list on your phone
  (`http://<tv-ip>:8765/apps`, same Wi-Fi), where ↑ ↓ ✕ + change the row and the TV updates at once.
- Hold OK (or press Menu) on an app, in the row or in All apps: options menu with Open,
  Move left / Move right, Add to / Remove from row and App info.

## Not in this version

- Video wallpapers or photo scenes — the scene is drawn in code.
- The token is stored in the app's private preferences, not encrypted.
- Camera tiles are snapshots (every 10 s on the tile, every 2 s full screen), not a live stream.

## Layout

```
app/src/main/java/mk/velmar/couchha/
  App.kt            application, holds prefs and the HA client
  HaClient.kt       WebSocket: auth, states, registries, dashboard, live updates, call_service, reconnect
  Dashboard.kt      turns an HA dashboard into tabs, tiles and quick cards
  HaModels.kt       entity, registry and connection models
  AppsRepo.kt       installed apps (TV apps first)
  PairingServer.kt  phone pairing page
  WatchNext.kt      Keep watching: reads Android's Watch Next rows, opens a show
  ui/Launcher.kt    screen switching, dock favourites
  ui/Scene.kt       sky, clock, mountains
  ui/HomeScreen.kt  page 1
  ui/HaScreen.kt    page 2, offline banner
  ui/Tiles.kt       tiles and tile actions
  ui/Details.kt     details sheet and full-screen camera
  ui/SetupScreen.kt address/token form and QR
```

## Home Assistant page design (0.2.21)
- Same photo scene as the apps page behind it, all tiles in smoked glass.
- Tiles glow in their state colour (amber on, orange heating, blue open, red unlocked); idle tiles are dimmed.
- Plain text tabs with each room's temperature, and a summary line under them.
- Rows per tab: scene/script buttons, sensor chips, control tiles, one big live camera with two beside it, then a "Last detections" strip.
- Heating tiles: OK, then Left/Right to change the target on the tile; OK or Back to finish.
- Hold OK: glass details with sliders (brightness, target, cover position).
- Offline: tiles stay with their last values, dimmed; a small pill shows since when, OK on it retries.

## Video background (0.2.22)
- Both pages can play a looping, muted video instead of the photo scenes, with no clock. Videos in `assets/video/<id>.mp4` with a blurred frame `<id>-glass.jpg` for the glass: `snow` (30 s), `fire` (fireplace, 30 s), `tree` (Christmas tree, 9 s). All 30 fps for the 60 Hz screen, seamless loops.
- Played on a SurfaceView, only while the launcher is on screen. Setup → Background picks a video or Photos + clock.
- To add one: put `<id>.mp4` and `<id>-glass.jpg` in assets/video and add it to `BACKGROUND_VIDEOS` in App.kt.

## Motion popup (0.2.31)
- `MotionPopupService` (foreground service, started with the launcher) keeps the Home Assistant connection open behind other apps.
- When a Frigate `binary_sensor.<camera>_person_occupancy` turns on, a glass card with `camera.<camera>` live (1 s refresh) appears top right over any app. Only the two entry cameras run detection, so only they trigger it.
- The card takes the remote: OK toggles full screen, Back closes (from full screen: back to the card). Volume keys still work. It closes 20 s after the person is gone.
- Setup → Motion popup: On / Off.
