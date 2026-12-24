# MockRoute

Personal Android app that simulates the device's GPS location (routes, zones, timelines) through Android's
mock-location framework. For testing and privacy use only — other apps can detect mock locations.

Built entirely in GitHub Actions; installed from the phone. See `docs/ROADMAP.md` for progress.

## Install from your phone (no computer needed)

### 1. Get the APK
Easiest: open **github.com/MarcosER816/LocationMock/releases** in your phone's browser → **MockRoute — latest debug
build** → tap **MockRoute-debug.apk**. It is rebuilt automatically on every change.

(Alternative: **Actions** → latest green **Android CI** run → **Artifacts** → **app-debug**, which downloads a
zip that you extract first.)

### 2. Install
1. Open **File Manager** → **Downloads** (extract `app-debug.zip` first if you used the Actions artifact).
2. Tap `MockRoute-debug.apk` (or `app-debug.apk`) → **Install**. If asked, allow "Install unknown apps" for File Manager/your browser.
3. Later builds install over the old one (same debug signature) — no need to uninstall.

### 3. Turn on Developer options (once)
**Settings → About phone →** tap **OS version** 7 times (enter your lock screen PIN if asked) until
"You are now a developer" appears.

### 4. Select MockRoute as mock location app
**Settings → Additional settings → Developer options → Select mock location app → MockRoute**.

### 5. HyperOS: keep it running in the background
- **Settings → Apps → Manage apps → MockRoute → Autostart: ON**.
- **Battery saver** (same app page) → **No restrictions**.
- Open **Recents**, long-press (or swipe down on) the MockRoute card → **Lock** 🔒 so it is not killed.

## Using it
1. On first launch, follow the setup wizard until every step is green (Settings ⚙ → **Check setup** reopens it).
2. The map shows your real location (blue). **Tap** anywhere → **Be here** (stay at that point) or
   **Walk here** (≈ 5 km/h from where you are now).
3. Control it from the card at the bottom or the notification: **Pause / Resume / Stop**. Stop (or swiping MockRoute
   out of Recents) gives you your real location back within ~30 s.

## Routes
Use the toolbar at the top of the map:
- **Route:** A starts at your location; tap the map to set B, and drag A/B to adjust. The route follows streets
  for Walk / Car / Bus.
- **Trace:** tap point after point; each stretch is routed along the streets. **Undo** / **Clear** (Clear can be
  undone too).
- **Draw:** the same, but with straight lines.

The route is coloured by its own speeds: green = its slowest, yellow = its average, red = its fastest. A label shows the total time. The first
plan takes the time the route provider gives; **Shuffle** makes a different one around it, and **Keep duration**
keeps the time you see while shuffling. Tap the line to see the speed and arrival time at that spot (in Trace and Draw,
long-press it: a tap adds a point). **Start** moves your mocked location along the route.

## Speed & time
Everything is automatic until you change it: the provider's time for this route, or the typical traffic for Car and
Bus with a TomTom key. To use your own values, tap **Speed & time** in the route panel: set the speed range and the
time range, and shape each one with a mean/mode and a consistency (higher = steadier), shown as live curves. Pick an
acceleration preset or type a value. A green banner means it's possible. A red one explains why it isn't and offers
two linked sliders (top speed ↔ longest time) plus **Apply**. If your average speed and your average time don't match
each other, the time decides and the screen says at what speed you will really move. Your own values are for that route only: a different
route starts automatic again. **Reset to automatic** goes back.

## Traffic (Car/Bus)
With a free TomTom key (Settings → Traffic (Car/Bus)), Car and Bus routes get typical traffic for your departure time. Tap
**Depart …** to choose it. The app predicts the trip duration and marks the worst congestion points in red
("≈ 08:14, 14 km/h, +4 min"). One prediction uses at most 12 of the 2,500 free daily TomTom requests, and is reused
for 7 days.

## Areas
Toolbar → **Area**, then pick **Building** or **Streets**.

**Building** (wander freely inside):
1. **Shape:** tap the corners and tap **Close shape**.
2. **Start point / End point:** tap near the walls; both always sit on the edge.
3. **Favourite spots:** mark where you tend to be (drag the circles, adjust size and rotation). **3D preview** shows
   the result as a surface.
4. **Start:** you enter at A, wander around (pausing sometimes) and leave at B after the planned time.

**Streets** (Walk / Car / Bus): draw a neighbourhood. The app loads its streets from OpenStreetMap once (kept 30
days; **Update streets** loads them again), and you wander only along real streets inside it. A and B can be inside
or on the edge and snap to the nearest street.

## Trips
Tap **⏱ Trip** on the map to chain steps: **+ Route / + Building / + Streets / + Pause**. Each new step opens at once,
ready to draw; **Done** takes you back to the trip. The button at the bottom always says what comes next. Points are named A, B, C…; each
step starts where the previous one ends, and those shared points are fixed (only the first and last point move;
steps are added or deleted only at the start or the end). The first point A is your real location. Speed and time are
automatic for every step unless you set them. **Start trip** prepares everything and runs the whole day in one go;
the notification shows the current step, and **Next step** jumps ahead. While it runs the trip can't be changed; if you stop it
half-way, **Continue** goes on from there. **Save as…** and **Load** keep trips on the phone;
**Export JSON / Import** move them between phones, and **Export GPX** saves the planned track.

If a trip is interrupted (for example, the phone closed the app), the map offers **Resume trip** when you come back.

## GPS noise
Settings → **GPS noise**. **Realistic** (the default): the dot drifts slowly and stays within a metre of the true
path, as Google Maps shows a real phone. **Light:** half of that. **Heavy:** a bad signal, with errors of several
metres, jumps and missed fixes. **Off:** a perfect line. Each environment has its own strength slider; the **Debug overlay** shows the true path against the
reported points.

## Optional API keys (stored only on your phone)
Street routing needs a free key, pasted in **MockRoute → Settings ⚙ → Routing** (saved as you type, kept only on
the phone; never in this repository or the APK):
- **OpenRouteService:** sign up at openrouteservice.org (HeiGIT) and copy your key. Use **Test routing** to check it.
- **GraphHopper** (alternative): graphhopper.com → API key (free: 500 credits/day, non-commercial).

Without a key, the app still works with straight-line routes.

## Developing
- `./gradlew :core:test` — pure-Kotlin logic tests (no Android SDK needed).
- `./gradlew :app:assembleDebug` — needs an Android SDK (platform 36); CI does this on every push.
- Agents: read `CLAUDE.md`, `docs/ROADMAP.md` and `docs/HANDOFF.md` first.
