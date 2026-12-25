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
The first time, follow the setup until every step is green (Settings ⚙ → **Check setup** opens it again). After that,
the map offers a **tutorial**: five short lessons that you do yourself on the real map, with a card that says the next
thing to do and a yellow outline on its button. You find it again under the **?** button on the map (**How it works**),
together with one page that explains everything below. The app is in English and Spanish.

The bar at the top says what you want to do: **Place**, **Route**, **Area** or **Trip**.

### Place: be somewhere else
Tap the map, or tap **Search a place** and type a name, an address or coordinates. Then:
- **Be here:** the phone says it is there, at once.
- **Go there now:** it travels from where you are, along the streets: Walk, Run, Bike, Car or Bus.
- **Plan a route**, **Add to the trip**, **Copy** the coordinates or see it in **Google Maps**.
- **☆** saves the place with a name (Home, Work…); saved places and your last searches appear in the search.

You can also share a place **from Google Maps to MockRoute**, or open a map link with it.

While the phone is somewhere, **Move by hand** shows a round pad: push it where you want to go; the further from the
middle, the faster.

### Route: go from A to B
A is your location; tap the map (or search) to set B. Drag A or B to change them. Three ways to make it:
- **Best way:** the app finds the way.
- **Street by street:** tap corner by corner; the path follows the streets.
- **Draw freely:** straight lines between your points.

The colours show the speed: green = slowest, yellow = average, red = fastest. Tap the line to see the speed and the time
at that spot. **Preview** plays the whole way in 15 seconds on the map without telling the phone. **Leave** sets when to
go (today, tomorrow or in 2 days). **Shuffle** does the same route a little differently. **Start** makes the phone travel.

**Speed & time** is automatic: the time the map service gives, or the usual traffic for cars and buses. To change it,
move one slider from **Slower** to **Faster**, or tap − and +; **How even** says how much the speed changes on the way.
**Fine tuning** has the exact limits, the curves and the acceleration. What you change is for that route only.

### Area: walk around
Tap the corners and tap the first one again to finish. **Building** walks freely inside the walls; **Streets** goes only
along the streets inside it. Then tap where it starts and where it ends. You can add **favourite spots**, where you spend
more time.

### Trip: a whole day
Join several steps: **Go to a place**, **Route on the map**, **Stay a while**, **Walk around a building**, **Go around
some streets**, **Back to the start**. Each step starts where the one before ended, so only the first and the last one
can be deleted. The app works out all the times by itself. Trips can be saved, shared with another phone, or exported as
GPX; a GPX track from another app can be opened as a trip.

### While it runs
The card on the map and the notification have **Pause** and **Stop**. **Stop** (or closing the app from the recent apps)
gives the phone its real location back. **At the end** decides what happens on arrival: stay there, go back and repeat,
or stop by itself. If the phone closes the app during a trip, the map offers to go on when you come back.

### Settings
- **GPS signal:** Normal (the default) drifts slowly within a metre, as Google Maps shows a real phone. Very good: half of
  that. Perfect: the exact point. Bad: several metres off, with jumps and gaps.
- **Language, units and map** (dark or light), keep the screen on, vibration.
- **Running in the background:** a 10-minute test that tells you whether the phone stops the app.
- **Advanced:** for special cases; everything works without it.

## Optional free keys (stored only on your phone)
Without keys the app works with straight lines. To follow the streets and know the traffic, paste them in **Settings →
Routes and traffic** (saved as you type; never in this repository or the APK):
- **OpenRouteService** (openrouteservice.org): routes along the streets. **Test the routes** checks it.
- **TomTom** (developer.tomtom.com): the usual traffic for cars and buses. One route uses at most 12 of the 2,500 free
  daily questions, and the answer is reused for 7 days.
- **GraphHopper** (graphhopper.com): only if you choose it instead of OpenRouteService, in Advanced.

## What leaves the phone
Only what each service needs, and only when you use it: the points of a route (OpenRouteService or GraphHopper, TomTom),
the outline of a street area (OpenStreetMap's Overpass), the map you look at (OpenFreeMap), and the text you search, after
you tap Search: the phone's own search (Google) and, if it finds nothing, Photon (OpenStreetMap data) with the map's
position rounded to about 10 km.

## Developing
- `./gradlew :core:test` — pure-Kotlin logic tests (no Android SDK needed).
- `python3 tools/check_spanish.py` — lists texts without a Spanish translation.
- `./gradlew :app:assembleDebug` — needs an Android SDK (platform 36); CI does this on every push.
- Agents: read `CLAUDE.md`, `docs/ROADMAP.md` and `docs/HANDOFF.md` first.
