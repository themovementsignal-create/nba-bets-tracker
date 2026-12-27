# Bear: working on this repo
- Read SPEC.md first. Work one checkbox at a time, and tick it off once it's working.
- I build and test only from my phone via GitHub Actions. Keep main building at all times. Make small, focused commits.
- I'm not an Android developer, but I'm analytical. Explain decisions briefly, in plain language.
- Data safety: every Room schema change needs a proper migration. Never use destructive migration fallbacks. Never change the signing setup or package name (`com.muir.bear` is final). Never commit secrets or keystores. `ci/guardrails.sh` and `.claude/hooks/guard.sh` enforce these.
- Ask before adding a major dependency or changing the architecture.
- After each change, tell me exactly what to test on my phone.

## Verify before every push
- `bash ci/check.sh`: guardrails, compile (app and emulator tests) and all unit tests, about 15 s warm. Add `--lint` when touching resources, the manifest or many files. Don't push red.
- The cloud environment "nba-bets-tracker" installs the Android SDK at start (setup script); if `local.properties` is missing, write `sdk.dir=/opt/android-sdk`.
- New logic goes in `domain/` with a unit test in `app/src/test/`. Flows that touch the database (backup/restore, import, workout lifecycle) are covered in `app/src/androidTest/DataFlowsTest.kt`, which runs only on CI's emulator.
- Maven Central sometimes answers 429 here; `ci/check.sh` retries.

## Branches and main
- Work on the session's branch. Never push to `main` yourself; when a change is ready, open a PR (when asked) and say so. Sessions run in parallel, so merge the latest `main` into the branch before a PR.
- Before a PR is merged, check `ci-screenshots/<branch>/` (screens, `tour-result.txt`, `errors.log`).

## Database
- Room, `data/AppDatabase.kt`, currently v8; schema JSON for every version is committed in `app/schemas/` (the build regenerates it: commit the new file with the change).
- History: v2 sleep tracking, steps, conditioning kind · v3 muscles per exercise, RPE per set · v4 HRV · v5 supersets and warm-ups · v6 NEAT steps · v7 Stairmaster floors · v8 Fuel tables. All AutoMigrations.
- An entity change needs a version bump, a migration, the schema JSON and an `upgradeFromV<old>` case in `MigrationTest` (guardrails fail without them).
- Settings are text rows in `setting`; typed ones (with their defaults) are in `data/Prefs.kt`: read `Prefs.X.state()` in a screen, `dao.get(Prefs.X)` elsewhere.

