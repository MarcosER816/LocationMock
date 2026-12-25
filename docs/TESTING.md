# MockRoute device test checklist

Phone: POCO F7 Ultra · HyperOS 3 · Android 16. Build under test: Settings → About (version, build number).
Mark each line **PASS** or **FAIL** and note what you saw. Names are the app's English labels (Spanish in brackets
where they differ a lot).

| Build tested | Date | Tester |
|---|---|---|
| | | |

**Short on time?** Do section 0 only: it covers what is new in 1.2.0 and 1.3.0. The tutorial (0.1–0.5) goes through most of it.

## 0. New in 1.2.0 and 1.3.0
| # | Check | Expected | Result |
|---|---|---|---|
| 0.1 | Open the app after updating | "New here?" at the bottom of the map; **Tutorial** opens five lessons | |
| 0.2 | Do the lesson **Be somewhere else** | The card says each next thing and goes on by itself; the button for it has a yellow outline; at the end the phone is back at its real location | |
| 0.3 | Do **Find and save places**, **Make a route** and **Plan a trip** | The card is also on the search, Speed & time and Trip screens, and hides nothing you need | |
| 0.4 | Do **Walk around an area** | Corners, walls and Preview are recognised one after another | |
| 0.5 | In a lesson, do something else (another tab, start something) | The card says how to go on; **Skip** and **✕** always work | |
| 0.6 | Tap **Search a place**, type a name you know, Search | A list; tapping one shows it on the map with its name | |
| 0.7 | Tap **☆** on a place, give it a name, search again | It is under "Saved places" | |
| 0.8 | In Google Maps: a place → Share → MockRoute | MockRoute opens on that place (or searches its name) | |
| 0.9 | A place → **Go there now** → 🚶 | It walks there along the streets from where you are | |
| 0.10 | **Be here** → **Move by hand**, push the pad | The dot moves that way, faster near the edge; it stops when you let go | |
| 0.11 | A route → **Preview** | A dot runs the whole way on the map in seconds; Google Maps still shows your real place | |
| 0.12 | A route → **Leave** → in a few minutes → **Start** | The phone waits at A and sets off by itself at that time, also with the screen off | |
| 0.13 | While it runs: **At the end** → Go back and repeat | On arrival it turns round and goes back, without a jump | |
| 0.14 | Same route with Walk, Run, Bike, Car | The time changes at once for each | |
| 0.15 | **Speed & time**: move the slider, choose Steady | The time changes with it; the graph gets flatter | |
| 0.16 | Trip: add **Go to a place**, **Stay a while**, **Back to the start** | The times appear by themselves; **Start** runs everything | |
| 0.17 | Trip → Share and open files → open a GPX track | It becomes a trip | |
| 0.18 | Follow button (red dot) on the map while something runs | The map follows the dot; dragging the map stops following | |
| 0.19 | Settings → Español | Everything is in Spanish | |

## 1. Install and setup
| # | Check | Expected | Result |
|---|---|---|---|
| 1.1 | Install the APK over the previous version | Updates in place, data kept | |
| 1.2 | First launch on a clean install | 3 intro screens, then the setup wizard | |
| 1.3 | Setup wizard (Settings → Check setup) | Steps 1, 2, 3, 4 and 6 show a green ✓ | |
| 1.4 | Developer options → mock location app = Nothing, then **Be here** | Clear dialog with a button to Developer options; no crash | |

## 2. Map and look
| # | Check | Expected | Result |
|---|---|---|---|
| 2.1 | Open the app | Dark map, your real location as a blue dot | |
| 2.2 | Open any bottom panel (Route, Area…) | The map still fills at least half of the screen; the panel scrolls | |
| 2.3 | Buttons and chips | Smooth squares, one colour per kind (Route blue, Street by street cyan, Draw freely amber, Area purple, Trip green) | |
| 2.4 | Settings → Language → Español | All texts switch to Spanish | |
| 2.5 | Settings → Units → mph, feet | Distances and speeds in ft / mi / mph | |
| 2.6 | Settings → Map → Light, then Dark | Map changes style both ways | |
| 2.7 | Airplane mode | "No internet" notice; already-seen map areas and saved routes still show | |

## 3. Point and routes
| # | Check | Expected | Result |
|---|---|---|---|
| 3.1 | Tap the map → **Be here** | Google Maps shows you at that point | |
| 3.2 | **Route**: set B, Walk | Line follows streets; coloured green → yellow → red | |
| 3.3 | **Start** | Google Maps follows the route; slow in green parts, faster in red | |
| 3.4 | Gradient vs speed | Tap the line in several places: speeds match the colours | |
| 3.5 | **Route → Street by street**: 5 points, undo twice | Continuous street line; undo removes the last stretches | |
| 3.6 | Stop | Real location back in Google Maps within ~30 s | |

## 4. Traffic (needs a TomTom key)
| # | Check | Expected | Result |
|---|---|---|---|
| 4.1 | Car route across the city, depart tomorrow 08:00 | Longer duration, red congestion markers | |
| 4.2 | Same route, depart 03:00 | Shorter duration, few or no markers | |
| 4.3 | Back to 08:00 | The same answer at once; Settings → Advanced: the number of traffic questions hasn't changed | |

