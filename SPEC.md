# Bear: Spec

## Brand brief
> **Bear.** Bear and forbear.
>
> *Durum patientia frango*: By patience I break what is hard.
>
> Training as a lifelong practice: bear the load, forbear the shortcuts. An honest, simple record of the whole person, built for the long game. No gimmicks, streak-shaming or hype.
>
> Logo: 'BEAR' in Archivo Black capitals with a small bronze anvil as the full stop. The anvil bears every blow and stays the same.

Use this brief to guide every design decision.

### Design details
- Logo: the `BearWordmark` composable (`ui/BearWordmark.kt`): "BEAR" in Archivo Black capitals with the bronze anvil (`drawable/bear_anvil.xml`) as the full stop, 0.38 × font size wide, on the baseline.
- Motto: "Durum patientia frango" (`BearMotto`): Cormorant Garamond italic, softened bronze, small and discreet (14sp), beneath the wordmark on the Home header and the About screen only.
- Colours: background #121212, bronze accent #A8875A, text and wordmark #E9E3D7 (tokens in `ui/theme/Theme.kt`, window colours in `res/values/colors.xml`). Dark only; no purple.
- Fonts (bundled in `res/font`, SIL OFL licences in `/licenses`): Archivo for the UI, Archivo Black for the wordmark, Cormorant Garamond italic for the motto, and Barlow Semi Condensed Light for numbers only (set tiles, clocks, big figures: `TextStyle.numerals()`, or `BigNumber`, which puts the unit small beside it). Never for words.
- Icon: adaptive icon (`res/mipmap-anydpi/ic_launcher.xml`), the bronze anvil centred on #121212 well inside the safe zone (`drawable/ic_launcher_foreground.xml`), plus a monochrome layer for themed icons.
- Muscles worked: `domain/Muscles.kt` (hand-checked for seeded exercises) + `assets/exercise-muscles.json` (trimmed free-exercise-db, public domain) via `data/MuscleData.kt`.

## Principles
- Strong-level simplicity: logging a set takes 1–2 taps, and extras never clutter the workout screen.
- Built for the gym floor: big tap targets, one-handed use, dark theme by default, works offline.
- My data is precious: local-first, regular backups, history is never lost.
- Units: kg, km, °C.

## Stack
Kotlin, Jetpack Compose, Material 3, Room (SQLite), Health Connect (Phase 3). Minimal dependencies.

## Phase 1: Core logger
- [x] Exercise library with these types: weight × reps; bodyweight with added or assisted load (chin-ups); timed holds (dead hangs, isometrics); load × distance (sled push). Custom exercises allowed.
- [x] Templates, seeded with:
  - Session 1, Athletic Lower: trap bar deadlift, Bulgarian split squat (alternative: goblet squat), sled push, step-down isometric, seated calf raise
  - Session 2, Push/Pull Upper: dead hang, chin-up, horizontal press, row, overhead press, face pull, cable crossover
  - Wednesday: basketball or conditioning