## Code map (`app/src/main/java/com/muir/bear/`)
- `data/`: entities (`SetKind`, `ExerciseType`… as stored strings), DAO, seed, `Prefs`, `MuscleData`.
- `domain/`: pure logic, all unit-tested: plates, set scoring (`SetMath`), weekly load, Strong CSV, template import (incl. the `bear-program/1` JSON), training report (`BlockReport`), muscles, insights, readiness, PPG, Fuel, stairs, horn.
- One home per calculation; screens never work these out themselves: 1RM `domain/Strength` (Epley on reps done + reps left; PRs in `setScore` use reps done only and take your bodyweight, `LocalBodyKg` in a screen), session minutes and load `domain/TrainingLoad`, fatigue `Insights.fitnessFatigue`, then `carriedInto` (start of the day) and `form`, HRV `domain/HrvTrend` (the week, never one reading), hard sets `volumeSets` in `InsightsScreen`, muscles `Muscles.lookup` (own list → exact name → movement → close name), a step reading's day `domain/StepDay`. The choices were checked against real training data and must suit anyone, not one person: `AnyUserTest` runs them on hundreds of made-up people (false alarms and real changes caught). Change one only with numbers, and never add a constant tuned to one body, phone or schedule. A starting value that comes from research (sets a week, rest, sessions a month) names its source in a comment where it is set.
- `MuscleData.correctOnce` (muscles) and `ExerciseTidy.tidyOnce` (types, one exercise under two names; rules in `domain/ExerciseFixes`, only clear cases, safety backup first) each run once, marked by a setting; a new round needs a new key. Match names with `ExerciseNames.Index`, never `==`: "DB Rows" is "Dumbbell Row".
- The order of a workout is worked out from its saved sets by `domain/WorkoutFlow` (what's on top, whose turn it is in a superset, when to rest, "do this now", "do later", joining and splitting), never kept in the screen; each-side targets are `domain/Rounds`. The fine print under a lift (suggestion, 1RM) is `domain/NextLoad`, its 12-week card, its page and its row in a list `domain/LiftTrend` (one verdict for all three); the ring on Today `Readiness.board`; whether a lift moved over a block `LiftTrend.block` (the block page and the report both ask it); a usual week `Insights.usualWeek`; what an empty box stands for, records and "beat last time" are in `SetMath` (`filled`, `recordIn`, `beats`).
- The block: `domain/MainLifts` (which lifts to suggest, when one was missed) and `domain/WeekPlan` (hard sets left this week, what to add), loaded once by `ui/BlockData.kt` for Today, `BlockScreen` and the workout. Choices are settings (`Prefs.MAIN_LIFTS`, `PUSH_MUSCLES`, `PUSH_SETS`; `NEXT_EXTRAS` holds sets waiting for the next workout, used by `Actions.startWorkout`). A setting that holds exercise ids must be moved in `ExerciseTidy.join`.
- `io/DataIO.kt`: backup/restore (every table, read from the database itself), CSV export, Strong import. Daily copies are gzipped and only three kept (`domain/Backups`): Android drops the whole cloud backup if the app's data passes 25 MB.
- `ui/`: Compose screens, one file per screen (`Screen` + routing in `AppRoot.kt`; shared bits in `Components.kt`, `LogScreens.kt`). The workout screen is `WorkoutScreen` (list, order, dragging) + `WorkoutEntry` (one exercise with everything its card shows) + `WorkoutCards` + `WorkoutSetRow` + `WorkoutDock` (clock and "How hard?") + `RestClock` + `WorkoutDialogs`. `LiftScreen` is one exercise over time; `ReadinessCard` is the ring on Today. Small drawn marks (trophy, arrow, tick) are in `Marks.kt`; never emoji. Screens read the DAO directly (no ViewModels).
- Every chart is one of the few in `ui/Charts.kt` (line, bar, span, scatter, spark, ring): never draw another in a screen. They draw in once, are read by touch, keep room for their own labels, and use round numbers from `domain/ChartScale`. Bronze is data; green, amber and red only for how the body is doing, always beside a word.
- `timer/`: rest timer service; timed sets run work → rest → next set by themselves. `Buzzer` plays the horn from `domain/Horn.kt`.
- `sleep/`: overnight tracker and `WakeAlarm.kt` (AlarmManager.setAlarmClock, its own service; direct-boot aware, state in device-protected storage, so keep the Room database out of that path: `Graph.db` is lazy for this reason). The alarm settings are the plan (`domain/AlarmPlan`); after changing them call `WakeAlarm.sync`, which copies the plan to that storage and has Android hold the next ring. The tracker never sets the alarm, it only rings it early or skips it when you're up. YAMNet snore model in `assets/yamnet.tflite` (Apache-2.0).
- Hours slept everywhere come from `domain/SleepNights` (time asleep, one entry per day), never `wakeAt - bedAt`. The movement rules in `SleepAnalysis` were set on 80 real nights; if `awake()` changes, bump `MEASURE` in `SleepTracker` so old nights are worked out again. The `score`, `deepMin`, `lightMin` and `remMin` columns are old guesses, no longer written or shown.
- `steps/` pedometer · `hrv/` camera pulse (exposure locked once the finger is on) · `reminders/` supplement reminders (one exact alarm) · `fuel/` snack prompt alarm and Fuel store.

## Project facts
- App name **Bear** (launcher label in `res/values/strings.xml`). Brand and look: SPEC.md's brand brief and "Design details"; always use `BearWordmark` for the logo, never redraw it. Dark only; colours and fonts in `ui/theme/Theme.kt`. Avoid purple.
- Versions in `gradle/libs.versions.toml`. Lint findings that predate CI are in `app/lint-baseline.xml`; only new ones fail.
- `build.yml`: guardrails, unit tests, lint and a signed release APK on every push; on `main` it publishes a GitHub Release `build-<run>`. versionCode = run number. Signing secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- `ui-tour.yml` (every branch but `main`): emulator run of `MigrationTest`, `WakeAlarmTest`, `DataFlowsTest`, `ChartMotionTest` (charts with animations on, which the tour has off) and `UiTourTest`; results go to `ci-screenshots/<branch>/`.
