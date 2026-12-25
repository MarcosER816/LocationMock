# Handoff

_Last updated: 2026-12-25 — 1.3.0 (hands-on tutorial) — CI + release `latest-debug`. Device checklist: docs/TESTING.md, section 0 first (not run yet)._

**Sections are kept as history: where two of them disagree, the one for the newest version is right.**

## Done
### Stage 10 — polish and reliability (1.0.0)
**Robustness**
- **Screen-off runs:** the service holds a partial wake lock while simulating (10 min at a time, renewed every
  minute, so there is no limit on the trip's length; released on stop). `WAKE_LOCK` permission added.
- **Resume after process death:** while a trip plays, `PlaybackStore` saves (name, elapsed, total, time) every 5 s
  to `filesDir/playback.json`. A deliberate stop deletes it. On every return to the app, if it is < 12 h old and
  unfinished, the map shows "…was interrupted at N % — Resume trip / Dismiss". Resume re-prepares the trip (same
  seeds) and starts at that offset.
- **Mock app deselected mid-run:** the `SecurityException` on a tick stops the run cleanly and posts a notification
  that opens Developer options ("…Select mock location app → MockRoute. Then … Resume trip"). The resume point is
  kept.
- **Offline:** an "Offline: showing saved map and routes only" notice (ConnectivityManager). MapLibre serves
  already-seen tiles from its ambient cache; routes, traffic and streets come from their disk caches.
- **Background test** (Settings): 10 minutes of standing at the real location; `TickMonitor` counts ticks, late
  ticks (> 1.5 s) and the longest gap → PASS / SLOWED DOWN / stopped, with advice.
- **Xiaomi / HyperOS helper** (shown when the manufacturer or brand is Xiaomi/POCO/Redmi): the five rules, **Open
  Autostart** (MIUI security-centre activity, falling back to app info) and **Open app info**.

**Look and behaviour (user rules, also in CLAUDE.md)**
- **Always dark with vibrant colours** (`ui/theme/Theme.kt`): Route blue, Trace cyan, Draw amber, Area purple,
  Trip green, errors pink. Dynamic colour and light mode are gone on purpose (this replaces the "Material 3
  dynamic color / dark mode" item of the stage brief).
- **Smooth-square buttons:** `ui/Widgets.kt` shadows `Button`, `OutlinedButton`, `FilledTonalButton`, `TextButton`
  inside the `ui` package with a 10 dp rounded shape; theme shapes are 6–16 dp, so chips, cards and FABs follow.
- **Motion rule:** ease-out only, ≤ 100 ms (`AppMotion.spec()`); the camera fly-to is 100 ms; onboarding pages
  switch without animation. Material's built-in component animations (ripple, switch thumb, slider) are not
  overridden.
- **Map ≥ 50 % of the screen:** everything at the bottom of the map shares at most 45 % of the screen height and
  scrolls inside.
- **Dark map** by default (OpenFreeMap `dark`, falling back to liberty → bright → demo); Settings → Map style →
  Light brings liberty back.
- **Simpler names:** toolbar Map / Route / Trace / Draw / Area; "Be here", "Walk here"; "Start" (was Play
  plan/zone); "Shuffle" (Re-roll); "Keep duration" (Lock time); Area kinds "Building" / "Streets"; tools Shape /
  Start point / End point / Favourite spots (Hotspots); "Prepare trip" (Plan all), "Start trip"; "Update streets";
  "Consistency" (shape k). Code identifiers keep the old names.
- **More automatic:** **Start trip** prepares the trip first when needed and then starts by itself.
- **Spanish + English:** `I18n` translates fixed labels by exact English text (about 150 entries) through the
  shadowed `Text`; Settings → Language (System / English / Español). Notification, tile and shortcut texts are
  Android resources (`values-es`). **Labels built with numbers and most long explanations are still English.**
- **Units** (Settings): `UiUnits` formats distances and the Speed & time screen in metric or imperial. Sliders,
  the legend and the notification still use km/h.
- 3-screen onboarding (once, before the wizard), trip empty state, haptic tick when a start/end point snaps,
  content description on the trip button.

**Shortcuts**
- **Quick Settings tile** (`MockTileService`): running → Stop; idle → opens the app, which starts the last trip.
- **Launcher shortcut** "Last trip" (`ACTION_PLAY_LAST`).
- Notification actions: Pause / Resume, **Next step** (trips), Stop.

**Performance** (JVM, `PerformanceTest`): 50 km car plan 17 ms (budget 300); indoor area plan 9 ms (budget
1,000); 5,000 gradient chunks 12 ms. The app caps the gradient at about 1,000 chunks per route.

**CI**
- Non-blocking `:app:lintDebug` step (+ report artifact).
- On `main` **or the repository's default branch**, the workflow re-creates the GitHub Release **`latest-debug`**
  (tag included) with `MockRoute-debug.apk`. The repo currently has only the `claude/…` branch as default, so the
  release is published from it; once a `main` branch exists the same step runs there. Workflow permission is now
  `contents: write`.

**Not done / limits**
- Compose UI tests: none (no emulator in CI); `docs/TESTING.md` is the manual replacement.
- The 2-hour screen-off run and the HyperOS behaviour are untested here (device only).
- Full translation and full unit switching (see above).
- Material component animations are stock.

## 1.3.0 (tutorial, 2026-12-25)
User request: "Add a tutorial".
- Five lessons done on the real map (`LESSONS` in `ui/Tutorial.kt`): Be somewhere else, Find and save places, Make a route,
  Walk around an area, Plan a trip. Only the first one changes the phone's location, and it ends with Stop.
- **It only watches.** `TutorialController.scene()` reads the app's state into a `Scene`; a `TutorialStep` ends when its
  `done(before, now)` is true, goes back when what it needs is gone (`possible`), and shows a `Detour` when the user is
  somewhere else, something is running or the setup isn't finished. Skip goes to the next step that makes sense.
- **Card** (`TutorialCard`): among the map's bottom panels (so the map keeps its half), on top of Speed & time, Trip and
  Search. **Outline:** `Modifier.coach(Spot.X)` on the real button, which is also scrolled into sight.
- **Where:** the map invites once ("New here?", until opened or turned down), `?` → Tutorial, Settings → How it works.
  Finished lessons are ticked (`tutorialDone`, `tutorialOffered` in DataStore). A lesson isn't kept if Android closes the app.
- An area or a trip that was there before isn't touched: the lesson offers Clear (with Undo) or New trip (asks if unsaved),
  or going on with it.

Checked in the sandbox: every lesson from beginning to end with the real view model and service, wrong turns, Skip, both
languages, and screenshots of the card over the panels, Speed & time and Trip. **Not testable there:** the card and the
outlines on the map screen itself (TESTING.md 0.1–0.5).

## 1.2.0 (plain words and more to do, 2026-12-25)
User request: "Make everything more understandable and add more things that the user can do and options, you can delete
things that are confusing". New rules are in CLAUDE.md → UI rules.

**New things to do**
- **Search** (`SearchScreen`, `PlacesController`, `net/PlaceSearch`): coordinates and map links are read on the phone
  (`core/geo/PlaceParser`), then Android's `Geocoder`, then Photon (photon.komoot.io, no key, only on Search, position
  rounded to 0.1°). **Saved places** and recent searches are JSON strings in DataStore (`core/geo/SavedPlaces`).
- **From other apps:** `geo:` links and shared text (Google Maps → Share) open the place (`MainActivity`, `vm.receive`).
- **Place card:** Be here · Go there now (5 ways) · Plan a route · Add to the trip · Copy · Google Maps.
- **Run and Bike** (`RoutingProfile`): own speeds, accelerations and street rules. ORS and GraphHopper have no running
  profile, so Run uses the walking route without its time (`routerKnowsTime`).
- **Move by hand:** `HandControl` + `ManualTrajectory` (`core/trajectory`), steered by `HandCard`. Standing in one place
  (`TrajectorySpec.Static`) is always built that way, so steering can begin at any moment.
- **At the end** (`Arrival`: stay / repeat / stop; default in Settings, changeable while running): the service swaps in
  a `RepeatingTrajectory` on arrival; switched off on the way back it finishes that way.
- **Leave** later (`LeaveUi`, `EXTRA_START_AT`): the service holds the first point until then; Go now starts at once.
- **Preview:** 15 s playback on the map only (`vm.preview`), nothing is sent to the phone.
- **GPX import** (`Gpx.read` / `toTimeline`): track or route → a drawn step with its own time; Walk/Run/Bike/Car by speed.
- Follow the dot, keep the screen on, vibration on/off, light map, 3-D button, "Back to the start" in trips.

**Plainer**
- Toolbar: Place · Route · Area · Trip. Trace and Draw are now ways of making a route (Best way / Street by street / Draw
  freely). **?** on the map and Settings → How it works = one page of help.
- Speed & time: one slider (Slower–Faster) and How even (Steady / Natural / Irregular), `AutoSettings.forTime`; the ranges,
  curves and acceleration are under Fine tuning. Areas: How long to stay + How fast.
- Trips work out their times by themselves 600 ms after a change; there is no Prepare button any more.
- Settings: jargon gone; rare things under Advanced. Messages of the route, traffic and street services rewritten
  without codes, "API key", "HTTP" or "Overpass".
- **Removed:** Mode/Mean and Consistency as first controls, request/cache/debug texts, the Google traffic key (never
  used), seed and target numbers, "Trace"/"Draw" tabs, Prepare trip.
- **Spanish is complete:** dictionary in `ui/Spanish.kt` (555 texts, `%s` for changing parts); `tools/check_spanish.py` lists
  what is missing. `I18n.tr` splits lines first, then tries templates, then " · ".

**Fixed on the way**
- Walking and driving along the very same line kept the first one's time (`RouteToPlan` now carries the router's time).
- First plan of areas and stays takes exactly the time shown, like routes; Shuffle varies it.

Checked in the sandbox: `:core:test`, `:app:assembleDebug`, Robolectric tests (view model, service, all screens in both
languages). **Not testable there:** the map screen (native MapLibre), Photon's real answers (the host is blocked; the
format is tested with a sample) and everything that depends on the phone.

## 1.1.0 (easier to use, visible feedback, no dead ends, 2026-12-24)
User request: "more intuitive, more feedback through animations, easy to do what they're meant to, not let them do what
they aren't supposed to". New rules are in CLAUDE.md → UI rules.

**Can't go wrong**
- Starting is guarded (`MainViewModel.starting`): one start at a time, the button spins until the service answers.
- While a simulation runs nothing can be edited: map taps only pick a place or show the speed, handles don't drag, the
  toolbar is hidden, the trip screen is locked (its steps are what plays or resumes) with a Stop button.
- A trip step can only be finished (**Done**) when complete; the banner says what's missing. Cancel asks if something
  changed (`stepChanged`), and removes a step that was just added.
- The trip bar shows the one thing to do next: Add a step / Finish step B → C / Start trip / Preparing… / Stop.
- An unknown real location is no longer the point (0, 0): steps can't be added until the start is known
  (`startKnown`), and it fills in by itself when the location arrives.
- Clear and Delete step have **Undo**; stopping a trip half-way offers **Continue** (`messageExtra`).
- Taps that can't do anything say why (`refuse`: pink message + "no" vibration). Favourite spots stay inside the area.
- `needsSetup` is checked on every return to the app → "Set up" notice on the map.

**Easier**
- The map stays composed behind the other screens (`AppRoot`): it keeps its place and never reloads. Phone Back closes
  the topmost thing first. Opening a step or the trip moves the camera to it (`vm.focus`).
- Start and Shuffle are fixed under the panel's scroll (`SheetActions`). A tap in Map mode picks a place (long press
  still works). "+ Route/Building/Streets" opens the step at once; the area's start point leads on to its end point.
- Less on screen: no seed numbers, no second "Free draw" switch, request counters behind **Details**, a step's rarer
  options behind **More**. Shuffling a step of a prepared trip prepares it again by itself.

**Feedback (all ≤ 0.1 s, ease-out)**: buttons shrink while pressed; panels, notices, messages and screens slide
(`Reveal`, `AppMotion.enter/exit`); markers pop and grow while held (`rememberPop`); the mocked dot glides between its
1 Hz positions (`rememberGlide`); progress bar and time left on the simulation card; light vibrations on start, pick
up/drop, arrival and refusals.

Checked in the sandbox: `:core:test`, `:app:assembleDebug`, Robolectric tests of the view model, trip screen and panels.
**The map screen itself can't be tested there** (native MapLibre): run TESTING.md section 10 on the phone.

## 1.0.3 (contradictions, circular logic, quieter noise, 2026-12-24)
The user asked for a check of things that contradict each other or reason in circles, and for much less visible noise.
- **Noise:** Realistic never leaves the true path by more than 1 m (`NoiseSettings.MAX_ERROR_M`), no jumps, no missed
  fixes; Light half; the old Realistic is now Heavy. See "Stage 9: noise parameters" below. With noise Off every place
  reports the same accuracy (5 m).