## 5. Areas
| # | Check | Expected | Result |
|---|---|---|---|
| 5.1 | **Area → Building**: tap the corners and the first one again, then start and end | Points sit on the walls | |
| 5.2 | Start it and watch in Google Maps | Stays inside the shape, pauses sometimes, leaves at the end point | |
| 5.3 | **Area → Streets**: draw a neighbourhood | Grey streets appear; Settings → Advanced: street downloads +1 | |
| 5.4 | Start it | Moves only along streets inside the shape | |
| 5.5 | Close and reopen the app | Streets come from the cache (counter unchanged) | |

## 6. Trip (timeline)
| # | Check | Expected | Result |
|---|---|---|---|
| 6.1 | Trip → Route on the map, Walk around a building, Route, Go around some streets | Points named A, B, C, D, E; shared points can't be moved | |
| 6.2 | Editing a step | Other steps shown in grey (real street routes, grey heat for areas) | |
| 6.3 | **Start** right after a change | It works out the times, then starts by itself | |
| 6.4 | Watch the joins between steps | No jump at B, C, D; one continuous run | |
| 6.5 | Notification | Shows "2/4 · …", progress, **Next step**, Pause, Stop | |
| 6.6 | Save, Saved trips, Share the trip, Share as GPX, Open a file | All work; opening another trip asks first if this one isn't saved | |
| 6.8 | Edit a route step: Street by street → tap two points → Done | The step keeps its start; both points are used | |
| 6.9 | Save a trip as "Mañana", save it again | The name keeps its accent; the second time it asks before replacing | |

## 7. GPS signal
| # | Check | Expected | Result |
|---|---|---|---|
| 7.1 | Normal, with Advanced → Show the reported points, walking route | Dot stays within about a metre of the thin white line, without jumps; blue accuracy circle of 3–7 m | |
| 7.2 | Bad, building area | Errors of several metres, some jumps, larger circle | |
| 7.3 | **Be here** for 2 minutes | Dot almost still: it drifts less than a metre | |
| 7.4 | Perfect | Perfect line again | |
| 7.5 | **Wi-Fi scanning comparison:** play a route with Wi-Fi + Bluetooth scanning and Google Location Accuracy ON, then OFF | With them ON the position may flick back to the real one; OFF should be stable. Note the difference | |

## 8. Reliability
| # | Check | Expected | Result |
|---|---|---|---|
| 8.1 | Settings → **Run the 10-minute test**, screen off | "PASS: it kept running all the time" | |
| 8.2 | 2-hour trip with the screen off | Still running at the end; notification progress correct | |
| 8.3 | During a trip: Developer options → mock location app = Nothing | Simulation stops; notification explains how to re-select | |
| 8.4 | Re-select MockRoute, open the app | "… was cut off at N %": **Go on** continues from there | |
| 8.5 | Force stop the app during a trip (App info → Force stop), reopen | The same offer; real location works meanwhile | |
| 8.6 | Swipe the app away from Recents during a simulation | Simulation stops; real location back | |
| 8.7 | Quick Settings tile "MockRoute" | Idle: opens the app and starts the last trip. Running: stops | |
| 8.8 | Long-press the app icon → "Last trip" | Starts the last trip | |
| 8.9 | Start the last trip, stop it, then reopen MockRoute from Recents | Nothing starts by itself | |
| 8.10 | After a HyperOS update | Autostart, battery "No restrictions" and Recents lock still set (Settings → On Xiaomi phones) | |

## 9. Easier and safer to use (1.1.0)
| # | Check | Expected | Result |
|---|---|---|---|
| 9.1 | Move the map somewhere, open Settings, go back | The map is exactly where you left it, at once | |
| 9.2 | Route open → phone's Back; then Back again | First closes Route, then leaves the app | |
| 9.3 | Place: tap the map, then **Be here** twice quickly | The button shows "Starting…" with a spinner; it starts once, with a small vibration | |
| 9.4 | While it runs: tap the map, press and drag | Nothing of your route changes; Route / Area… are hidden until you stop | |
| 9.5 | Street by street, 4 points → **Clear** → **Undo** | The points come back | |
| 9.6 | Trip → **Route on the map** | The map opens at once on the new step; **Done** is off until you set the end; **Cancel** removes the step | |
| 9.7 | Trip → **Delete** a step → **Undo** | The step comes back as it was | |
| 9.8 | Start a trip, open Trip | It says that something is running; editing is off; **Stop** works | |
| 9.9 | Stop a trip half-way → **Continue** | It goes on from the same place | |
| 9.10 | Developer options → mock location app = Nothing, back to MockRoute | "One thing is missing" with **Set up** on the map; it goes away once MockRoute is selected again | |
| 9.11 | Area → Building: close the shape, tap two walls | The first tap sets the start, the second the end | |
| 9.12 | Watch while you place, hold and drop A or B | The marker pops, grows while held; a light vibration when picked up and dropped | |
| 9.13 | Set your own time for one route, then make a different one | The new route is automatic again | |
| 9.14 | Tap **Shuffle** until you like the time, switch **Shuffle keeps the time** on, Shuffle again | The time stays; the speeds on the way change | |
| 9.15 | Walk route longer than 30 km | It says that it is too long, without a crash | |

## 10. Not automated
There are no Compose UI tests in CI (no emulator step is feasible in this setup): sections 0–9 are the manual
replacement. `:core` logic is covered by unit tests that run on every push.
