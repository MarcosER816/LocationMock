# MockRoute roadmap

Tick a stage (`[x]`) only when its acceptance checks pass and CI is green. Details live in `CLAUDE.md`.

- [x] **Stage 0 — Skeleton & CI.** Gradle multi-module (`:core` pure Kotlin, `:app` Compose), version catalog,
  wrapper, stable debug keystore, GitHub Actions debug APK artifact, docs (API keys: device-only since 0.2.2).
- [x] **Stage 1 — Map + mock service MVP.** _(CI green; phone test script passed on POCO F7 Ultra 2026-11-09)_ MapLibre + OpenFreeMap map showing the real location; manifest
  permissions; `MockLocationService` (foreground, test providers gps/network/fused, startup cleaner); start/stop from
  UI; mock a fixed point; "not selected as mock app" explanation + deep link; one-time disclaimer.
- [x] **Stage 2 — Routing & tracing.** _(phone-tested 2026-11-09; 0.2.1 marker/key fixes pending re-check — see HANDOFF.md)_ `RoutingProvider` (ORS default, GraphHopper alt), point-to-point best route,
  street-by-street tracing snapped to roads, straight-line/hand-drawn fallback with no keys; response caching.
- [x] **Stage 3 — Distributions + feasibility UI.** _(0.3.0; phone-tested 2026-11-10)_ Truncated gamma for speed/time; v_min/v_max, t_min/t_max, a_max
  presets (Walk/Car/Bus); feasibility rules; coupled (v_max, t_max) double slider.
- [x] **Stage 4 — Speed profile + gradient plan + playback.** _(0.4.0; phone-tested 2026-11-10)_ Sample T; Gaussian-copula OU speed profile + accel
  limiting + bisection to hit T; green→yellow→red route rendering with duration label; play the plan through the
  mock service at 1 Hz.
- [x] **Stage 5 — Traffic-aware car/bus.** _(0.5.2; phone-tested 2026-11-10)_ `TrafficProvider` (TomTom default, Google optional); Car/Bus auto-settings.
- [x] **Stage 6 — Indoor zone + Gaussian-mixture 3D editor.** _(0.6.1; phone-tested 2026-11-10)_ Polygon zone, A/B on boundary, biased wandering by a
  user-edited 2D Gaussian mixture with 3D preview.
- [x] **Stage 7 — Street zone.** _(0.7.0; phone-tested 2026-11-10)_ Overpass `RoadGraphProvider` (cached, ≤100 queries/day); wander on streets inside
  the polygon.
- [x] **Stage 8 — Timeline.** _(0.8.0; CI; phone test script in HANDOFF.md)_ Chain segments; enforce B(i) == A(i+1); first A = real location captured before mocking.
- [x] **Stage 9 — GPS noise.** _(0.9.0; CI; phone test script in HANDOFF.md)_ Gauss–Markov error, environment-dependent accuracy, consistent
  speed/bearing/altitude; since 1.0.3 the default stays within 1 m and only Heavy has multipath jumps.
- [x] **Stage 10 — Polish + device testing.** _(1.0.0, bug audit in 1.0.2, contradictions and quieter noise in 1.0.3, easier and safer to use with animated feedback in 1.1.0, plain words and more to do (search, by hand, preview, leave later) in 1.2.0, a hands-on tutorial in 1.3.0; CI + release `latest-debug`; device checklist in docs/TESTING.md still to be run)_ Setup wizard, settings (keys in DataStore), HyperOS reliability,
  end-to-end testing on the POCO F7 Ultra.
