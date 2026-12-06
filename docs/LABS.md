# Dayrise Labs: learning the codebase by hand

> A self-paced lab handout, in the style of a CS course. Each lab has **objectives**, **pre-lab reading**, **tasks** (hints, not answers), **checkpoint questions** to answer in your own words, **stretch goals**, and a **hand-in**: a branch and PR. Do them in order; later labs assume earlier ones. No AI. Use Android Studio, the docs, `adb` and the tests.

---

## Lab 0: Setup and orientation (about 1 hour)

**Objectives:** build, test and install without touching your everyday app; get around the code quickly.

**Pre-lab reading** (in this order):
1. `data/model/Models.kt`: `Habit`, `Entry`, `HabitType`, `ScheduleType`, `DaysMask`
2. `domain/HabitLogic.kt`: skim the function names only
3. `DayriseApp.kt`: find `container`, which wires the app's parts together
4. `ui/nav/Routes.kt` and `ui/nav/DayriseNavHost.kt`

(All paths are under `app/src/main/java/com/repdayrise/app/`.)

**Tasks:**
1. Run `gradlew :app:testDebugUnitTest`. Open the HTML report under `app/build/reports/tests/`.
2. Run `gradlew :app:installPreview`. That installs **Dayrise Preview**, which has its own data. Use it for every lab; leave your everyday app alone.
3. Learn three shortcuts: Ctrl+B (go to declaration), Alt+F7 (find usages), Ctrl+Shift+F (search everywhere).
4. Starting from the home screen's habit check button, trace a tap all the way to the database using only Ctrl+B. Write down each file you pass through.

**Checkpoint questions:**
- What is `EntryMap`, and why does nearly every `HabitLogic` function take one?
- What's the difference between `Habit.goal` and `Habit.effectiveGoal`?
- How does the UI find out when data changes? Look for a `Flow` in `HabitRepository`.

**Hand-in:** a `docs/notes/lab0.md` with your tap trace and your answers.

---

## Lab 1: Make the database safe (do this before any schema change) (2–3 hours)

**Why:** `data/db/DayriseDatabase.kt` has `version = 1`, `exportSchema = false` and `fallbackToDestructiveMigration(dropAllTables = true)`. **If you change a table and bump the version, Room deletes every habit and entry.** On your everyday app, that means losing your history.

**Objectives:** Room schema export, migrations and backups.

**Pre-lab reading:** `data/db/Entities.kt`, `data/db/Daos.kt`, `data/DataBackup.kt` (`export`, `inspect`, `import`), and the Android docs page "Migrate your Room database".