- **Provider's time vs. the 100 km/h and 6 h limits:** `AutoSettings.forRoute` threw an exception for routes that can't
  be done in 6 h (e.g. walking 40 km). Now the settings are simply not feasible, and `Result.limited` tells the UI
  that the time isn't the provider's.
- **Crossing waits** were added to the time of single walks, which never stop at crossings. Only trip steps now
  (`crossings = true`).
- **Average speed vs. average time** (speed = distance / time, so both can't be free): the time decides, and
  `SegmentPlanSettings.paceConflict` makes the screen say so.
- **Colours:** yellow is the plan's own average, not the average of the settings.
- **Keep duration** now keeps the time on screen (it used to jump to the average time).
- **First plan** uses exactly the mean that was set (`GammaSetting.typical()`), in trips also for values set by hand.
- **Circle in trips:** the speed at a join depended on a step's automatic values, which depend on when it starts, which
  depends on that speed. It's now the standard speed of the hour (`TimelinePlanner.boundarySpeed`).
- **Texts:** where automatic values come from (traffic / provider / standard speed) is said truthfully; no v_min/t_max
  or "zone" in messages; the traffic row hides the departure time without a TomTom key; a trip's start says when it's an
  old real location; the pause sliders keep shortest ≤ typical ≤ longest.
- Tests: `ConsistencyTest`, `GpsNoiseTest.realisticStaysWithinAMetre`.

## 1.0.2 (whole-app audit, 2026-12-24)
The user asked to check the whole app for bugs or misconceptions; everything found was fixed.
- **Speed & time:** `MainViewModel._custom` (null = automatic) replaces the persisted plan. Hand-set values belong to
  the route they were set for (`RouteId`, 30 m tolerance); changing the route or Walk/Car/Bus goes back to automatic.
  Trip steps keep theirs until "Reset to automatic". Areas: `_zoneCustom`, standard values by kind and profile.
  `TimelineCodec.decode` drops values that older versions saved with a step by accident.
- **Automatic plans are flexible** (`SpeedProfileGenerator.Request.flexible`): waits shrink and bends are taken a bit
  faster, so that the first plan takes the provider's time. Values set by hand are never bent.
- **Trip step editing:** `core` `TraceEdits` holds the point rules (locked ends, loops, undo, clear). Only Route /
  Trace / Draw are offered for a step and switching carries the points over. Opening ⏱ counts as Done. Area steps keep
  their GPS and altitude settings.
- **Trips:** New / Load / Import ask before replacing unsaved work, Save as… before overwriting, Delete before
  deleting; names keep accents. Messages show on every screen; the map opens when a trip starts. A trip prepared more
  than 30 min ago is prepared again. A step without a real route or without traffic says why.
- **Pauses at an end:** a pause at the start/end makes that point fixed too (`Timeline.isFixed`).
- **Streets:** an Overpass answer with a server error is never cached or read as "no streets" (`Overpass.problem`);
  loop roads are kept; an area without usable streets explains itself.
- **Service:** see Stage 10 above for the wake lock; a new simulation started during another continues from the exact
  position (`SimulationState.exact`), not from the noisy one; standing still keeps the last direction. "Last trip" isn't
  repeated when the app is reopened from Recents.
- **Map:** `MapInk` has the colours drawn on the map, one set per map style (the old ones were almost invisible on the
  dark map). While tracing, a tap always adds a point; a long press on the line shows the speed.
- Durations are always spelled out (`Units.formatDuration`).
- Hint texts use `onSurfaceVariant` (never `outline`, which is a border colour and unreadable as text); the feasibility
  card uses the dark theme's containers.
- **How it was checked:** `:core:test`, plus throw-away Robolectric tests of the view model, the service (a 6 h 40 min
  trip on a simulated clock) and the Trip / Speed & time / Settings screens. They aren't in the repository. The map and
  everything about HyperOS were not checked on a device.

## 1.0.1 (user requests, 2026-11-10)
- **Map style:** the dark map is now MockRoute's own style, bundled in the APK as `assets/map_dark.json` and
  loaded with `BaseStyle.Json`. It is generated by `tools/make_map_style.py` from OpenFreeMap's `dark` style
  (re-run the script on a fresh download to update it). Colours: water blue `#1B4F9C`, parks/woods dark green
  `#17482A` / `#123A22`, streets dark greys `#333B46`–`#4A5563`, **buildings lighter than the streets**
  (`#66717F` flat up to zoom 15; from zoom 15 a `fill-extrusion` layer `building-3d` `#7A8696` using
  `render_height`), brighter labels. Tiles, sprites and fonts still come from OpenFreeMap. If the bundled style
  fails to load, the chain falls back to the online dark → liberty → bright → demo styles.
- **3D button** (map, top right): tilts the camera to 55° (and zooms to ≥ 16) or back to flat, in 100 ms. Not
  checked on the device: how dragging points feels while tilted.
- **Provider values as defaults:** with a router ETA, `AutoSettings` now uses it as given: time mean = ETA, speed
  mean = distance / ETA (the hour-of-day factor and the added crossing time are gone for that case; the standard-speed
  fallback with crossing waits remains only when there is no ETA; TomTom traffic still wins for car/bus with a key).
  In trips, walking plans still stop at crossings, inside the provider's total time (single routes have no crossings).
- **First plan = exactly the provider's time:** a route's first plan uses the time mean itself (`lockTime`); **Shuffle**
  then samples around it. Standalone routes: `PlanController.shuffledFor`. Trips: a route step with
  `seedOffset == 0` in a trip that was never "Shuffle all"-ed (`seedBase == 1`).

## Remaining ideas
- **Bus stops from OSM** (dwell at real stops for Bus; `highway=bus_stop` via Overpass).
- **Elevation API** (terrain-following altitude along routes instead of one base value per step).
- **Floor plans / multi-floor buildings** (inner walls, doors, stairs, altitude per floor).
- Google Routes traffic provider; turn restrictions and traffic lights in street areas; accuracy-aware resume (re-plan from the exact stop position).

### Stage 9 — GPS noise (0.9.0)
- **`noise.GpsNoiseModel(settings, seed)`** (`:core`, seeded, stateful): `next(truth, environment, dt = 1 s):
  NoisyFix?` (null = a missed fix).
- **Where it runs:** in `MockLocationService`, on the output of whatever trajectory plays (timeline, plan, zone,
  static). The settings are read once at Play; seed 0 = random per run. The model is fed every tick, also while
  paused or standing still, so the dot keeps wandering naturally.
- **Environment** comes from `Trajectory.environmentAt(t)`: Indoor for indoor zones, Urban for everything else,
  or the per-step override (`Segment.environment`; the timeline card button "GPS: auto / Open sky / Urban /
  Indoor").
- **Injected Location** uses the model's accuracy, vertical/speed/bearing accuracies, noisy speed and bearing.
  The push is delayed by 20 ms ± 20 ms (tick jitter), so `time`/`elapsedRealtimeNanos` stay fresh and monotonic.
  A missed fix simply isn't injected.
- **Settings → GPS noise:** preset chips **Off / Light / Realistic (default) / Heavy**, one error-scale slider per
  environment (×0.25–3, showing the resulting typical accuracy), seed field, **Debug overlay** switch (true path
  as a thin line, white on the dark map; injected points purple, red during a jump; last 10 min).
- The red "mocked location" dot and the status card show the *reported* (noisy) position.

### 0.9.0 fixes (phone report 2026-11-10)
- **Street-zone exit couldn't be moved and didn't appear:** a new timeline zone starts with exit == entry, and
  the locked entry handle grabbed every drag (and hid the exit under it). Fix: fixed points are no longer drag
  handles (`zoneHandles(state, lockEntry, lockExit)`), the free exit is hit first, and after **Close shape** the
  tool switches to **Exit** with the hint "The end point isn't placed yet" when the exit is still on the entry.
- **Grey routes are the real configured routes:** on Done, the editor's routed geometry (simplified to 1 m) is
  saved in `Segment.Route.geometry/geometryFor`; the timeline map and the grey context use planned path → saved
  geometry → straight line (only if never routed).

### Stage 8 — TIMELINE (0.8.0)
- **⏱ button** (top right of the map) → Timeline screen:
  - The **start (first A)** card: real location (captured before mocking) or custom; **Use my location** / **Move
    on map**.
  - **Segment cards:** icon, title, distance, duration and clock times "10:05 → 10:21". Planning errors and
    warnings are shown. Issues come with fixes (**Snap to edge** / **Insert connector route**). Card actions:
    Edit, Re-roll, Play from here, Delete, ↑/↓. **Long-press and drag** to reorder (re-linked and re-validated).
  - **+ Route / + Indoor / + Street / + Pause.**
  - **Plan all** (progress bar), **Re-roll all**, **Play**, **Show on map**.
  - **Files:** Save as…, Load (list + delete), New, **Export JSON** / **Export GPX** (share sheet via
    FileProvider `${applicationId}.files`, `files/exports/`), **Import** (SAF picker).
- **Edit** opens the segment in the existing map editors (A→B / Streets / Free, or the Zone editor including the
  Indoor ↔ Streets kind) with a banner "Editing timeline segment k — Cancel / Done". The standalone editor state is
  snapshotted and restored afterwards. **Done** writes the segment back through `Timeline.replace()`, so a moved
  A/B moves the shared point and the neighbour follows. Pauses are edited in a dialog (shortest/typical/longest
  minutes).
- **Map timeline view:** all segment paths (planned, or straight while unplanned) and zone outlines in per-segment
  colours, plus **numbered shared points 0…n**. Drag a point to move it (both neighbours follow); a tap explains
  this.
- **Playback:** one service run (`TrajectorySpec.Timeline`) on the global clock. The notification title is
  "<name> · 2/4 · Indoor zone" with a progress bar, % and time left, plus a **Skip** action (also on the status
  card). "Play from here" starts the clock at that segment.

### Stage 7 — STREET zone (0.7.0)
- **Toolbar "Zone"** (renamed from "Indoor") → a kind chip **Indoor | Streets**, plus a Walk / Car / Bus profile
  for Streets. Switching kind or profile resets the zone's speed & time to that kind's defaults
  (`SegmentPlanSettings.streetDefaults(profile)`).
- It reuses the Stage 6 shape tool, hotspot mixture editor, 3D preview and Speed & time screen. For Streets:
  - A/B can be inside or on the edge. Outside taps are pulled onto the edge, then everything snaps to the
    **nearest road**, live while dragging.
  - A **grey road overlay** shows the usable roads for the profile.
  - The roads row shows status, cache age, segment count, "Overpass today: N / 100" and **Refresh roads**.
  - A warning appears if the shape grew beyond the area whose roads were loaded.
- **Data flow (0 requests on re-open):**
  - Closing a street zone, or opening one, loads roads **from the cache** for `ZoneDefinition.roadsPolygon` (the
    polygon last queried). Only the first load or a manual **Refresh roads** queries Overpass.
  - The raw ways are clipped to the *current* shape when the graph is built, so edits inside the loaded area are
    free.
  - Graphs are memoised per (shape, profile, data).
- **Planning** (`StreetPlanner`, see below) → a `ZonePlan` (accuracy 5 m, no wobble) → the same gradient /
  chart / **Play zone** as Stage 6.

### Stage 6 — INDOOR zone + Gaussian-mixture editor (0.6.0)
- **Toolbar → Indoor.** The zone sheet has four tools:
  - **Shape:** tap corners, drag them, Undo, **Close shape**, Reopen, Clear. Self-intersecting and < 4 m² shapes
    are rejected with a message.
  - **Entry A / Exit B:** a tap snaps to the nearest edge point; dragging slides along the walls; A and B are
    re-snapped whenever the shape changes.
  - **Hotspots:** the mixture editor. Shows an on-map heat overlay (40×40 cells, rgba fill), numbered centres
    (tap the map to move the selected one, or drag it), + Add / Remove, and sliders for weight, σ across/along
    (0.5–50 m) and rotation (0–180°). **3D preview** opens a dialog.
  - **Wandering:** dwell chance and mean (gamma), side-to-side wobble on/off, mode "Jump between hotspots"
    (waypoints) or "Drift (Langevin)".
  - Plan line, speed-over-time chart, Speed & time… (the Stage 3 cards with indoor defaults), Re-roll, Lock time,
    **Play zone**.
- **3D preview** (`Surface3D`): a Compose Canvas perspective wireframe of p(x, y) on 40×40, coloured
  green→yellow→red by height. Drag rotates (yaw/pitch), with a height slider and auto-rotate. An **fps counter**
  (frame cadence while auto-rotating) lets you check the ≥ 30 fps target on the phone. Per frame: 2 FloatArrays
  reused, colours precomputed, 3,120 `drawLine`, no allocation.
- **Map:** zone outline + light fill, corner dots, heat overlay (Hotspots tool), hotspot centres, A/B markers (map
  layers), and the plan gradient with a centre label ("12 min · 9 stops · 640 m walked"). Dragging uses
  `Modifier.mapHandlesDrag`, a generalisation of the A/B technique.
- **Persistence:** `ZoneDefinition` JSON (`zone_def_v1`) and the zone's own `SegmentPlanSettings` (`zone_plan_v1`),
  both debounced 500 ms. Playback goes through `TrajectorySpec.Zone` → `PlanHandoff` (now generic).

### Stage 5 — traffic-aware Car/Bus (0.5.0)
- **Also in 0.5.0, a user report:** "max time only shows up to 6 minutes". The cap was 6 **hours**, but times were
  shown as `6:00`, which reads as 6 min. Durations are now always spelled out ("25 min", "1 h 05 min", via
  `fmtHmm`). The time range slider has a **scale: 0–1 h (default) or 0–6 h**, so short trips get fine control. The
  coupled t_max slider picks 0–1 h or 0–6 h automatically.
- **Flow:** in Car/Bus with a route, the sheet shows a Traffic row. 3 s after the route settles (or after a
  departure change / **Re-fetch**), `TrafficController` runs `TrafficPlanner.analyze`:
  1. First request at the 15-min bin of the departure (never in the past).
  2. Bins from departure − 30 min to departure + 30 min + 1.5 × duration, every 15 min. The step widens (30/45/…
     min) to stay **≤ 12 requests**, first request included. Each bin is looked up in the cache first.
  3. Route split into ~1.5 km chunks. For each bin, TomTom's cumulative time profile (guidance offsets/times)
     gives each chunk's entry time and crossing time.
  4. **Time-dependent ETA:** a Jacobi fixed point from free-flow; the crossing time is interpolated over the
     entry times of the bins around t_k. It stops when no arrival moves ≥ 5 s and converges to the sequential
     solution (tested).
  5. **Bus:** chunk speed ≤ min(0.85 × car, 60 km/h), a_max 1.0 (BusComfort).
  6. **Fit:** time-weighted mean/variance of chunk speeds → `BoundedGamma.withMeanVariance` on
     [max(0, P5), min(100, 1.1·P95)] km/h. Time: mean = propagated duration, sd = RMS of (D(−30 min) − D,
     D(+30 min) − D, |live − historic|). If that's < max(5 s, 2 %), it falls back to **CV 12 % ("heuristic")**.
     Bounds mean ± 3 sd, clamped to [0, 6 h]. Made feasible if needed.
  7. **Worst points:** the top 3 chunks by delay vs free flow (≥ 30 s), as red markers labelled
     "≈ 08:14, 14 km/h, +4 min".
  8. Fills the Stage 3 settings with `autoFromTraffic = true`. The Plan screen shows "Auto, from traffic"; any
     edit clears the flag (values stay).
  9. The Stage 4 generator uses the predicted chunk speeds as the copula's **local median**
     (`Request.localMedian`, ζ_i = Φ⁻¹(G(m(s_i)))), so slow spots fall where traffic predicts them, while δ still
     hits T.
- **UI:** "Traffic: TomTom (historic)" chip, **Re-fetch**, departure button ("Depart 08:15 today") with a dialog
  (Today / Tomorrow / +2 days + 24 h TimePicker, or "Now + 1 min"), "TomTom today: N / 2,500", the predicted
  duration with the ±30 min values, and the request and cache-hit counts. **No key** → a red message, and the
  plan uses manual Stage 3/4 settings.
- **Settings → Traffic:** TomTom key field (device-only, autosave). The Google Routes key is stored, but the provider
  is **not implemented yet** (stub).

### Stage 4 — speed profile, gradient plan, playback (0.4.0)
- **`SpeedProfileGenerator`** (`:core`, deterministic per seed) turns route + `SegmentPlanSettings` into a
  `SpeedPlan`:
  1. **T:** sampled from the time BoundedGamma, or its mean with **Lock time**. Clamped to
     [tMinPhys(v_max), t_max] and to ≤ d/v_min when v_min > 0.
  2. **Nodes:** Δs = 5 m up to 10 km, otherwise 10 m.
  3. **Latent OU z(s):** ρ = e^(−Δs/L), with L = 150 m walk / 400 m car & bus (`SegmentPlanSettings.correlationLengthM`
     overrides; no UI yet).
  4. **Copula:** v_i = G⁻¹(Φ(z_i + δ)), clipped to [max(v_min, 0.3), v_max]. **G is the distance-weighted marginal
     g(v) ∝ v·f(v)**, so the *time-weighted* speed histogram equals the user's f (each Δs lasts Δs/v). z → v is a
     4801-point lookup table, so the bisection never inverts a gamma.
  5. **Curvature cap** √(2·R) for car/bus (R = circumradius ±15 m).
  6. **Boundary envelope:** nodes are raised to √(v₀² − 2a·s) / √(v_end² − 2a·(d−s)) so a non-zero v₀/v_end can
     be met exactly.
  7. **Accel limiting:** forward then backward pass, |v_{i+1}² − v_i²| ≤ 2aΔs.
  8. **Bisection on δ ∈ [−6, 6]** until |τ − T| < 0.05 s. If T is out of reach, returns the closest plan plus a
     `warning`.
- **`PlanTrajectory`:** binary search on t_i, constant-acceleration interpolation (continuous v, piecewise-constant
  a). Played by the service via `TrajectorySpec.Plan`, handed over in-process (`PlanHandoff`) because plans are too
  big for Intent extras.
- **Map:** the route is drawn as ~30 m LineString chunks (≤ ~1000 features) with a `color` property and
  data-driven `line-color` (`feature["color"].convertToColor()`). Plus a **midpoint pill** (SymbolLayer, Noto Sans
  Bold with a white halo, "1 h 12 min · 5.1 km/h"), a **legend** (top-left, green/yellow/red with km/h values), and
  **tap on the line** (within 20 dp) → "1.2 km from start · 4.8 km/h · ETA +0:14" plus a marker. In A → B, a tap
  near the line inspects; elsewhere it still moves B.
- **Sheet:** "Plan: <label> · seed …", warning if any, a **speed-over-time mini chart** (Canvas; down-sampled
  once, Path in drawWithCache), **Re-roll** (new seed), **Lock time** switch, **Play plan**. The plan regenerates
  automatically (debounced 250 ms, `Dispatchers.Default`, newest wins) on any route/settings/profile/seed change.
  The constant-speed button is gone (`PolylineTrajectory` stays in core).
- **Notification** for timed trajectories: progress bar, "x.x km/h · 45 % · 0:12:30 left". The status card shows
  the remaining distance.

### Stage 3 — distributions + feasibility UI (0.3.0)
- **Segment sheet:** a status line ("✓ 3–7 km/h · 0:20–0:35" or "✗ Not feasible — tap to fix") and a
  **Speed & time…** button that opens the Plan screen.
- **Plan screen** (`ui/PlanScreen.kt`):
  - **Feasibility banner.** Green: "Needs ≥ X km/h average to arrive by t_max" plus the fastest physical time.
    Red: each issue explained. For TooSlow/NoSpeed it shows the **coupled sliders** (v_max, t_max) with
    **Apply**. If the route is too long even at (100 km/h, 6:00), it shows "Route too long for the caps" and no
    sliders.
  - **Speed card:** range slider 0–100 km/h (1 km/h steps), Mean/Mode toggle, centre slider, shape k slider
    0.5–30 (0.5 steps), live PDF chart with a dashed mean marker and an x axis in km/h. A warning appears when the
    requested mean/mode can't be reached with that shape.
  - **Time card:** the same, 0:00–6:00 in whole minutes, labels h:mm.
  - **Acceleration card:** preset chips (the current profile's first) with source notes, plus a free numeric a_max
    field (> 0, uncapped). Switching Walk/Car/Bus in the sheet selects that profile's default preset.
  - "Reset to <profile> defaults".
- **Persistence:** `SegmentPlanSettings` JSON in DataStore (`segment_plan_v1`), saved debounced 500 ms. There is
  one "current segment" until the timeline (Stage 8) introduces a list.
- **Chart performance** (`ui/GammaChart.kt`): the density is sampled once per distribution (160 bins, in
  `remember`). Paths/strokes are built in `drawWithCache`, which only re-runs on a size or data change, so the
  per-frame `onDrawBehind` allocates nothing. Axis text is ordinary `Text` (no text measuring in draw). A shape < 1
  spike at lo is capped at 3× the 90th percentile for display.

### Stage 2 — routing & tracing
- **Mode toolbar** (top of map): Explore | A → B | Streets | Free draw.
  - **A → B (point-to-point):** A defaults to the last real location. Tapping the map sets B. A and B are **map
    layers** (`EndpointLayers`) dragged via `Modifier.endpointDrag` (see 0.2.1/0.2.2 notes below; the original
    Compose overlay handles were removed). "Move A" makes the next tap set A, and "A = my location" resets it.
    Requests are debounced 400 ms and the newest wins (`collectLatest`).
  - **Streets (street-by-street):** each tap appends a waypoint, and the pair (previous, new) is routed as one leg.
    Legs are concatenated with the duplicate joint dropped. Undo removes the last waypoint and leg (cancelling its
    request); Clear removes everything. "Start at my location" seeds the first waypoint.
  - **Free draw:** same as Streets, with snapping off (straight legs). The "Free draw (no snapping)" switch can be
    flipped mid-route, and each leg keeps its own snap flag.
- **Segment sheet:** total distance (provider distance), provider + profile (+ provider ETA), fallback notice in
  red, Walk/Car/Bus chips (changing them re-routes), speed slider 1–100 km/h (default 5/40/25) and **Play at constant
  speed**. Play passes the route to the service as `TrajectorySpec.Polyline` (a flat DoubleArray extra) →
  `PolylineTrajectory`.
- **Map layers:** edited route (blue with a white casing; grey when it's a straight-line fallback), street
  waypoints, and the playing path (red). GeoJSON strings are memoized per geometry; display uses `simplify(1 m)`.
- **Settings → Routing:** provider radio (OpenRouteService / GraphHopper / Straight lines), API-key fields (masked,
  Show/Save), a status line saying which key is used, and Clear route cache.

### Stage 1 (verified on device)
- **Map** (`ui/MapScreen.kt`): MapLibre Compose map with the OpenFreeMap `liberty` style. If a style fails to load
  it falls back to OpenFreeMap `bright`, then to MapLibre demotiles (`map/TileStyle.kt`). Pan/zoom, a long-press
  marker (orange), the real location (blue, dimmed while simulating), the mocked location (red) and the walk path.
  A bottom card shows lat/lon, distance, walking ETA and the buttons **Simulate here** / **Walk straight to here**.
  While simulating, a status card has Pause/Resume/Stop and shows speed and remaining distance. Attribution text
  "© OpenStreetMap contributors · OpenFreeMap · OpenMapTiles" sits bottom-right, and MapLibre's (i) attribution
  button is also on.
- **Real location** (`location/RealLocationReader.kt`): uses `FusedLocationProviderClient.getCurrentLocation` (high
  accuracy, 10 s timeout). Falls back to `LocationManager.getCurrentLocation` (API 30+), then `getLastKnownLocation`.
  It refuses to read while a simulation is active and discards fixes flagged `isMock`. The fix is stored in
  DataStore as `lastRealLocation` (lat, lon, accuracy, altitude, time). It is captured on app open, from the
  my-location button, and right before every simulation start.
- **Setup wizard** (`ui/SetupWizardScreen.kt`, `setup/SetupChecks.kt`): shown on first run and from Settings →
  Check setup. Checks re-run on every resume. Steps: 1 Developer options (`Settings.Global.DEVELOPMENT_SETTINGS_ENABLED`,
  deep link to About phone / Developer options); 2 mock app (AppOps `OPSTR_MOCK_LOCATION`, with a throwaway
  `addTestProvider` probe as fallback); 3 location + notification permissions with explanations, and an app-info
  link if permanently denied; 4 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` plus HyperOS steps and an app-info
  button; 5 flicker tip and Location settings link; 6 one-time disclaimer, stored in DataStore and also enforced
  before any start. Every deep link has fallbacks, so no `ActivityNotFoundException` crash.
- **MockLocationService** (`mock/MockLocationService.kt`): foreground service with
  `foregroundServiceType="location"`, `START_NOT_STICKY`, a 1 Hz coroutine tick aligned to whole seconds, and an
  ongoing notification (title = mode, text = "x.x km/h · lat, lon") with Pause/Resume and Stop actions. Pause keeps
  pushing the current point at speed 0. A new START while running swaps the trajectory, and a walk starts from the
  current mocked point. On `onTaskRemoved` (swiped from Recents) it stops and cleans up. `onDestroy` runs
  `StartupCleaner`.
- **MockInjector** (`mock/MockInjector.kt`): registers `gps`, `network`, plus `fused` on API 31+. For each one:
  `removeTestProvider` (try/catch) → `addTestProvider` (`ProviderProperties` on 31+, legacy overload below) →
  `setTestProviderEnabled(true)`. Optional GMS layer (Settings switch, default ON when Play services is present):
  `setMockMode(true)` + `setMockLocation` every tick, and `setMockMode(false)` on stop. Each `Location` carries
  provider, lat/lon, altitude, accuracy, speed, bearing, wall time, fresh `elapsedRealtimeNanos`, and vertical,
  speed and bearing accuracy.
- **Not the mock app** → `SecurityException` becomes `SimError.NotMockApp`, which shows a dialog with the exact path
  and an "Open Developer options" button. The same dialog appears from a pre-check before starting. No crash.
- **StartupCleaner** runs in `Application.onCreate` and in `Service.onDestroy`. It removes all three test providers
  and calls GMS `setMockMode(false)`.
- **:core**: `geo/GeoMath` (haversine, initial bearing, destination, great-circle intermediate point, polyline
  length, point-at-distance, exact WGS84 ENU ↔ geodetic) and `trajectory/Trajectory` (`KinematicState`,
  `Trajectory`, `StaticTrajectory`, `StraightLineTrajectory` at 1.4 m/s), plus `Units`. 10 tests: city-pair
  haversine within 0.5 % of GeographicLib WGS84 geodesics, bearings incl. antimeridian, destination round trip,
  point-at-distance, ENU round trip, static and straight-line trajectories.
- The APK is now arm64-v8a only: ~31 MB instead of ~75 MB.

### Stage 0
Gradle multi-module skeleton, version catalog, wrapper, stable debug keystore, CI artifact `app-debug`,
optional API-key secrets → BuildConfig.

## 0.5.2 — corridor first + traffic cache fix (phone report 2026-11-10)
- **Corridor first** (user request): `TomTomTrafficProvider.ATTEMPT_ORDER = Corridor → Exact → Direct`. This
  saves the wasted exact attempt on ORS-traced routes.
- **Cache never hit on the phone** ("6 requests, 0 from cache" every time, even repeating the same departure). The
  core logic was verified in a JVM test with a file-backed cache (2nd run: 0 requests, all hits), so the fault is
  device-side. Prime suspect: **the TTL used `File.lastModified()`**. If that returns 0 (or isn't preserved),
  every entry looks expired and is deleted on read. **Fix:** the save time is stored *inside* each file
  (`CachedSample(savedAtMs, sample)` and `CachedRoute(savedAtMs, result)`, in `:core` because only `:core`
  applies the serialization plugin). Old-format files fail to decode and are deleted once. Eviction now uses
  file names, not timestamps. The ORS route cache had the same pattern and is fixed too.
- **Phone result 2026-11-10: fixed.** Repeating a departure now comes from the cache, which confirms the
  `lastModified()` TTL was the cause. Lesson: **never rely on File.lastModified() for cache expiry on this device;
  store timestamps in the file.**
- **Diagnostics line** in the traffic row: "cache: route ab12cd · N samples stored · cache problem: …". If misses
  continue: the same route key with N growing → check bins/time; the route key changing between fetches → the
  geometry changes (e.g. A re-captured from a new GPS fix).

## 0.5.1 — TomTom "CANNOT_RESTORE_BASEROUTE" fix (phone report 2026-11-10)
- **Symptom (Car mode):** "TomTom couldn't follow this route: Engine error while executing route request:
  CANOT_RESTORE_BASEROUTE: No valid route found." TomTom couldn't rebuild our traced path from the supporting
  points. The likely reason is that our geometry comes from OpenRouteService (OSM), so points sit slightly off
  TomTom's road network, or a stretch isn't drivable in TomTom's data.
- **Fix:** a path-matching fallback in `TomTomTrafficProvider` (enum `PathMatch`). The first method that works is
  remembered for the remaining bins of the analysis:
  1. **Exact:** supportingPoints with **`reconstructionMode=track`** (tolerant, meant for GPS-like tracks).
  2. **Corridor:** GET with `circle(lat,lon,150)` waypoints every 1.5 km along our path (≤ 148; circles add no
     legs).
  3. **Direct:** plain A→B.
  It falls back on `RestoreFailed` (CANNOT_RESTORE_BASEROUTE / MAP_MATCHING_FAILURE, matched by code *or* by
  message, since TomTom spells it "CANOT"), on `NoRoute`, or on a 400 (in case a parameter is rejected).
  In all cases speeds are mapped onto our geometry by distance fraction.
- **Quota:** a failed attempt also costs a request, so the worst case for the first bin is 3, and later bins use
  the method that worked. The 12-per-plan budget can then be exceeded by ≤ 2. Shown in the sheet: "… · exact path
  / approximate path (corridor) / A→B only", plus a note when it isn't exact.
- **Phone result 2026-11-10:** works. Exact (track) still failed; **Corridor succeeded**. The sheet showed
  "5 request(s), 0 from cache · approximate path (corridor) · 3 congestion point(s) marked". The 5 requests are
  1 failed exact attempt + 4 bins. Possible optimisation: if exact keeps failing on ORS-traced routes, try
  Corridor first (saves 1 request per fresh analysis).

## 0.6.1 — "it doesn't let me close the shape" (phone report 2026-11-10)
- **Root cause:** `ZoneEditorState.problem` was `frame?.let { validate(…) } ?: TooFewVertices`. A **valid** outline
  (validate → null) fell through the elvis, so the app said "needs at least 3 corners" with 7+ corners and kept
  Close disabled. Fixed with an explicit `if`. **Lesson: never put `?:` after a `let` whose own result may
  legitimately be null.**
- Hardening found on the way:
  - `Polygon2.clean()` drops near-duplicate consecutive corners (< 5 cm, e.g. a double tap), which otherwise made
    neighbouring edges "touch" and read as self-intersecting.
  - Taps within 1.5 m of the previous corner are ignored. A tap on an existing corner no longer adds one;
    **tapping the first corner closes the shape**.
  - **Close shape** is always enabled and explains why if it can't close.
  - The drag gestures (`endpointDrag`, `mapHandlesDrag`) moved from the Box onto the **MaplibreMap modifier**, so
    taps on sheet buttons near a projected corner are no longer swallowed.

- **Phone result 2026-11-10 (0.6.1):** shape closes; "everything seems fine". The fps figure of the 3D preview
  wasn't reported; ask for it if performance comes up.

## Stage 9: noise parameters and tuning guide
_(values of 1.0.3)_ **Per environment** (`NoiseSettings.params(env)`):

| Preset | Environment | σ per axis | never more than | τ | typical accuracy | multipath | missed fixes |
|---|---|---|---|---|---|---|---|
| Realistic (default) | Open sky | 0.25 m | 1 m | 30 s | 3.5 m | none | 0 |
| | Urban | 0.35 m | 1 m | 30 s | 4.5 m | none | 0 |
| | Indoor | 0.4 m | 1 m | 30 s | 7 m | none | 0 |
| Heavy | Open sky | 2.5 m | 8 m | 30 s | 3.8 m | none | 0 |
| | Urban | 6 m | 20 m | 20 s | 9 m | 12 / h | 0.5 % |
| | Indoor | 12 m | 40 m | 10 s | 18 m | 20 / h | 3 % |

Light = half the error of Realistic, same accuracy. The per-environment sliders (0.25–3) multiply the error and its
limit; the accuracy only grows with them.

**Model:**
- Horizontal error per axis: e = σ·q·g, with g a unit Gauss–Markov state (φ = e^(−Δt/τ)), cut at the limit.
- q = a slow log-normal "quality" walk (sd 0.2, τ 120 s, median 1), shared with the accuracy.
- Reported accuracy = typical accuracy · q + 0.7 × the current multipath offset. Phones smooth the position before apps
  see it, so the dot moves much less than the circle suggests.
- Environment change: all parameters ramp linearly over a random 5–15 s.
- Multipath (Heavy): 15–60 m in a random direction, decaying linearly over 3–10 s.
- Altitude: truth + σ_v·g_z with σ_v = 2.5·σ·q (τ × 1.5); vertical accuracy = max(σ_v, accuracy).
- Speed: truth + N(0, 0.2 m/s · motion), bearing: truth + N(0, (6°/v clamped to 1.5–45°) · motion); motion = 1 in
  Heavy, 0.3 in Realistic, 0.15 in Light. Under 0.5 m/s the last bearing is held with a bearing accuracy of 150°.

**Tuning guide:** too much or too little movement → the environment's slider, or `MAX_ERROR_M` and σ; too fast or too
slow → τ; circle too stable → `Q_SD` / `Q_TAU_S`. Keep at least 68 % of the positions inside the reported accuracy.

**0.9.1 additions:**
- **Base altitude per step.** `Segment.altitudeM` (optional; null = automatic). Automatic = the real location's
  altitude captured before mocking, passed as `TimelinePlan.trajectory(baseAltitudeM)`. `TimelineTrajectory`
  sets every state's altitude to the step's base, blended linearly from the previous step's over the first 30 s
  (`ALTITUDE_BLEND_S`), so there's no vertical jump. The noise model adds its vertical error on top. Card button
  "Altitude: auto / N m" opens a dialog (empty = automatic). Standalone zones now also play at the real location's
  altitude (`WithAltitude`). Still file format v1 (optional field).
- **Accuracy circle in the debug overlay:** a translucent blue circle with the reported accuracy radius around
  the injected position.

**Not done:** a missed fix is skipped rather than repeating the last one; altitude doesn't follow terrain along a
route (one base value per step).

**File format:** `Segment.environment` is a new optional field in timeline files. Still **version 1** (older
files load with null; an older app ignores the field).

## 0.8.3 — street-zone corners are free (user request, 2026-11-10)
- Indoor zone steps keep the fixed entry as the shape's first corner (the user likes that). **Street zone steps no
  longer seed a corner:** all corners are the user's (`Timeline.add/addAtStart`, `seedFirstCorner` and
  `firstCornerLocked` are indoor-only now). The fixed entry is shown as its lettered marker while drawing, and
  **the shape only closes if that point is inside it or on its edge** (existing 0.8.2 check; clearer message and a
  hint in the Shape tool). Street zones created with 0.8.1/0.8.2 keep their old first corner, which is now movable.

## 0.8.2 — street-zone start/end never outside the zone (user rule, 2026-11-10)
- **Rule:** in a street zone the entry and exit must be inside the zone or on its edge (tolerance 0.5 m).
- **Free points:** `ZoneEditor.snap` pulls outside taps onto the edge, then onto the nearest road. The road snap
  is now discarded if it would land outside the zone (possible before, e.g. with a road graph left over from
  another zone).
- **Fixed (timeline) points can't move, so the shape must contain them:** **Close shape** is refused with an
  explanation, and dragging a corner of a closed zone is refused (snackbar via `ZoneEditor.onRefused`) if a fixed
  start/end would end up outside.
- **Planning refuses instead of walking in from outside:** the standalone zone shows "The start/end point is
  outside the zone…"; `TimelinePlanner` reports "Point B is outside the street zone…" for that step (so the
  timeline isn't playable), next to the existing `NotInside` issue on the card.
- Test: `streetZoneWithAPointOutsideIsNotPlanned`. Core total 100.

## 0.8.1 — timeline rules from the phone review (2026-11-10)
1. **Bug: a street zone's start (fixed to the previous step's end) moved.** The zone editor snapped A to the
   nearest road when the zone opened or roads loaded (`resnapEndpoints`), and Done wrote that back through
   `replace()`, moving the shared point. Fix: **locks**:
   - `ZoneEditor.lockEntry/lockExit` and `RouteEditorState.lockA/lockB` block taps, drags, snapping and
     re-snapping of fixed points.
   - `Timeline.replaceKeepingFixed()` is the only write-back and forces fixed points to stay.
   - Street zones start off-road through a connector (`connectEndpoints`).
2. **Letters:** points are labelled A, B, C, … Z, AA, AB… (`Timeline.pointLabel(k)`) on the map, on the cards
   ("C → D · Route") and on the editors' markers.
3. **Context while editing a step** (`TimelineContextLayers`): the other steps in grey. Routes are drawn as their
   planned (or straight) path; zones as a grey heatmap of their mixture plus a grey outline. All other points are
   grey with their letters.
4. **Fixed points / ends only / no reordering:**
   - `isFixed(k)` = 0 < k < n. Only the first and last points move (`moveFreePoint`; map drag handles exist only
     for those).
   - Steps are added at the end (`add`) or start (`addAtStart`: ends at the old A, which becomes fixed) and removed
     only at the ends (`removeFirst` / `removeLast`). Reordering (drag/arrows) is removed.
   - Fixes are only offered when legal (`canSnap`: the point is free; `canInsertConnector`: only before the first or
     after the last step). Otherwise the card says "That point is fixed…".
   - New zone steps start with their fixed entry as the **first corner** of the shape, so it's on the edge by
     construction; that corner can't be dragged or undone.
5. _(superseded by 1.0.1 and 1.0.3: the ETA is used as given, without factors or crossing time)_ **Automatic speed &
   time** (`plan.AutoSettings`), used whenever a step's settings are null. Settings are saved
   only if the user touched Speed & time while editing; **Reset to automatic** sets them back to null.
   - **Car/Bus + TomTom key:** the fitted Stage 5 analysis for the step's departure (time-dependent ETA, historic
     speeds, its speed limits).
   - **Otherwise the router's ETA** (ORS/GraphHopper durations account for road class and limits) × hour
     congestion (night 1.0 / day 1.15 / rush 1.35; bus × 1.15).
   - **No ETA:** standard urban speed for the hour (walk 4.8–5; car 40 / 30 / 20; bus 0.8 × car, ≥ 15 km/h).
   - **Walking:** street-crossing waits every ~150 m. Stop probability and mean wait by hour: night 0.3 / 12 s,
     day 0.5 / 22 s, rush 0.6 / 30 s; gamma k = 2, ≤ 120 s. These are real v = 0 holds in the plan
     (`crossingStops`), and their expected total is added to the time mean.
   - Time CV 12 %, speed CV 20 % (walk 12 %), within the caps and ≥ the physical minimum.
   - Rush hour = weekdays 07–10 and 17–20; night = 22–06; weekends have no rush.
   - The card shows "Speed & time: automatic (route ETA × daytime at 10:05 + crossings)". Standalone A→B / Streets
     routes use the same automatic defaults when unset.
   - `TimelineSources` changed: `route(seg): RouteResult` (with ETA) and `traffic(seg, geometry, depart):
     TrafficAnalysis?`.
- Tests: `TimelineRulesTest`:
  - letters,
  - free/fixed points,
  - **1,000 sequences where editors return moved A/B: fixed points never move**,
  - add/remove at the ends and the first-corner seed,
  - fix availability,
  - auto settings: rush hour > night, ETA × factor, the standard-speed fallback, walking waits, feasible, crossing
    stops.
  - Core total **99**.

## Stage 8: data model, file format, migrations
**Model (`:core` package `timeline`):**
- `Timeline(name, anchor, anchorIsRealLocation, segments, seedBase)`, immutable.
- **Invariant:** `segments[0].start == anchor` and `segments[i].end == segments[i+1].start` (`chainOk()`). It holds
  after every operation: `add`, `insert`, `remove`, `move`, `replace`, `setBoundary(k, p)`, `setAnchor`,
  `snapToEdge`, `insertConnector`. Each re-links via `normalized()` (start := previous end).
- `setBoundary` moves the shared point of both neighbours. A `Pause` is a single point, so a run of pauses moves
  as a block.
- `Segment` is a sealed class with JSON discriminator `"type"`:
  - `Route` (`"route"`): start, end, profile, `RouteMode` PointToPoint | Streets | FreeDraw, waypoints, cached
    geometry/geometryFor, settings?, seedOffset.
  - `IndoorZone` (`"indoor"`) and `StreetZone` (`"street"`): start, end, `ZoneDefinition` (entry/exit kept equal
    to start/end), settings?, seedOffset.
  - `Pause` (`"pause"`): at, duration `GammaSetting` (default 1–5 min, mean 2).
- **Validation:** `issues()` returns `RouteIncomplete`, `ZoneIncomplete`, `NotOnEdge` (indoor A/B > 0.5 m from
  the edge) and `NotInside` (street A/B outside). Fixes: `snapToEdge(issue)`, or `insertConnector(issue, id)` (a
  FreeDraw route between the outside point and the edge).

**Planning (`TimelinePlanner.plan(t, startEpochS, sources)`):**
- Plans in order; segment i starts at Σ previous durations (that's the Stage 5 departure time).
- `seedFor = f(seedBase, id, seedOffset)`: Re-roll all changes `seedBase`; a card's Re-roll changes `seedOffset`.
- **Boundary speeds** (`boundarySpeed`): 0 at the ends, at pauses and at indoor entry/exit. Between two moving
  segments (route / street zone) it is 0.6·min(the two speed means), ≤ both v_max. Passed as v0/vEnd.
- Routes are padded so they start/end **exactly** at the shared points (routed paths start on the snapped road).
  Street zones use `StreetPlanner(connectEndpoints = true, v0, vEnd)`.
- `TimelineSources` (app): ORS/GraphHopper routing via `RoutingService` (cached), Overpass roads (cache, or 1
  fetch), and TomTom traffic as the local median for car/bus routes when a key exists.
- `TimelinePlan.isStaleFor(t)`: any segment edited since planning makes it stale; Play then refuses with "Plan
  all again".
- `TimelineTrajectory(parts)`: global clock with binary search, `startOf(k)`, `nextStart(t)` (Skip),
  `labelAt(t)`. `HoldTrajectory` for pauses.

**File format:** `TimelineFile {"format": "mockroute-timeline", "version": 1, "timeline": {...}}`, pretty-printed
JSON with defaults encoded.
- `TimelineCodec.decode` rejects other formats, a missing version, and **newer versions** ("update the app").
  Older versions run through `MIGRATIONS[v]` (raw JSON v → v+1).
- **Version history:** v1 = Stage 8 (2026-11-10). **No migrations yet.**
- Saved files: `filesDir/timelines/<name>.json`; the current timeline autosaves to `.current.json` (debounced
  500 ms). **GPX:** 1.1 track, 1 Hz `trkpt` with `ele` and an ISO-8601 `time` from the planned start.

**Tests (`TimelineTest`):**
- 1,000 random edit sequences (5–25 ops each) with `chainOk()` after every op, and zone entry/exit synced.
- Pause runs and the anchor.
- Snap/connector fixes.
- Codec round trip plus version/format errors.
- **Route → Indoor → Route → Street → Pause** over 20 seeds: every segment starts exactly at its shared point at
  the previous end time, **no 1 Hz step > v_max·Δt + 0.4 m**, boundary speeds equal on both sides.
- GPX, seeds.

**Limitations:**
- Editing a segment reuses the standalone editors (one at a time).
- Departure for traffic = "now + 1 min" at Plan all; a later Play doesn't re-plan.
- The route geometry cache fields in `Segment.Route` aren't written back yet: routing is re-requested and served
  from the ORS cache.
- Street zones in timelines need their roads cached or fetchable (counts against the Overpass cap).

## Stage 7: Overpass query, cache policy, graph, perf
**Query** (one per zone; the union of walk and car classes, so Walk/Car/Bus switches need no new request):
```
[out:json][timeout:90][maxsize:268435456];
way["highway"~"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|service|pedestrian|footway|path|steps|track)(_link)?$"](poly:"lat lon lat lon …");
out geom;
```
- POSTed as `data=…` (form-encoded) with `User-Agent: MockRoute-Android/0.7 (personal, non-commercial mock-location
  app)`. It contains no personal identifiers.
- Endpoints: overpass-api.de, then overpass.private.coffee.
- Backoff on 429/504: 2 s, then 6 s, then the next endpoint, then a clear message ("Overpass is busy… tap Refresh
  roads").
- Daily cap of **100** network queries (DataStore `overpass_request_day/count`); above that it refuses with a
  message. Every attempt counts, retries included.

**Cache:** `cacheDir/overpass/<sha256(query)[:32]>.json` + `.meta` (save time in the file). **30-day TTL**, never
`lastModified()`. After 30 days the next open re-queries once.

**Mode filters** (in `RoadGraph.usable/direction`):
- **Walk:** primary…track, footway, path, pedestrian, steps, living_street, service (+ primary/secondary/tertiary
  links). Excludes motorway/trunk, `foot=no`, and `access=private|no` unless `foot=yes|designated|permissive`.
  `oneway` is ignored.
- **Car/Bus:** motorway…service + links. Excludes `access`/`motor_vehicle=private|no` and `motorcar=no`; Bus
  also excludes parking aisles and driveways. **oneway** handled: yes/true/1 → forward, -1/reverse → backward,
  roundabout/circular and motorway imply forward. `maxspeed` is parsed (km/h, mph → km/h, other values → none).

**Graph** (`RoadGraph.build`):
- Usable ways are cut wherever a node is outside the polygon or a segment leaves it (`segmentInside`), and split
  at nodes shared by ≥ 2 usable ways.
- Directed edges carry `twin` links.
- Only the **largest strongly connected component** (by length; iterative Kosaraju) is kept, so B is always
  reachable and you can always get back.
- `insertNode(p)` snaps A/B: it reuses an end node within 0.5 m, otherwise splits the edge and its twin.

**StreetPlanner:**
1. T ~ time gamma, ≥ tMinPhys(shortest A→B)·1.02 + 1 s. A reverse Dijkstra gives the distance to B for every
   node.
2. **Waypoints:** targets ∝ mixture density at the nodes (floor 1e-4·max), joined by Dijkstra. **Random walk:**
   next edge ∝ p(head)^1.5, U-turn ×0.05, honouring one-way rules. Both stop when (time so far + leg + way to B,
   at the speed mean) > budget·T.
3. Then the shortest path to B, and the Stage 4 generator:
   - Walk: dwells.
   - Car/Bus: per-edge maxspeed caps, and **≤ 15 km/h within ±8 m of turns > 60°** (`Request.speedCap`).
4. If the caps make the plan slower than T, it re-plans with budget 0.97 → 0.9 → … → 0 (straight to B). If even
   that is too slow, T becomes the fastest achievable time. If it is too fast, it waits at B.

**Measured (sandbox JVM):**
- Fixture: walk graph 26 nodes / 76 directed edges, car 23 / 63.
- Synthetic 30×30 grid (3 km × 3 km, 900 junctions, 3,480 edges): build ≈ 60–125 ms, plan ≈ 20–70 ms.
- A real Overpass neighbourhood (≈ 1 km²) is typically a few thousand nodes: expect a few hundred ms on the
  phone.
- Time near a dominant Gaussian: **49 % vs 4.7 %** with a uniform mixture.
- The fixture is **synthetic**: the sandbox couldn't reach any Overpass instance (connection reset / timeout / 504).
  It mirrors the documented `out geom;` format (`type, id, bounds, nodes, geometry, tags`).

**Limitations:**
- No turn restrictions (`restriction` relations), no traffic lights / stop signs.
- Bus = car roads (no bus-only ways or `psv`).
- `access=destination` is treated as allowed.
- Only the largest connected part is used, so isolated streets inside the polygon are ignored.
- `maxspeed` codes like "ES:urban" fall back to no cap.

## Stage 6 API (zone, `:core` package `zone`)
- `Vec2`, `LocalFrame(origin)` (equirectangular local metres, exact inverse).
- `Polygon2(vertices)`: stored CCW. `area`, `centroid`, `contains(p, eps)` (boundary = inside),
  `containsWithMargin`, `nearestBoundaryPoint`, `distanceToBoundary`, `segmentInside(a, b)` (no proper edge
  crossing plus samples every 0.5 m inside), `isReflex`, `insetVertex`. `Polygon2.validate(v)` returns
  TooFewVertices / SelfIntersecting / TooSmall (< 4 m²).
- `InsidePathFinder(polygon, inset = 0.3)`: straight if visible, else Dijkstra on a visibility graph of the
  reflex vertices inset 0.3 m (precomputed per polygon).
- `GaussianMixture2D(List<GaussianComponent(weight, meanX, meanY, σx, σy, rotationRad)>)`: `density`, `sample`,
  `sampleInside(polygon, rng, margin)` (rejection, with a uniform-interior fallback), `grid(nx, ny, bbox,
  polygon?)`, `default(polygon)` = one Gaussian at the centroid with σ = √area/3.
- `ZoneDefinition`: vertices/closed/entry/exit (LatLon), `StoredComponent` (mean in LatLon, σ in m, rotation in
  degrees), dwellProbability 0.3, dwellMeanS 30, wobble on, `WanderMode.Waypoints|Langevin`. Plus `frame()`,
  `polygon(frame)`, `mixture(frame, polygon)`, `isReady()`.
- `ZonePlanner.plan(Request(polygon, frame, a, b, mixture, settings, seed, lockTime, dwellProbability, dwellMeanS,
  wobble, mode)) → ZonePlan`. The steps:
  1. T ~ time gamma (or its mean), at least tMinPhys(shortest inside path)·1.02 + 1 s.
  2. Waypoints from the mixture (or a Langevin step on log p with a reflective boundary). Each is joined by an
     inside path. Dwells are gamma(k = 2, mean) with the given probability.
  3. Stop when (estimated time so far + the leg + the way to B, at the speed mean) > 0.97·T, after 8 misses.
  4. Final leg to B.
  5. The Stage 4 generator with **`Request.stops`** (v = 0 holds as duplicated nodes) and **`targetTimeS`**.
     If it still finishes early at the slowest speeds, it waits at B for the rest.
  6. Lateral OU wobble (σ 0.3 m, τ 3 s), tapered to 0 within 3 s of the ends and clipped inside.
- `ZonePlan : Trajectory`: `localPositionAt(t)`, `geometry` (LatLon, for the gradient), `path`, `waypoints`,
  `stops`, `targetTimeS`, `shortestPathM`. The noise model sets the reported accuracy.
- `ZonePlanner.snapToEdge`, `shortestPath`, and `feasibility(shortestM, settings)`: the route check *without*
  TooShort, since wandering can be longer.
- `SegmentPlanSettings.zoneDefaults()`: 1.5–5 km/h (mean 3.5, k 5), 5–20 min (mean 10), a = 1.0 Walking,
  L = 30 m.
- **Generator change (Stage 4 API):** `Request.stops: List<Stop(atM, durationS)>` (merged into adjacent
  zero-speed nodes, including a resting start/end) and `Request.targetTimeS`.

### Measured (sandbox)
- 1,000 plans in an L-shaped 500 m² room: every 0.5 s sample (with wobble) is inside, every leg is inside, start
  = A and end = B (< 1e-6 m), A/B on the edge, **max |T_plan − T| = 0.05 s**, accel ≤ a_max. All 1,000 run in a
  few seconds on the JVM.
- **62.9 %** of the time is within 2σ of the dominant component (target > 60 %; 60 plans, mixture 0.85 / 0.15
  with a far minor component).

### Limitations
- **No floor plans, walls/obstacles inside the zone, holes or multiple floors.** The zone is one simple polygon,
  altitude stays 0, and doors are only A and B.
- The waypoint planner estimates time at the speed mean, and the generator corrects it exactly. Very small zones
  with long T end with a wait at B.
- Langevin mode: the step scale is fixed (√area / 6); the drift is clipped.
- "Advanced 3D" WebView with plotly: **not done** (stub). The Canvas preview has no hidden-line removal
  (wireframe).

## Stage 5: traffic endpoints, params, quota, inaccuracies
**TomTom Routing API v1** (docs.tomtom.com/routing-api, checked 2026-11-10):
`POST https://api.tomtom.com/routing/1/calculateRoute/{latA},{lonA}:{latB},{lonB}/json?key=…&departAt=<RFC 3339 with
offset, future>&traffic=true&sectionType=traffic&computeTravelTimeFor=all&travelMode=car&instructionsType=coded&routeType=fastest`
with the body `{"supportingPoints":[{"latitude":…,"longitude":…},…]}`. That is our traced geometry, simplified to
≤ 1500 points; TomTom documents no maximum, and the body limit is 10 MB.
- **Parsed:** `summary.travelTimeInSeconds`, `noTrafficTravelTimeInSeconds`, `historicTrafficTravelTimeInSeconds`,
  `liveTrafficIncidentsTravelTimeInSeconds`; `legs[].points`; `sections[]` with `sectionType == TRAFFIC`
  (start/endPointIndex → metres, `effectiveSpeedInKmh`, `delayInSeconds`, `magnitudeOfDelay`, `simpleCategory`).
  The time profile comes from `guidance.instructions[].routeOffsetInMeters/travelTimeInSeconds`. Fallback with no
  guidance: jam sections at their effective speed, the rest uniform.
- **Errors (checked live):** an invalid key → 401 `{"detailedError":{"code":"Unauthorized",…}}`. 403 → key/permission
  (or quota, XML body). 429 → rate/quota. `NO_ROUTE_FOUND` / `MAP_MATCHING_FAILURE` / `CANNOT_RESTORE_BASEROUTE` →
  "couldn't follow this route".
- **Bus:** we query `travelMode=car` and apply the bus rules ourselves (TomTom's `bus` mode is BETA with limited
  data).

**Quota math:** the free tier is 2,500 non-tile requests/day, **shared by all TomTom APIs**. One analysis uses
≤ 12 requests: a 30 min trip spans −30…+75 min, i.e. ~10–11 bins. That's ≥ 208 fresh analyses/day; a cached
re-open (same route, weekday and 15-min slot, within 7 days) uses **0**. Cache: `cacheDir/traffic/<routeHash>-<weekday>-<bin>.json`,
7-day TTL, ≤ 2000 files. The route hash is SHA-256 of mode + geometry simplified (5 m) and rounded (1e-4°). The
counter is stored in DataStore per day (`traffic_request_day/count`).

**Known inaccuracies:**
- Historic **typical** speeds for that weekday/time. Live incidents and events are not applied to future
  departures.
- The profile resolution is TomTom's guidance points (manoeuvres): long straight stretches get one average speed.
  Chunks of ~1.5 km smooth it further.
- "Free flow" = the fastest bin, or the no-traffic total spread proportionally. If all bins are congested, delays
  are understated.
- Bus ≠ real bus: there are no bus lanes or stops. **Dwell stops (gamma, mean 20 s) are not simulated yet**
  (stub).
- The 15-min grid is epoch-aligned, which matches local clocks in whole-quarter time zones only.
- The departure only affects the *prediction*: playback starts when you tap Play.
- Re-tracing a slightly different street-by-street path is a new route hash (new requests).
- Google Routes `TRAFFIC_AWARE` provider: interface ready (`TrafficProvider`), not implemented.

**Core API:**
- `TrafficProvider.profile(route, departureEpochS, mode): SpeedProfileSample` (cumulative offsets/times plus
  sections).
- `ChunkModel(boundaries, samples, mode).durationAt(k, t)`, `freeFlowDuration(k)`.
- `TrafficPropagation.propagate(model, dep)`, `firstBin`, `binTimes`.
- `TrafficPlanner.analyze(route, dep, mode, provider, cache, now, zone) → TrafficAnalysis` (settings,
  `medianSpeedAt(s)`, worst, totals ±30 min, requestsMade, cacheHits). Also `fitSpeed`, `fitTime`,
  `worstPoints`, `routeKey`, `cacheKey`.
- `BoundedGamma.variance` and `withMeanVariance(lo, hi, mean, var)` (bisection on k).

## Stage 4 API — Plan (for Stages 5–8)
- `SpeedProfileGenerator.generate(Request(geometry, settings, profile, seed, v0 = 0, vEnd = 0, lockTime = false,
  correlationLengthM = null, curvatureCap = profile != Walk, stepM = null)): SpeedPlan`.
  `defaultCorrelationLength(profile)`; constants `MIN_SPEED_MPS = 0.3`, `DELTA_RANGE = 6`.
- `SpeedPlan(s[], t[], v[], targetTimeS, seed, delta, warning?, generationMs)`: `distanceM`, `totalTimeS`,
  `averageSpeedMps`, `min/maxSpeedMps`, `stateAtTime(t) → Kin(distanceM, speedMps, accelMps2)`,
  `timeAtDistance(s) → (t, v)`, `segmentAtTime`, `segmentAtDistance`, `contentEquals`.
- `PlanTrajectory(geometry, plan, altitude, accuracy)` implements `Trajectory`, plus `distanceAt(t)`.
- Timeline (Stage 8): chain segments by passing the previous plan's `v.last()` as the next `v0`.
- Traffic (Stage 5): adjust `settings` or add a per-node cap array (like the curvature cap) before the accel
  passes.

### Colour mapping
`SpeedColorScale(low, mid, high)`: green `#1E9E48` at low, yellow `#F9C21B` at mid, red `#E5372E` at high,
interpolated in **OKLab** (sRGB ↔ linear ↔ LMS ↔ Lab, Björn Ottosson's matrices). `forPlan(plan, settings)` sets:
- low = the plan's slowest cruising speed (nodes below the v_min/0.3 floor, i.e. the accel ramps, are ignored),
- mid = the plan's own average while moving (since 1.0.3; before, the mean of the settings),
- high = the plan's fastest speed (widened so low ≤ mid ≤ high).
Chunk colour = the chunk's time-averaged speed (length / crossing time).

### Measured (sandbox JVM, 2026-11-10)
- **20 km car plan (2000 nodes, curvature cap on): ≈ 7 ms** per plan after warm-up. Expect a few × on the phone,
  still well under the 250 ms debounce.
- **KS statistic** of the time-weighted speed histogram (40 plans × 40 km, δ = 0) against the speed BoundedGamma:
  **0.016**.

## Stage 3 API (for Stage 4)
All in `:core`, SI units (m, m/s, s, m/s²), pure Kotlin.

**`dist.BoundedGamma`**: X = lo + Y, Y ~ Gamma(k, θ) truncated to [0, W], W = hi − lo. Immutable.
- Builders: `withMean(lo, hi, k, mean)` (θ by bisection on log θ so the **truncated** mean matches; it is clamped
  to the reachable `maxMean = lo + W·k/(k+1)`; check `.mean`), `withMode(lo, hi, k > 1, mode)` (θ = mode/(k−1)),
  `fromMoments(lo, hi, meanY, varY)` and `shapeScaleFromMoments(m, s²) = (m²/s², s²/m)`, `pointMass(x)`. lo == hi
  gives a point mass.
- `pdf(x)` (normalised by F(W) − F(0)), `cdf(x)`, `quantile(p)` (commons-math3 inverse + Newton polish, with a
  bisection fallback in extreme tails), `sample(kotlin.random.Random)` (inverse CDF), `mean` (closed form
  kθ·P(k+1, W/θ)/P(k, W/θ)), `mode`, `shape`, `scale`, `lo`, `hi`, `width`, `isPointMass`.
  `MIN_SHAPE = 0.5`, `MAX_SHAPE = 30`.
- Stage 4: sample **T** with `settings.time.distribution().sample(rng)`. Use `settings.speed.distribution()` for
  the speed marginal (Gaussian copula: u = Φ(z_OU) → `quantile(u)`).

**`plan.Feasibility`**
- `tMinPhys(d, v, a)` = d/v + v/a if d ≥ v²/a, else 2√(d/a) (trapezoid/triangle, rest-to-rest).
- `absoluteMinTime(d, a)` = 2√(d/a).
- `requiredV(d, t, a)` = 2d/(t + √(t² − 4d/a)) (closed-form inverse; +∞ if t < 2√(d/a)).
- `check(d, vMax, tMax, vMin, tMin, aMax): Result(feasible, issues: List<Issue>, tMinPhysS, requiredAverageMps,
  displayRuleOk)`. Issues: TooSlow, TooShort (d < vMin·tMin), TimeRangeInverted, SpeedRangeInverted, NoSpeed.
  `displayRuleOk` = d ≤ v_max·t_max (the user's "max_velocity/max_time" corrected; display only).

**`plan.CoupledSliders(d, aMax, vMax, tMax)`**: immutable.
- `withVMax(v)` / `withTMax(t)`: a decrease pushes the other to exactly requiredT / requiredV; an increase leaves
  it alone. Clamped to the floors `vFloor = requiredV(6 h)` and `tFloor = requiredT(100 km/h)` and to the caps
  `V_CAP = 100 km/h`, `T_CAP = 6 h`.
- `tooLongForCaps` (both setters become no-ops). `isFeasible`.
- `propose(d, aMax, vMax, tMax)`: keep v_max, t_max = requiredT rounded up to the minute.

**`plan.AccelerationPreset`**: Walking 1.0, CarNormal 1.3, CarBrisk 2.2, CarFull 3.5, BusComfort 1.0, BusMax 2.0
(each with a note). `defaultFor(profile)`, `forProfile(profile)`.

**`plan.SegmentPlanSettings(speed: GammaSetting, time: GammaSetting, aMaxMps2, accelPreset?)`**: @Serializable.
`GammaSetting(lo, hi, center, shape, centerKind = Mean|Mode).distribution()` (mode with k ≤ 1 falls back to mean).
Also `withRange()`, `vMin/vMax/tMin/tMax`, `feasibility(d)`, `applyCoupled(c)` and `defaults(profile, d)`:
Walk 3–6.5 km/h (mean 5), Car 10–60 (35), Bus 5–45 (20); time = [0.8×, 1.5×] of d/mean, whole minutes.

## Routing: endpoints, quotas, caching
| Provider | Endpoint | Auth | Profiles (Walk / Car / Bus) | Free quota |
|---|---|---|---|---|
| OpenRouteService (HeiGIT) | `POST https://api.heigit.org/openrouteservice/v2/directions/{profile}/geojson` | header `Authorization: <key>` | `foot-walking` / `driving-car` / `driving-hgv` (bus proxy) | Standard plan ≈ 2,000 directions/day, 40/min (see account.heigit.org dashboard) |
| GraphHopper | `POST https://graphhopper.com/api/1/route?key=<key>` | query `key` | `foot` / `car` / `car` (no bus/truck on free) | 500 credits/day, non-commercial |
| Straight line | — (offline) | — | — | unlimited |

- **ORS host move:** HeiGIT deprecated `api.openrouteservice.org` (28 Apr 2026; 10 % quota from 27 Aug) in favour of
  `api.heigit.org/openrouteservice`. The old host shuts down in November 2026. Same keys and the same
  `Authorization` header. We only use the new host (`OrsCodec.BASE_URL`).
- **Request bodies:** ORS `{"coordinates":[[lon,lat],…],"extra_info":["waytype"],"instructions":false}`.
  GraphHopper `{"points":[[lon,lat],…],"profile":"foot","points_encoded":false,"details":["max_speed","road_class"]}`.
- **Errors → friendly messages** (`RoutingException.userMessage`). Checked live on 2026-11-09: **ORS returns 403
  `{"error":"Access to this API has been disallowed"}` for an invalid key** (not 401), and GraphHopper returns 401.
  Other mappings: 429 → rate limited; ORS codes 2009/2010/2004 or 404 → no route ("try points closer to a road");
  network → offline.
- **Fallback:** no key, an error, or offline → a straight line with a notice (route drawn grey). The app keeps
  working without keys.
- **Keys:** device-only since 0.2.2. They are pasted in Settings → Routing (DataStore) and trimmed. They are not
  in BuildConfig, GitHub secrets or the repo. The `ORS_API_KEY`… secrets are no longer read by CI.
- **Cache** (`net/RouteCache`): `cacheDir/routes/<sha256>.json`, keyed by provider | profile | points rounded to
  1e-6°. 30-day TTL, max 500 files (oldest evicted). Only real (non-fallback) results are stored. Re-adding the
  same leg, undo/redo, or switching profile back costs no request.
- **Debounce:** point-to-point 400 ms. Street legs make one request per tap (a tap is deliberate), cancelled on undo.

## RouteGeometry API (for Stage 3+)
`com.mockroute.core.route.RouteGeometry`: immutable, haversine cumulative distances, kotlinx-serializable as a
list of `LatLon`.
- `RouteGeometry.of(points)`, `EMPTY`, `points`, `size`, `start`, `end`, `lengthM`.
- `cumulativeM(i)`, `cumulativeDistances()`: distance from the start to vertex i.
- `pointAtDistance(d)`: `PolylinePoint(position, bearingDeg, segmentIndex)`, clamped, O(log n).
- `densify(maxSpacingM = 10.0)`: great-circle points inserted, original vertices kept, length preserved.
- `simplify(toleranceM)`: Douglas–Peucker (local equirectangular), for display only.
- `a + b`: concatenation that drops a duplicate joint.

`RouteResult(geometry, distanceM, durationS?, providerId, profile, spans: List<RouteSpan>, isFallback, notice)`.
`RouteSpan(startM, endM, speedLimitKmh?, roadClass?)` is distance-based, so it survives densify. ORS fills
`roadClass` from `waytype`; GraphHopper fills both `speedLimitKmh` (max_speed) and `roadClass`.
`RouteResult.concat(legs, profile)` joins legs and offsets the spans.
`RoutingProvider { id; displayName; suspend fun route(points, profile): RouteResult }` throws `RoutingException`.
`RoutingService.route(points, profile, snap, settings)` never throws (it falls back).
`PolylineTrajectory(geometry, speedMps)` is the temporary playback; Stage 4 replaces it with speed profiles over
`densify()`d geometry.

## Versions
| Component | Version | Note |
|---|---|---|
| Gradle (wrapper) | 9.9.0 | |
| Android Gradle Plugin | 9.5.1 | Built-in Kotlin (no `kotlin-android` plugin) |
| Kotlin (+ Compose & serialization plugins) | 2.4.21 | |
| Compose BOM | 2026.06.01 (Compose 1.11.4, Material 3 1.4.0) | 2026.08.00+ needs compileSdk 37 |
| **MapLibre Compose** `org.maplibre.compose:maplibre-compose` | **0.14.0** | Bundles MapLibre Native Android 13.0.2 (OpenGL). 0.16+ needs compileSdk 37 |
| play-services-location | 21.4.0 | |
| datastore-preferences | 1.3.0 | |
| androidx.core:core-ktx | 1.18.0 | 1.19.x needs compileSdk 37 |
| androidx.activity:activity-compose | 1.13.0 | |
| androidx.lifecycle (runtime/viewmodel compose) | 2.10.0 | 2.11.x needs compileSdk 37 |
| kotlinx-coroutines (core/android/play-services) | 1.11.0 | |
| kotlinx-serialization-json | 1.12.0 | |
| commons-math3 | 3.6.1 | |
| JUnit (BOM) | 6.1.3 | |
| JDK | 17 (CI, Temurin) | Bytecode target 17 |
| compileSdk / targetSdk / minSdk | 36 / 36 / 26 | |

## MapLibre Compose notes (0.14.0)
- Entry point: `MaplibreMap(baseStyle = BaseStyle.Uri(url), cameraState, onMapLongClick = { pos, dpOffset -> ClickResult.Consume }, onMapLoadFailed = { reason -> }) { layers }`.
- `Position(longitude, latitude)` comes from `org.maplibre.spatialk.geojson`. Note the order: **lon first**.
- Camera: `rememberCameraState(CameraPosition(target, zoom))`; `cameraState.animateTo(position, duration)`.
- Data: `rememberGeoJsonSource(GeoJsonData.JsonString(json))` (re-sets the data on recomposition) +
  `CircleLayer` / `LineLayer` with `const(...)` expressions (`org.maplibre.compose.expressions.dsl.const`).
- No separate render-runtime artifact is needed in 0.14. From 0.16 the Android backend moved to
  `maplibre-native-ffi` with separate `maplibre-compose-runtime-opengl-android` / `-vulkan-android` artifacts.
  Re-check this when upgrading.
- Upgrading past 0.14 requires compileSdk 37 (it pulls Compose 1.12 and lifecycle 2.11).

## Stubbed
- A route outside a trip isn't saved; leaving the mode keeps the edit in memory only.
- Street waypoints aren't draggable (only point-to-point A/B are).
- The disclaimer is shown in the wizard and enforced before start. There is no separate first-launch popup if the
  wizard is skipped (it pops up on the first Simulate tap instead).

## Known issues / HyperOS observations (to confirm on device)
- **Swipe from Recents stops the simulation** by design (`onTaskRemoved` → cleanup) so location is never left
  frozen. To keep simulating while using other apps, just switch apps (don't swipe), or lock MockRoute in Recents.
- If HyperOS **force-kills** the process (no `onTaskRemoved`/`onDestroy`), Android may keep the last mock fix on
  the test providers. Opening MockRoute once fixes it (StartupCleaner runs on app start). Unselecting the mock
  app in Developer options also clears it.
- Google Maps reads Play services' fused location. If it doesn't follow the mock, check that the GMS layer is ON
  (Settings) and that Google Location Accuracy is OFF (wizard step 5).
- **2026-11-09: user ran the full Stage 1 phone test script (steps 1–14 below) on the POCO F7 Ultra
  (HyperOS 3 / Android 16) — all steps OK.** Wizard all green; Google Maps follows "Simulate here" and the
  5 km/h walk; Pause/Resume works; Stop and swipe-from-Recents restore the real location; "not mock app" shows
  the dialog + deep link without crashing. CI build: Android CI run #2.
- Lint: 0 errors; warnings are cosmetic (Timber, `toUri`, targetSdk 37 available).

## Known issues (Stage 2)
- **2026-11-09 phone test, round 1:** routing, streets, undo, free draw and playback in Google Maps all work, but:
  1. **The A/B handles stayed fixed on screen while the map moved.** The first attempt (0.2.0+, computing the
     overlay position in `Modifier.offset {}`) did not fix it on the device. **0.2.1 removes the Compose overlays
     entirely:** A/B are now drawn as **map layers** (`EndpointLayers`: CircleLayer + SymbolLayer label with font
     "Noto Sans Bold" from the liberty style), so they are geographically pinned by MapLibre itself. Dragging is done
     by `Modifier.endpointDrag` on the Box that contains the map. It runs in `PointerEventPass.Initial` (parents
     before children). On each touch-down it computes A/B screen positions *fresh* from the projection; if the touch
     is within 36 dp it consumes the gesture, and Compose's `PointerInteropFilter` then stops dispatching it to the
     MapLibre AndroidView, so the map doesn't pan. Otherwise it doesn't touch the event. Verified against the
     Compose 1.11.4 `PointerInteropFilter` source. **Rule for later stages: never place Compose views over the map
     for geo-anchored things; use map layers.**
  2. **The built-in key (GitHub secret) didn't work; the key had to be pasted in Settings, and after reopening the
     app routing only worked after visiting Settings.** CI shows the secret is present (`ORS_API_KEY: ***`). Likely
     cause: the secret value has surrounding whitespace/quotes (common when pasting on a phone). ORS rejects such
     a key with 403, which gives a straight-line fallback, and nothing retried it. Fixes in 0.2.1:
     - Gradle trims whitespace/quotes from secrets and logs `API key ORS_API_KEY: present, N chars (removed …)`
       (no key content). **Check that line in the CI log.**
     - The app trims keys too. Settings key fields **save as you type** (the old Save button was easy to miss, which
       explains "had to set it again after reopening"). The status line shows which key is used
       (`saved on phone` / `built-in`, length, last 4 chars).
     - **Auto re-route:** when the provider or a key changes (debounced 800 ms), the editor re-routes the P2P
       route and any fallback legs (`RouteEditor.refresh()`). A **Retry** button sits next to every fallback notice.
       Network errors retry once after 1.5 s (`RoutingService.routeWithRetry`).
     - **Settings → Test routing** makes one 400 m walking request with the current key and shows the exact result
       or error.
     - **Build identity** in Settings → About: `0.2.1 (build <CI run #>, <git sha>)` confirms which APK is installed.
- The ORS/GraphHopper fixtures in `core/src/test/resources/fixtures` are hand-built from the documented formats
  (no key in the agent sandbox). Error bodies were checked against the live APIs. If a real response ever fails to
  parse, save it as a new fixture.
- The tall segment sheet covers part of the map on small screens.

## Next steps
- Run `docs/TESTING.md` on the phone for 1.1.0 (section 10 first) and record results there.
- Then pick from "Remaining ideas".

## How to verify on phone (Stage 9 + 0.9.0 fixes)
1. Install 0.9.0. Timeline: add a route, then **+ Street** → Edit: draw the shape around the fixed start, **Close
   shape**. The tool jumps to **Exit** ("The end point isn't placed yet"). Tap inside: the end point appears with
   its own letter, and you can drag it.
2. While editing that zone, the previous route is drawn in grey **along the streets** you configured (not a
   straight line).
3. Settings → **GPS noise**: Realistic is selected. Turn **Debug overlay** on.
_(Steps 4 and 5 describe the preset Heavy since 1.0.3; Realistic stays within a metre.)_
4. Play a walking route. The red dot jitters around the true line by a few metres; in Google Maps the blue
   dot wanders slightly and the accuracy circle changes size.
5. Play an indoor zone: clearly larger error and circle. Occasional red points are the configured jumps, and they
   decay within seconds.
6. "Simulate here" (standing still): the dot keeps wandering gently instead of freezing.
7. Preset **Off**: a perfect line again. **Heavy**: obviously worse. In a timeline, a card's "GPS: auto" button
   cycles Open sky / Urban / Indoor for that step.

## How to verify 0.8.1 on phone (do first)
1. Timeline: + Route (Edit → set point B) → + Street → **Edit**: the street zone's first corner is already at B, and
   B doesn't move when the roads load or while you draw. The previous route shows in **grey**, with grey letters A.
2. Points read **A, B, C…** on cards ("B → C · Street zone") and on the map.
3. Only the first and last cards have **Delete**. There is no reordering. "+ Route at start" adds before A. Shared
   points can't be dragged on the map (only the first and last).
4. A route card says "Speed & time: automatic (route ETA × … at HH:MM [+ crossings])". Walking plans pause at
   crossings. Change Speed & time while editing: the card says "custom" plus **Reset to automatic**.

## How to verify on phone (Stage 8 test script)
1. Install 0.8.0. Map → **⏱**. The start card says "Your real location".
2. **+ Route** → Edit: on the map set B about 300 m away (A→B) → **Done**. You're back on the timeline; the card
   shows the straight-line distance.
3. **+ Indoor** → Edit: draw a small building whose wall is at that B. Entry A is already at the shared point; if
   it isn't on the wall the card says so: **Snap to edge** or **Insert connector route**. Place exit B → Done.
4. **+ Route** → Edit B about 300 m away → Done. **+ Street** → Edit: draw a neighbourhood around that point
   (roads load) and set B → Done.
5. **Plan all**: progress, then each card shows distance, duration and "10:05 → 10:21".
6. **Show on map**: coloured paths, zone outlines, numbered points. Drag point 2: both neighbouring segments move;
   back on the timeline it says "Changed since planning" → Plan all.
7. **Play**: one continuous run in Google Maps. The notification shows "Timeline · 2/4 · Indoor zone", progress
   and **Skip**. Skip jumps to the next segment.
8. Long-press-drag a card to reorder: the chain re-links (re-plan). **Save as…** → **Load**. **Export JSON** /
   **Export GPX** open the share sheet. **Import** the JSON back.

## How to verify on phone (Stage 7 test script)
1. Install 0.7.0. Toolbar → **Zone** → chip **Streets**, profile **Walk**.
2. **Shape:** draw a neighbourhood polygon (~300–600 m across) → Close. "Loading roads from OpenStreetMap
   (1 query)…", then a **grey road overlay**. "Overpass today: 1 / 100".
3. **Entry A / Exit B:** tap inside: A and B jump onto the nearest road. Drag them: they slide along roads.
4. Hotspots: put one on a square or park corner. The plan line follows streets, mostly around it.
5. **Play zone**: Google Maps shows a plausible neighbourhood wander on the streets.
6. Switch to **Car**: the overlay loses footpaths, the counter does **not** go up, and the route respects one-ways
   and slows at sharp corners.
7. Close and reopen the app → Zone: "Roads cached today", and the Overpass counter stays the same (0 requests).
   **Refresh roads** → exactly +1.
8. Drag a corner well outside the loaded area: "The shape grew beyond the loaded roads", then Refresh roads.

## How to verify on phone (Stage 6 test script)
1. Install 0.6.0. Toolbar → **Indoor**. Zoom in on a building (zoom ≈ 19).
2. **Shape:** tap 6 corners as an L shape → **Close shape**. A purple outline and fill appear. Drag a corner:
   the shape follows. Crossing edges shows "The outline crosses itself".
3. **Entry A:** tap outside, near a wall: a green A appears *on the wall*. **Exit B:** the same, giving a red B.
   Drag A: it slides along the walls only.
4. **Hotspots:** an orange heat overlay with a numbered circle "1". Tap elsewhere inside: the hotspot moves
   there. **+ Add** → "2". Change σ and rotation: the heat changes shape. **3D preview**: a coloured surface that
   rotates on drag. **The fps counter should show ≥ 30** (auto-rotate on).
5. The sheet shows "Plan: 10 min · 9 stops · … m walked" and a gradient path inside the shape.
6. Speed & time…: the indoor defaults; the feasibility banner uses the shortest way A→B.
7. **Play zone**: Google Maps shows you entering at A, wandering inside the shape (pausing sometimes), and leaving
   at B after about the planned time.
8. Close and reopen the app: the zone is still there.

## How to verify on phone (Stage 5 test script)
1. Install 0.5.0. Plan screen → Time: the range shows "25 min" style labels, and the slider scale defaults to
   0–1 h (0–6 h chip for long trips).
2. Settings → Traffic: paste your TomTom key (developer.tomtom.com → free key).
3. Draw a cross-city **Car** route (A → B, ~8–15 km through the centre). About 3 s later the Traffic row shows
   "Predicted 24 min (−30 min: …, +30 min: …)", "N request(s)" with N ≤ 12, and the counter goes up.
4. Tap **Depart …** → Tomorrow 08:00 → OK. A new prediction appears, usually longer, with **red markers**
   "≈ 08:14, 14 km/h, +4 min" at congested places. The plan gradient turns green around them.
5. Depart → Tomorrow 03:00: a shorter duration, few or no markers.
6. Back to 08:00: it should say "0 request(s), N from cache" (no new requests).
7. Speed & time…: "Auto, from traffic". Edit something: it stays editable. Play plan: Google Maps slows down at the
   congested spots.
8. Switch to **Bus**: slower prediction (≤ 85 % of car, ≤ 60 km/h), a_max 1.0.
9. Remove the key: the Traffic row shows "Traffic needs a TomTom key…" and manual planning still works.

## How to verify on phone (Stage 4 test script)
1. Install 0.4.0 (Settings → About). Draw an A → B Walk route of 1–2 km.
2. The route turns into a **green → yellow → red gradient**, with a **pill at the midpoint** ("24 min · 4.9 km/h")
   and a legend top-left.
3. The sheet shows "Plan: … · seed …" and a speed-over-time chart. **Re-roll**: the colours and the chart change,
   and the total time usually changes too. **Lock time** on: re-rolls keep the same duration (the time mean).
4. Tap the coloured line: a white marker plus "x km from start · y km/h · ETA +h:mm".
5. Speed & time… → change the range or shape → back: the plan updates within about ½ s.
6. **Play plan.** The notification shows the progress bar, speed and time left. In **Google Maps** your dot moves
   **slowly through green parts and faster through red parts**, starting and stopping smoothly. Stop when done.
7. Car route of ~10–20 km: the plan appears quickly (no freeze) and slows down in sharp bends.

## How to verify on phone (Stage 3 test script)
1. Install 0.3.0 (Settings → About). Draw a route (A → B, Walk, ~1–2 km).
2. The sheet shows "✓ 3–7 km/h · h:mm–h:mm". Tap **Speed & time…**.
3. Speed card: move the range, the mean slider and the shape slider. The curve updates smoothly; the dashed line
   is the mean. Switch to **Mode**: the peak follows the slider.
4. Time card: same, labels in h:mm.
5. Acceleration: tap the presets; type 1.75 in the field (it stays as typed).
6. Make it infeasible: set the time range to 0:01–0:02. The banner turns red with an explanation and two linked
   sliders. Drag **v_max down**: t_max rises. Drag **t_max down**: v_max rises. Drag either **up**: the other
   doesn't move. Tap **Apply**: the banner turns green and the cards show the new values.
7. Back to the map → the sheet line updates. Close and reopen the app → the settings are kept.
8. Draw a ~700 km Car route (two distant cities) → "Route too long for the caps", with no sliders.

## Build steps
- Agent sandbox: `./gradlew :core:test` (no Android SDK needed). For `:app:assembleDebug`, install
  `platforms;android-36` + `build-tools;36.0.0` with sdkmanager and point `sdk.dir` in `local.properties` at it.
  Maven Central sometimes returns HTTP 429 in the sandbox; re-run.
- CI (source of truth): every push / PR / manual run builds the `app-debug` artifact.
- Verified 2026-11-10 in sandbox: `:core:test` 109/109 passed (Stage 10 adds performance budgets); Stage 9: 106–107 passed (noise: stationary consistency + autocorrelation ×5 seeds, validity over 2 h with environment switches for 3 presets, ordering of environments, ramp, determinism/multipath); 0.8.1–0.8.3: 99–100/100 passed (rules + auto settings); before: 93/93 passed (Stage 8: 1,000 random edit sequences, pause runs, fixes, codec/versioning, Route→Indoor→Route→Street→Pause continuity ×20 seeds, GPX, seeds); before: 86/86 passed (Stage 7: Overpass parse/query, mode filters, polygon clipping, oneway, SCC, snapping, 150 walk + 150 car plans on/inside/on-time/accel/oneway/turn caps, dominant vs uniform, 30×30 perf); before: 79/79 passed (Stage 6: polygon/snap/path/mixture, 1,000 L-shaped plans, dominant-component share, Langevin, zone feasibility, definition JSON); earlier: 69/69 passed (incl. traffic: bin selection, convergence, mean/variance fit ±3 %, worst ranking, ≤ 12 requests + cache, bus rules, TomTom fixture/URL); `:app:lintDebug` 0 errors; `:app:assembleDebug` OK. TomTom success responses are a hand-built fixture (no key in the sandbox); errors were checked live.

## 0.2.2 (2026-11-10)
- **Phone round 2:** the A/B markers now follow the map (map-layer approach confirmed ✅).
- **Bug: B couldn't be placed / no path unless Settings had been opened from A → B.** Cause: **MaplibreMap 0.14
  remembers its `onMapClick`/`onMapLongClick`/`onMapLoadFailed` callbacks from the first composition**
  (`remember(cameraState, styleState, styleComposition)`, not keyed on the lambdas). The map was created in Explore
  mode, so the tap handler kept seeing "not editing" and passed taps through. Leaving for Settings and coming back
  rebuilt the map with fresh lambdas. Fix: the map gets stable forwarding lambdas that call
  `rememberUpdatedState` holders, and the handlers read the mode from `vm.editor.state.value` at call time. **Rule:
  any callback passed to MaplibreMap must go through rememberUpdatedState.**
- **API keys are device-only now (user request):** removed the BuildConfig key fields, the Gradle `apiKey()` and
  the workflow `secrets.*` env. Keys come only from Settings (DataStore), trimmed of spaces/quotes. CLAUDE.md and
  README updated. Settings shows "Saved on this phone: N chars, …abcd" or "No key". **The repo is public:** CI
  artifacts from builds that had the `ORS_API_KEY` secret (runs ~#4–#6, 2026-11-09) contain the key in the APK.
  The user should delete those runs/artifacts and regenerate the ORS key.

### Re-check for 0.2.2 (do first)
1. Settings → About shows **0.2.2 (build N, sha)**.
2. Settings → Routing: paste the ORS key (if it isn't there) → **Test routing** says "OK — ors: …".
3. Close MockRoute from Recents, reopen it, tap **A → B** right away (without visiting Settings) and tap the map:
   **B appears and the street route is drawn.**
4. Explore → Settings → back → A → B → tap the map: B and the route appear.
5. Streets mode, right after opening the app: taps add legs.

## Re-check for 0.2.1
1. Settings → About shows **0.2.1 (build N, sha)**. N should match the latest green Actions run.
2. Settings → Routing: **clear the ORS key field** (to test the built-in key). The status line says
   "Using key built-in (GitHub secret): N chars, …abcd". Tap **Test routing**: it should say "OK — ors: … route".
   If it shows a 403 message, the GitHub secret value is wrong: re-create it (paste only the key) or just paste the
   key in the field (it is saved immediately).
3. Close MockRoute from Recents, reopen it, go to A → B and set B: the route follows the streets straight away.
4. With A and B set, **pan, zoom and rotate**: A and B stay on their streets.
5. **Drag** A and B: the map doesn't pan while you drag a marker, and it re-routes when you lift your finger.
   Dragging anywhere else pans the map as normal.

## How to verify on phone (Stage 2 test script)
Needs the `ORS_API_KEY` GitHub secret (set before this build) or a key pasted in Settings → Routing.
1. Install the new `app-debug`. Settings ⚙ → Routing: OpenRouteService is selected, and the key field says
   "using the key built in from GitHub secrets" (or paste your key and tap Save key).
2. Map → **A → B**. A green "A" handle sits on your real location. Tap the map about 1 km away: a red "B" appears.
   Within about 1 s a **blue line following the streets** appears, and the sheet shows the distance and
   "OpenRouteService · Walk · ETA".
3. Drag **B** to another street, then drag **A**. The route recalculates after you let go.
4. Tap **Car**, then **Bus**. The route changes to roads that allow cars/trucks; the distance updates.
5. **Streets**: tap "Start at my location" (or tap a first point), then tap 5 points along nearby streets.
   Each tap extends one continuous blue line along the streets (no gaps at the joints).
6. Tap **Undo** twice: the last two legs disappear. Tap one more point: it reconnects from the current end.
7. Turn on **Free draw (no snapping)** and tap 2 points: straight segments are added. Turn it off again.
8. Set the speed slider to about 5 km/h → **Play at constant speed**. The red dot follows the route. Open **Google
   Maps**: your location moves along the streets. Stop when done.
9. No-key fallback: Settings → Routing → paste `x` in the ORS key and Save. A → B now draws a **grey straight
   line** with a red notice ("…refused the request (403)… key invalid…"). Clear the field, Save, and routing works
   again (built-in key). Choosing "Straight lines (offline)" always draws straight lines without any notice.
10. Optional: airplane mode → A → B gives a straight line and an "offline" notice. Previously routed A/B pairs
    still come from the cache.

## Stage 1 test script (passed 2026-11-09)
1. Install the new `app-debug` artifact over the old one (it should update in place, with no uninstall).
2. Open MockRoute. The setup wizard appears (first run after the update). Work through each step with its button
   and return to the app. Steps 1, 2, 3, 4 and 6 should turn green (✓) on their own; step 5 is info only.
3. Tap **All set — open the map**. The world map loads (OpenFreeMap style), then flies to your real location
   (blue dot). The attribution text is visible bottom-right.
4. Pinch/pan the map. Tap the ⌖ button: the map re-centres on the blue dot (spinner while reading).
5. Long-press a spot about 500 m away. An orange marker appears and the bottom card shows lat/lon, distance and
   walking ETA.
6. Tap **Simulate here**. A red dot appears at the marker, the status card says "Holding position · 0.0 km/h",
   and an ongoing notification "MockRoute · Holding position" appears.
7. Open Google Maps and tap its location button. It should show you at the marker. Return to MockRoute.
8. Long-press another spot about 200 m away → **Walk straight to here**. The red dot moves about 1.4 m every second
   along the red line; the card shows "5.0 km/h" and the remaining distance. Google Maps' blue dot follows.
9. Pull down the notification → **Pause**. The card shows "Paused", speed 0. Tap **Resume** in the notification.
   Movement continues.
10. Tap **Stop**. The notification disappears. Within ~30 s Google Maps shows your real position again.
11. Start any simulation again, then open Recents and swipe MockRoute away. The notification disappears and
    Google Maps returns to the real location (≤ 30 s).
12. Not-mock-app check: Developer options → Select mock location app → **Nothing**. In MockRoute tap Simulate
    here. A dialog explains the path and "Open Developer options" works. No crash. Re-select MockRoute afterwards.
13. Settings (gear) → Check setup reopens the wizard; the Google Play services switch is present.
14. Note anything odd (flicker back to the real location, the service killed in the background, style fallback,
    etc.) under "Known issues".