- [x] Workout screen: last session's numbers beside each set, tap to complete a set, auto rest timer with vibration and notification, plate calculator with configurable bar weights (including trap bar)
- [x] Timed sets (bike or run intervals, holds) count down their seconds first, then tick themselves and roll straight into the rest, then the next set: 15 s on, rest, 15 s on… with the horn at each change. "Done" ends a set early, "Stop" ends the run.
- [x] Create an exercise from any exercise picker (mid-workout, templates, swaps): "＋ Create" with name, type and rest, guessed from the name; reuses an existing or archived exercise of the same name.
- [x] Training report: pick a period (this block, or the last 4/6/8/12 weeks) and share, copy or save one Markdown report: the program, every session, progress per exercise, hard sets per muscle, conditioning, sleep, HRV, bodyweight, check-ins and niggles, ending (optionally) with a request for the next block and the JSON format Bear imports. Made for pasting into a chat with Claude.
- [x] Workout screen, game-day feel: ticks fill with bronze and one firm buzz; rest as a shot clock (last 5 s count in bronze); arena-horn buzzer with a TIME flash (horn / beep / buzz only); the current exercise bright, finished ones folded; finish summary that counts up
- [x] History, PRs, estimated 1RM (Epley, counting reps left in the tank when a set is rated), per-exercise progress charts
- [ ] Import training templates from a CSV or JSON file (preview first; exercises matched by name, new ones added; nothing existing changed)
- [ ] Supersets and warm-up exercises in templates (set in the template editor or the import file): partners go back to back with the rest after the round; warm-up sets don't count for progress or PRs (database v5)
- [x] Strong CSV import (I'll attach an export; make the parser tolerant) — tested with sample files; confirm with a real export
- [x] Export and backup to JSON + CSV via the share sheet; Android Auto Backup on
- [ ] Daily backups compressed (about 0.9 MB instead of 5.7) and the last three kept, so Android's cloud backup stays under its 25 MB limit; "Undo the last restore" on the backup screen
- [x] Error log screen showing recent crashes and errors, with a copy button

## Phase 2: Extras
- [x] Sauna log: rounds, minutes, °C, cold contrast; prefilled with 3 rounds × 12–15 min at 80–100°C
- [x] NEAT: treadmill timer plus manual entry; weekly target of 3–4 sessions × 60 min
- [x] Conditioning: what you did (Rower, Bike, Stairmaster, Sled, Circuit, Run, Other) + duration + session RPE (1–10). Stairmaster also logs floors climbed (about-steps, metres up, floors/min, weekly floors and best session; database v7), and is an exercise you can add to a workout (minutes × floors)
- [x] Gear tracker: shoes, shirts, shorts and so on; default gear per session type; wear counted by sessions and age; replacement nudges at a set lifespan
- [x] Sleep: tap at bed and wake, rate quality 1–5
- [ ] Sleep tracking: phone on the mattress, time asleep from movement (settling, restless spells, up early), on-device YAMNet snore detection, smart alarm that rings when you stir in a wake window. No stages or score: a phone can't measure those
- [x] Bulletproof wake-up alarm: held by Android itself (rings even if tracking is closed), louder fallbacks, tracking resumes after being closed, alarm checks + test alarm
- [ ] The alarm works like a clock app's: the switch, time and weekdays set it with Android straight away (with or without tracking), it sets the next one by itself, keeps its clock time when the clocks change or you travel, and the screen shows when it will ring
- [ ] Morning screen after the alarm (or "Stop · I'm awake"): opens check-in, bodyweight, supplements and HRV on one screen (can be switched off on the Sleep screen)
- [ ] Pedometer: daily steps from the phone's step counter
- [ ] NEAT treadmill walks add their steps to the day: estimated from minutes × your pace, minus what the phone counted during the walk (database v6)
- [x] Morning check-in: sleep, soreness, energy (1–5 each)
- [x] Niggle log: tap a body map region and side, severity 0–10, notes
- [x] Bodyweight log with 7-day average; target 98 kg
- [x] Protein quick tally with presets; target 160–175 g/day
- [x] Daily supplement checklist (editable list)
- [ ] Fuel: six daily food rules on a Today card (fruit as a 0–2 stepper, chips ticked unless unticked, shake ticks itself after a workout and drops out on rest days), goal "5 of 6 most days", week view, editable snack list (favourite, reorder, archive), afternoon snack prompt with Log it / Something else / Skip today (weekday and weekend times), Settings → Fuel (rules, prompt, Maintenance/Cut phase). Not a calorie counter; items carry optional kcal and protein for later (database v8)
- [ ] Supplement reminders: a daily time per supplement and a one-off "remind me in…" timer; the notification lists what's left, with Taken and In 30 min buttons

## Phase 3: Data and dashboard
- [ ] Health Connect: read steps (and sleep if available) — deferred; using the phone pedometer instead
- [x] Dashboard: sessions vs a 7-per-month target, weekly load (session RPE × minutes) with spike flags, sauna and NEAT minutes, bodyweight trend, protein adherence, sleep vs performance
- [x] Jump height test: record slow-mo video, step through frames, mark takeoff and landing; height = g·t²/8 — confirm with a real slow-mo video
- [x] Venue profiles: equipment per gym, with automatic exercise substitutions when something's missing
- [x] Travel mode: hotel-gym versions of my sessions

## Phase 3b: Analytics without wearables
Methods from published exercise science, built into the app (no copied code). Honest about uncertainty; no streaks or scores for their own sake.
- [x] Muscles worked per exercise (free-exercise-db vocabulary, public domain) and an optional RPE per set
- [x] Estimated 1RM that counts reps left in the tank (one Epley formula everywhere; it replaced the RTS table, which disagreed with it) and a suggested load for a target RPE
- [x] Hard sets per muscle per week
- [x] Fitness and fatigue (Banister model) from session RPE × minutes, as the main training-load view
- [ ] Fatigue is fair from the first weeks, read at the start of the day; "heavy" means more than your own weeks usually reach, however often you train; a forgotten Finish ends at the last set; an unrated session gets the usual rating
- [x] Sleep debt (a balance over the week: long nights pay back short ones) and regularity
- [ ] Muscles read from the movement in the name, so custom exercises count too; the ones that can't be placed are listed on Insights
- [x] Strength trends with gentle plateau flags
- [x] Daily readiness on Today, built from sleep vs your baseline, check-in, fatigue and niggles (and HRV when available), always showing its reasons
- [ ] HRV judged by the week: 7-day average against your own normal range (60 days, ± half a standard deviation, wider with few mornings, around whatever time you usually measure), never one morning
- [x] Morning HRV and resting heart rate with the phone camera (fingertip, 1 min of clean signal, exposure locked, pauses if your finger slips, live pulse and buzzes, quality-checked)
- [x] Weekly summary
- [x] Soft "bento" look across the app: rounded cards with a faint glow, big light numbers; Today as a grid of tiles (readiness gauge, sleep, steps, HRV) that count up and draw in once when it opens

## Phase 3c: Workout screen and a sharper look (designed on a prototype; build after sign-off)
- [ ] The exercise you're on is always at the top: finish it and the next slides up, the rest wait below as one-liners, finished ones fold away underneath. Leaving the screen and coming back never loses your place
- [ ] Exercises done together share one card and run as rounds; any exercise can be started now or added to the round mid-session, and a half-done one keeps its sets and waits first in line
- [ ] Under each lift's name, a small stack of fine print: Target, Suggested, Previous, Est. 1RM (never spread across the top as tiles). The 1RM shown is the number the suggestion is worked out from, and once a set today is rated both follow today. Tap it for why
- [ ] Good news is a mark, not words: a small arrow when a set beats last time, a small trophy for a record. No "New best" labels
- [ ] Colours: green, amber and red only for how the body is doing; bronze for everything else
- [ ] The rest and work clock has its own place at the bottom and never moves the sets; tap it for a full-screen ring. "How hard?" sits with it
- [ ] Timed sets count down in supersets too, and "/side" holds count side 1, ten seconds to switch, side 2
- [ ] Tap a number for a small card (how it's going, the last 12 weeks, a way through to the full report where there is one) instead of opening a page
- [ ] Keep today's fine look: thin numerals, outlined pills, soft bronze glow, small effort circles; tap areas at least 48 dp whatever the drawn size. Motion only when something happened, 160 to 450 ms, off when the phone asks for less motion
- [ ] Sets logged as reps on a timed or distance exercise (old imports) show their reps, not "0 s" or "0 m"
- [ ] One exercise under two names is joined, keeping every set: clear cases once by itself ("DB Row" and "Dumbbell Row"), any other from Edit exercise; imports find the one you have. Exercises logged the wrong way (metres or holds typed in as reps) are corrected once. A safety backup is made first

### Charts and main screens (mock-up approved; tick once confirmed on the phone)
- [ ] Every chart shares one look: thin line or slim bars, round numbers at the side, dates below, the target or usual named on the chart. It draws in once when it comes into view, and touching it (tap or slide) shows the exact value and date
- [ ] Today: readiness as a ring of six parts (sleep, energy, soreness, load, HRV week, niggles) with the call in the middle; tap a part for why, its last weeks, and a way through. Load this week by day against a usual week; main lifts as one line each
- [ ] A lift's page answers "am I getting better?" first: the number, the change on the 4 weeks before, the line over 4 weeks, 12 weeks, a year or everything with new highs ringed, then best set, sessions, hard sets a week, records and every session
- [ ] Insights: the week in three dials (sleep against need, HRV against your normal range, fatigue against your average), then a chart each for HRV, sleep, bed and wake times, fitness and fatigue, load by week, hard sets per muscle and strength
- [ ] Weekly summary and training report open with the picture (load, sleep, lifts), then the words
- [ ] Every page has one look: the same text sizes, slim numbers, margins, cards, buttons and links, set in one place and checked at every build. No bold, no emoji, no wide tiles

### The block: main lifts and what's left this week (tick once confirmed on the phone)
- [ ] Main lifts: 6 to 8 kept for the whole block. Bear suggests them from your own sessions (the big ones you repeat, across different muscles), or you choose. Today shows each with its line; one skipped in its own session, or not done for a whole round of sessions, says so and offers to go into the next workout
- [ ] Did it move? Said only when it's past that lift's own ups and downs, never first session against last. A bodyweight lift counts only when the reps you had left agree
- [ ] Left this week: pick two or three muscles to push and the hard sets a week to reach (10 to start). The card shows what's done, what the sessions still to come will add, and what's short, with one tap to add sets of an exercise you already do (at most 3 at a time, never past 5 of one exercise)
- [ ] Sets you add wait under Next session, can be dropped there, and go into the next workout you start, once
- [ ] The training report and the next block's import carry both: how each main lift did, hard sets for the pushed muscles, and `"main": true` and `"push"` in the import

### Checked against 2026 research (tick once confirmed on the phone)
- [ ] Small lifts rest 90 s to start with, not 60; rests you or a program set stay as they are
- [ ] This block says how many days apart the main lifts come up when it's well short of twice a week, and the report asks for the ones that matter most in more than one session
- [ ] 9 sessions a month to start with, about two a week
- [ ] Sauna: cold contrast starts switched off; switched on, it says that regular cold plunges straight after lifting can slow muscle growth

## Phase 4: Claude
- [ ] Program review reminder: after a set number of weeks on a block (default 6), prompt a review
- [ ] Chat that proposes program changes as a diff I approve (in-app API vs MCP connector: decide later)