**Tasks:**
1. Turn on schema export: set `exportSchema = true` and give Room a schema directory in `app/build.gradle.kts` (look up the Room Gradle plugin's `room { schemaDirectory(...) }`). Build, then find `schemas/.../1.json` and commit it.
2. Remove the destructive fallback. Write a comment saying why it's gone.
3. Test a backup round trip on the preview build: export, add a habit, import, and confirm the added habit is gone and the rest came back.
4. Read `DataBackup.import`. What happens to a backup field the app doesn't recognise? What about a missing one?

**Checkpoint questions:**
- Without the fallback, what does Room do on a version mismatch with no migration?
- Why does the exported schema JSON belong in git?
- The future phone↔Windows sync needs `uid`/`updatedAt`/`deletedAt` on records. Which tables would get them, and why is `deletedAt` better than really deleting rows?

**Hand-in:** PR "Make the database safe to migrate".

---

## Lab 2: A new icon and colour (1–2 hours)

**Objectives:** resources, lookup tables, a first test.

**Pre-lab reading:** `ui/components/HabitIcons.kt` (`object HabitIcons`, `get(key)`), `ui/theme/Color.kt` (`object HabitColors`, `of(index)`), `app/src/test/.../HabitColorsTest.kt`.

**Tasks:**
1. Add a new icon key, such as `"guitar"`. Find every place a user picks an icon (Alt+F7 on `HabitIcons`).
2. Add a colour to `HabitColors`. Check it in light and dark themes.
3. Extend `HabitColorsTest` so it covers your colour.

**Checkpoint questions:**
- Icons are saved as a **string key** but colours as an **index**. What happens to existing habits if someone reorders the colour list? Which approach is safer?
- What does `HabitIcons.get` do with an unknown key, and why is that important for backups?

**Hand-in:** PR.

---

## Lab 3: Lock screen widget polish (2–3 hours)

**Objectives:** Glance, `LocalSize`, bitmap rendering, One UI's lock screen rules.

**Pre-lab reading:** `widget/LockWidget.kt`, `widget/WidgetRender.kt` (`bitmap`), `res/xml/lock_widget_info.xml`, `res/xml/lock_widget_info_oneui.xml`, `res/values/samsung_widget_attrs.xml`.

**Background (worked out during today's session):**
- One UI only lists a widget on the lock screen if it has the `samsung.appwidget.monotone.info` meta-data.
- The lock screen row is one cell tall, so 1x1 (`widgetSize` 1) and 2x1 (2) are the only sizes.
- `allowMultipleSizes` merges the sizes into one picker entry.
- One UI recolours white to the clock colour.

**Tasks:**
1. **Bug:** when everything's done, the 2x1 shows "5 of 5" instead of "All done". Find why; hint: the `compact` flag in `label()`. Fix it.
2. Give the 1x1 a tiny arc above the percentage, reusing `sunArc`. Tune `stroke`/`sunR` so it reads at about 57dp.
3. Change the clock colour in the lock screen editor and confirm the widget follows it.
4. Run `adb shell dumpsys appwidget` and find your provider. Explain every field in its `monotoneInfo` bundle.

**Checkpoint questions:**
- Why does `sunArc` draw into a `Bitmap` instead of using Glance views?
- Why does `SizeMode.Exact` matter here?
- What would happen on a phone that isn't Samsung?

**Stretch:** draw a faint check mark inside the sun when progress reaches 100%.

**Hand-in:** PR with before and after screenshots (`adb exec-out screencap -p > shot.png`).

---

## Lab 4: Match One UI's widget corner radius (undocumented) (2 hours)

**Background:** the One UI launcher passes extra values in each home screen widget's options, including `semShapeRadius` (24.0 or 41.2), `darkModeStatus`, `semWidgetSize` and `semHostType`. You can see them with `adb shell dumpsys appwidget` under `options=Bundle[...]`.

**Tasks:**
1. In `widget/Widgets.kt`, every widget hard-codes `24.dp` corners. Read `semShapeRadius` with Glance's `LocalAppWidgetOptions` and use it, falling back to 24dp.
2. Change the home screen grid or widget style in One UI settings and see whether the value changes.
3. Find out whether `darkModeStatus` could replace `systemNight()`.

**Checkpoint questions:**
- What is `semHostType` on the home screen compared with the lock screen? (Compare the bundles.)
- What does your code do on a launcher that never sends these values?

**Hand-in:** PR.

---

## Lab 5: A new statistic, test first (3–4 hours)

**Objectives:** pure logic, unit tests, the logic → ViewModel → Compose path.

**Pre-lab reading:** `HabitLogic.stats`, `HabitStats`, `app/src/test/.../HabitLogicTest.kt`, `ui/habit/HabitDetailViewModel.kt`, `ui/habit/HabitDetailScreen.kt`, `ui/components/DetailComponents.kt`.

**Tasks:**
1. Choose one: **best week ever**, **30-day completion rate**, or **average time of day you complete it** (that one needs timestamps, so ask yourself whether they exist).
2. Write the failing tests first. Cover a daily habit, a habit that runs only on some weekdays, a weekly "3 times per week" habit, and a habit that started recently.
3. Implement it in `HabitLogic`, add it to `HabitStats`, then show it on the detail screen.

**Checkpoint questions:**
- How does `isScheduledDay` treat a day before `startDate`?
- Why do the functions take `today` as a parameter instead of calling `LocalDate.now()` inside?

**Hand-in:** PR with a red-then-green commit pair (failing test first, then the code that passes it).

---

## Lab 6: "Freeze" days (4–6 hours, hard)

**Objectives:** changing core logic safely, with tests as a safety net.

**Idea:** a frozen day neither breaks a streak nor counts towards it, like a sick day.

**Tasks:**
1. Design first, on paper: where does a freeze live? An `Entry` with a special value, or a new table? (A new table needs Lab 1's migrations.)
2. Update `isDue`, `stats` (streaks), `dayStatus` and the heatmaps. List every function you change and why.
3. Add a "freeze today" action to the habit detail screen.
4. Decide what the widgets and the lock widget should show on a frozen day.

**Checkpoint questions:**
- Which existing tests broke, and did each one break for a good reason?
- How do backups (`DataBackup`) carry freezes across?

**Hand-in:** PR with a short design note in the description.

---

## Lab 7: A new `Habit` field, end to end (4–6 hours, the main one)

**Objectives:** see the whole app, from the database to the widgets.

**Feature:** `pinned: Boolean`. Pinned habits sort first on Home and on the widgets.

**Path to follow (each arrow is a file you edit):**
`Models.kt` (`Habit`) → `Entities.kt` (`HabitEntity`) → `HabitRepository.kt` (`toModel` / `toEntity`) → `DayriseDatabase.kt` (version 2 + `Migration(1, 2)` with `ALTER TABLE ... ADD COLUMN`) → `DataBackup.kt` (export/import, with old backups that lack the field still working) → `ui/edit/EditHabitViewModel.kt` + `EditHabitScreen.kt` (a toggle) → `ui/home/HomeViewModel.kt` (sorting) → `loadWidgetData` in `widget/Widgets.kt`.

**Tasks:** build it in that order and compile after each step.

**Required test:** install the **old** preview build, add habits, then install yours. Your habits must survive the upgrade. Also import an old backup.

**Checkpoint questions:**
- What default does the migration give existing rows, and why?
- Why does `Habit` have defaults for every field?

**Hand-in:** PR with the version 2 schema JSON committed.

---

## Lab 8: Now Bar and Live Updates (research and reading) (2–3 hours)

**Background:** `notifications/TimerNotifier.kt` already builds an Android 16 Live Update: a `Notification.ProgressStyle` plus `setRequestPromotedOngoing(true)` (API 36.1+), with `setShortCriticalText("Paused")` for the status chip.

**Tasks:**
1. Read `TimerNotifier` and explain each builder call in your notes.
2. Start a timer habit, lock the phone, and check whether it shows in One UI's **Now Bar**. Run `adb shell dumpsys notification --noredact` and find your notification's promotion flags.
3. Try ProgressStyle **points**, for example marking the goal at 100% and halfway. Does the Now Bar show them?
4. If it isn't promoted, find out why. Look up `canPostPromotedNotifications` and the user setting that controls it.

**Checkpoint question:** what's the difference between "ongoing" and "promoted ongoing"?

**Hand-in:** notes plus a PR for any improvement.

---

## Lab 9: Reverse-engineering One UI (open-ended, no answer key)

**Method (the one we used today):**
```
adb shell dumpsys appwidget                    # what the system thinks each widget is
adb shell pm path <package>                    # find a Samsung APK
adb pull <path> x.apk
aapt2 dump xmltree x.apk --file AndroidManifest.xml
aapt2 dump resources x.apk                     # maps @0x7f... IDs to res/xx.xml files
aapt2 dump xmltree x.apk --file res/xx.xml
```
(`aapt2` is in `%LOCALAPPDATA%\Android\Sdk\build-tools\<ver>\`.)

**Pick one to investigate:**
- **A settings screen for the lock widget.** Device care's monotone info has `configure` and `targetConfigureSize`, and Calculator uses `android.appwidget.provider.semConfigureActivity`. Build a screen that lets you choose what the lock widget shows (overall % or one habit), saved per widget ID.
- **A lock screen shortcut.** Calculator's manifest has `com.samsung.keyguard.SHOW_WHEN_LOCKED_SHORTCUT` and `com.samsung.keyguard.shortcut.icon`. Can Dayrise become a lock screen shortcut that opens a quick check-in?
- **AOD / cover screen.** Find out what `widgetCategory=2` (keyguard) with `display="sub_screen"` does on phones without a flip screen.

**Hand-in:** a write-up in `docs/notes/oneui-findings.md` covering what you tried, what the system did, and what's confirmed or still guessed. A PR if something works.

---

## Grading yourself
- Every PR builds, and `gradlew :app:testDebugUnitTest` passes.
- Everything is checked on **Dayrise Preview** before it goes near the everyday app.
- You can answer every checkpoint question without looking anything up.
