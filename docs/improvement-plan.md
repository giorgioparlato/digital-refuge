# digital refuge — improvement plan & design notes

A living roadmap of feature, architecture, UX, and aesthetic improvements for **digital refuge** (audited at `v0.9.65`).

---

## Status Overview

### In Progress / Completed First
- [x] **Shorten first-run onboarding** — concise 4-step first-run flow (`APPS → BEDTIME → PERMISSION → DONE`), keeping the full 8-step walkthrough available under *Settings → Get started → Set up again*.
- [x] **5-second undo guard on `SwipeToDelete`** — inline 5-second countdown & one-tap `undo` bar before deletion commits on schedules, journal entries, and trash cleanup.
- [x] **Planned one-off skip / shift for recurring schedules** — skip next occurrence or shift its start (`-30 min`, `+30 min`, `+1 h`, `+2 h`) while outside sessions and inside `editWindow`, reflected across `ScheduleEvaluator`, `SessionAlarms`, Home header, and schedule cards.
- [x] **Insights chart legibility** — semantic sage/clay-rose delta pills on KPI figures and a dashed daily-budget reference line on Week and Month-trend charts.
- [x] **Notes toolbar ergonomics** — moved `indent` / `outdent` beside `list` / `to-do` so they are immediately reachable without scrolling past move up/down.
- [x] **Immediate keyword recognition in search** — typing a keyword (`m`, `wp`, `@`) surfaces its destination right away (`m ` / `@` narrows straight to it) without waiting for a space and first letter.
- [x] **Day hourly chart Y-axis** — added a tidy scale (`10m` / `20m` / `30m` / `40m` / `1h`, half, `0`) and faint horizontal guide lines to Day "By the hour" bars.
- [x] **Month glance total hours & most-used apps** — `UsageMonth` now preserves per-app totals from both Android buckets and daily rollups, surfaced in `MonthGlance` alongside total hours.
- [x] **Reduce settings labyrinth depth (Option B)** — consolidated fragmented hubs into `Get started`, `Focus & apps`, `Screens & search`, and `Shortcuts & backup` while keeping `Notes`, `Microjournal`, and `Habits` 1 tap away on the root, and unified `Gestures` with the same `Home screen | Lock screen` switcher as `Look` and `Widgets`.
- [x] **Choose features (modular opt-in extras)** — added `Settings › Get started › Choose features` with 6 independent toggles (`Launcher`, `Lock screen`, `Notes`, `Microjournal`, `Habits`, `Voice notes`) that cleanly hide unused settings, tabs, Insights sections, voice buttons, and widget choices without deleting any saved data.
- [x] **Unified Focus section headings** — aligned `blocks`, `limits · today`, and `schedules` headings (fold toggle left, `+ block` / `+ limit` / `+ schedule` right) and aligned block/schedule card geometry while keeping `LimitCard`'s original tide-fill look with no icon.
- [x] **Close the loop between Insights and Limits (`InsightNudges`)** — pure deterministic relative-ranking engine covering all 9 cases (not-worth-it app, most-escaped schedule with edge-vs-mid analysis, most-extended limit, heaviest distracting hour + top apps, late-night use + top apps/morning mood link, heaviest uncovered distracting app, most-opened distracting app, most-unlocked hour + top apps, and microjournal mood→app loop), with pre-filled editor actions, 30-day per-nudge dismiss cooldown, 1-day quiet after dismiss, and one-tap/Settings opt-out.
- [x] **Minimal Home screen borderless refinement (Option 1)** — compact clickable schedule pill beside the date (dropping end time when space is shared, opening Focus on tap), right-aligned habit dots with count beside the habit name, single-line borderless Now Playing strip, and a whisper-subtle `28dp` chapter mark above the app list while preserving existing clock and quote fonts.
- [x] **Per-widget framing & calmer long-press sheets** — added per-screen `WidgetFrame` (`Plain`, `Soft tint`, `Top & bottom`, plus `Left rule` for Quote) in `WidgetOptions` / `WidgetSheet` with automatic merging of consecutive `Soft tint` widgets (shared rounded container + inner hairline) and deduplicated dividers for consecutive `Top & bottom` widgets; redesigned `ScreenSheet` into Option A (compact wrapping widget chips + `Order` / `Look` / `Gestures` quick tiles + `All settings ›`); redesigned `WidgetSheet` with header `× Hide` pill, circular colour swatches (collapsible `Colours ⌄` on Distraction tracker), wrapping toggle chips for Habits and tracker metrics, collapsible Note picker, unified Quote sheet with `Favourite` / `Another` / `Never show` strip on Home & Lock, hairline-separated bottom links, and fixed Microjournal's settings route.
- [x] **Stats calculation accuracy** — fixed `PhoneUsage.readAndroid` discarding refuge's own older daily records when Android's `UsageEvents` window was shorter than the stored history; added `UsePeriods.monthTotals` fallback to `UsageMonth` totals and per-app breakdowns (with exact multiply-before-divide scaling in `compareMonths` and `days` denominator in KPI); clamped still-running sessions at `nowMillis` in `LookBack`.
- [x] **Whisper idle-TTL cache & memory eviction** — `Whisper` now keeps a single native model warm across back-to-back recordings with a 60-second idle unload timer and automatic `onTrimMemory` / `onLowMemory` eviction from `RefugeApp` (deferring unload until an active transcription completes so it never blocks the UI thread).
- [x] **Widget consistency sweep & Quote font picker** — added Quote **Font** selector (with live typeface previews) to `WidgetOptions` / `WidgetSheet` / `HomeStyle.sheetFields`; fixed swallowed long-press gestures across `NowPlayingWidget`, `HabitLine` today dot, `NoteWidgetView` checkboxes, `UseLook.DOTS` summary line, `JournalWidget`, and `HomeQuote`; filtered Home `SessionHeader` modules by `Features.moduleAllowed` and hid the chapter mark when no ambient widget is rendered.
- [x] **R8 minification & resource shrinking** — enabled `isMinifyEnabled = true` and `isShrinkResources = true` on release builds with explicit `app/proguard-rules.pro` rules for `Whisper` JNI and `kotlinx.serialization` models/enums; aligned `LimitCard` typography (`titleSmall` / `bodySmall`) with Blocks and Schedules while keeping its tide-fill look and no icon.
- [x] **Color palette refinement** — updated `DarkObsidian` surfaces to deeper warm charcoal (`#1F1F1E` canvas, `#292928` cards, `#181817` recessed) and cleaner sage accent (`#6BB88E`) while keeping warm primary cream text (`#D7C0A3`) unchanged; kept neutral graphite (`#282828`) as the default for Home and Lock screens and added `Charcoal` (`#1F1F1E`) as a preset option.

### Planned Next (Awaiting Prioritization)
- [ ] **Wind-down warning (5–10 min before a recurring schedule starts)**
- [ ] **One-tap `+15 min` extend & optional single-line focus intent on running blocks**
- [ ] **Whisper transcription → `EventParser` / `Todo` smart capture**
- [ ] **Aesthetic polish** (OLED `#1F1F1E` / `#292928` surface step + hairline, `LimitCard` bottom progress rail in Oklab sage→cream→clay-rose, Minimal Launcher breathing zones & clock tracking, Literata cover headlines)
- [ ] **Architecture & hygiene** (Room/SQLite for append-heavy notes/journal/usage/habits, split `AppSettings` & unify `HomeStyle`/`LockLook`, `SaveableStateHolder` + typed routes in `MainActivity`, decompose `BlockerService`, enable R8 minification in release, fix 14 lint warnings, idle-TTL cache for `Whisper`, sync Paparazzi snapshots)

---

## Deep-Dive Design Notes

### 1. Reducing Settings Labyrinth Depth

**Problem today:**
`SettingsScreen.kt` currently fronts 7 hub pages (`SettingsPlace`: `START`, `HOME`, `LOCK`, `FOCUS`, `APPS`, `SHORTCUTS`, `ABOUT`) plus standalone routes (`Search`, `Notes`, `Habits`, `Quotes`, `Look`, `Widgets`, `Gestures`, `Notifications`, `Why`, `Moods`, `Circles`, `CoverMessages`, `AppList`, `Launcher`, `Distraction`, `Groups`, `AlwaysAvailable`) — over 25 distinct settings screens. Even with settings search, users frequently forget whether *strictness*, *moods*, *widgets*, or *distracting apps* live under `Focus`, `Apps`, `Home screen`, or `Lock screen`.

**Concrete plan:**
1. **Universal contextual tune links (bring settings to where the user already is):**
   - `NotesScreen` already has a top-right settings button (`onSettings`). Mirror that exact pattern consistently across:
     - `StatsScreen` (top-right gear → opens `Distraction`, `Moods`, and section toggles directly).
     - `HabitsScreen` (top-right gear → habit tab & widget options).
     - `MinimalHomeActivity` / `LockScreenActivity` (long-press empty area → quick jump to `Look`, `Widgets`, `Gestures`, `Notifications`).
     - `HomeScreen` (already has `Focus settings ›`; keep it paired with section-level actions).
2. **Consolidate 7 hubs into 5 clearer mental-model hubs:**
   - **Get started** (permissions health banner — collapses into a subtle single row once `stepsLeft == 0`).
   - **Focus & apps** — merge `Focus` + `Apps` (`Distracting apps`, `Always available`, `App groups`, `Staying blocked` strictness switches, `Cover messages`, `Check-ins: why / worth it / nudge`). Users think of "which apps are distracting" and "how blocking works" as one domain.
   - **Screens & search** — combine `Home screen`, `Lock screen`, and `Search` into one hub with a clean `Home | Lock` segmented switcher inside `Look` and `Widgets` (which `HomeStyleScreen` already supports via `Screen.HOME` / `Screen.LOCK`!).
   - **Notes, journal & habits** — one hub for Markdown notes, Obsidian targets, microjournal prompts/moods, voice transcription, and habit settings.
   - **Shortcuts & backup** — Quick Settings tile, home widgets, encrypted/weekly backups, credits, and problem log.
3. **Live active-state summaries on every hub row:**
   - Replace static explanatory subtitles with compact live readouts (e.g., `screens & search · launcher on · 5 widgets · 3 gestures`, `focus & apps · 12 distracting · nudge 20 min`). Users immediately know *what is active* without tapping into 3 levels of menus.
4. **Surface recently changed / active-only filter in Settings Search:**
   - When tapping the search bar with an empty query, show 3–4 quick chips (`permissions`, `strictness`, `widgets`, `backup`) or recently visited settings pages so common adjustments take 1 tap.

---

### 2. Unifying Focus Tab Scanning & Creation Affordances

**Problem today:**
After merging Blocks, Limits, and Schedules into `HomeScreen.kt`, the `focus` tab stacks three different visual card grammars and three competing "create" affordances:
- **Blocks:** one grouped `bgSecondary` container with dividers, inline duration dropdown chips, and circular `▶` buttons.
- **Limits:** individual cards with full-height sage tide rectangles that slice straight through `"7 min left"` (`LimitsScreen.kt:190`), followed by an inline `+ add a limit` text link.
- **Schedules:** individual cards with switches, tag rows, and `SwipeToDelete`.
- **Creation:** bottom-right `+` FAB (navigates to full-screen `CreateScreen`), inline `+ add a limit`, and clickable empty cards.

**Concrete plan:**
1. **One consistent card & section grammar:**
   - Every section (`blocks`, `limits · today`, `schedules`) uses the same heading row: fold toggle on the left (`blocks ⌄`), subtle `+` text/icon action on the right (`+ block`, `+ limit`, `+ schedule`) — removing the orphaned inline `+ add a limit` footer row and redundant empty-box taps.
   - Give Blocks, Limits, and Schedules identical card radius (`18.dp`), horizontal padding (`16.dp`), leading 18dp monochrome accent icon, and surface contrast (`#292928` card on `#1F1F1E` canvas with `0.5dp` hairline).
2. **Fix `LimitCard` visual progress:**
   - Replace the full-height tide slab with a **3dp bottom progress rail** along the lower edge of the card, interpolated in Oklab (`HeatColours`) from sage (plenty left) → warm cream (past halfway) → clay rose (nearly exhausted / over). Text never collides with a vertical background seam.
3. **Lightweight `+` creation sheet instead of a full-screen detour:**
   - Tapping the bottom-right `+` FAB opens a compact bottom sheet (`HomeSheet`) with three clear choices:
     - **Focus block** (start on demand · quick presets: 25 / 45 / 60 / 90 min)
     - **Daily limit** (pause before opening or daily budget)
     - **Schedule** (repeating hours · quick presets: Bedtime, Work, Slow morning)
   - Picking a preset jumps straight into the editor with defaults pre-filled, cutting a full screen transition.
4. **Framed active-session hero:**
   - While a session runs, elevate the hero into a bordered sage-tinted card showing the progress ring with remaining time inside, optional single-line focus intent, compact status summary, a `+ 15 min` extend pill on the left, and `🔒 leave early` separated cleanly on the right.

---

### 3. Modular Feature Spaces

**Problem today:**
Digital refuge has grown organically into 5 interconnected toolsets:
1. **Core Focus** *(always on)*: Blocks, Schedules, Limits, Anti-bypass guards, Basic Insights.
2. **Calm Launcher & Lock Screen**: Everyday default home screen, custom widgets, gestures, lock-screen notifications, contacts/files/dictionary search.
3. **Notes & Microjournal**: Markdown notes, Obsidian folder sync, quick notes, daily microjournal, moods.
4. **Voice Capture**: Offline `whisper.cpp` transcription and voice filing.
5. **Habits**: Habit tracker, year grid, home/lock screen habit widgets.

Someone who installs refuge purely as a bedtime blocker still sees launcher settings, Obsidian vault options, StarDict dictionaries, voice note setup, habit views, and mood sections scattered across tabs, search, and settings.

**Concrete plan:**
1. **Introduce lightweight `Spaces` preferences (defaulting intelligently on upgrade):**
   - Stored in `AppSettings`: `launcherSpace`, `notesSpace`, `habitsSpace`, `voiceSpace` (all `Boolean? = null`).
   - **Zero disruption for existing users:** When `null` (upgrading from `<= 0.9.65`), automatically derive `true` for any space the user already has data or settings for (e.g., `notes.isNotEmpty() || journalOn`, `habits.isNotEmpty()`, `homeScreen || lockScreen`, `voiceModel != null`).
   - **Clean slate for fresh installs:** Only **Core Focus** is active on day 1. Other spaces appear in a dedicated **"Spaces / Add-ons"** card in Settings (and inside *Discover features* — each Discover page ends with a single `"Turn on Notes"` / `"Turn on Habits"` toggle instead of sending you hunting through settings!).
2. **What toggling a Space off cleanly hides (never deletes data!):**
   - Hides its optional bottom tab (`notesTab`, `habitsTab`) and Insights sub-section (`insightsHabits`, `insightsMoods`).
   - Hides its Settings rows and Settings Search clutter (except a single `"Spaces"` entry where it can be re-enabled anytime).
   - Hides its widget choices in `ModuleListEditor` and gesture actions in `HomeActions` / `SearchTargets`.
   - Keeps all underlying data intact on disk so toggling a space back on restores everything immediately.

---

### 4. Closing the Loop Between Insights and Limits

**Problem today:**
Digital refuge collects remarkably rich, privacy-preserving behavioral signals—all 100% on-device:
- `WorthAnswer` (`worth`): *"was it worth it?"* ratings per distracting app.
- `UsageDay` / `UseDay`: hourly usage spikes, daily opens, distracted hours, and budget overages.
- `SessionLog` (`history`): which schedules break most often and at what point in the session.

Yet `StatsScreen` displays these signals passively. The user has to notice a pattern, remember the app/hour, switch tabs to `focus`, tap `+`, pick the app, and manually configure a limit or schedule.

**Concrete plan:**
1. **Pure, deterministic `InsightNudges` engine (`engine/InsightNudges.kt`):**
   - Runs purely in memory from existing `UseDays`, `List<WorthAnswer>`, `List<SessionLog>`, `List<AppLimit>`, and `List<Schedule>` — zero AI, zero network, 100% unit-testable.
   - Evaluates at most **one** high-signal suggestion at a time (never a noisy feed!), prioritized as:
     1. **Low-worth app without a limit:** An app marked *"not really"* at least 3 times in the last 14 days (and >= 60% negative) that doesn't already have a pause or budget → *"instagram felt 'not really worth it' 4 of 5 times — add a 10 s pause?"*
     2. **High-open impulse app:** An unlimited distracting app opened >= 15 times/day on average over the last 7 days → *"you open reddit ~18 times a day — add a brief pause before opening?"*
     3. **Recurring peak distraction hour:** A consistent 1-hour window (e.g., `21:00–22:00`) averaging >= 20 min of distracting use over the last 7 days with no schedule covering it → *"9–10 pm is your heaviest distracting hour — set quiet hours?"*
     4. **Frequently broken schedule:** A schedule ended early in >= 3 of its last 5 runs with `Strictness.GENTLE` or no wait step → *"bedtime was unlocked early 3 of the last 5 nights — try adding a 2-minute wait?"*
2. **Respectful cooldowns & 1-tap execution:**
   - Stored in `AppSettings`: `dismissedNudges: Map<String, Long>` (keyed by rule+target, e.g. `"worth:com.instagram.android"` → epoch day dismissed; suppressed for 30 days on `"not now"`).
   - Tapping the primary action pill creates the limit directly (or opens `LimitEditScreen` / `ScheduleEditScreen` pre-populated with that exact app, hour, or step!) and shows a quiet confirmation toast.
   - Rendered as a single calm clay-rose-tinted card right below the weekly chart in `PhoneStats` (or in `SessionSections` for schedule nudges), matching the exact mockup in `aesthetic_mockups.html`.

---

## Remaining Architecture & Craft Backlog

1. **Storage migration (Room / SQLite):** Move `NOTES`, `JOURNAL`, `HABIT_MARKS`, `HISTORY`, `USAGE`, and `WORTH` out of monolithic DataStore JSON blobs into Room tables with `FTS4/FTS5` search; keep DataStore for settings and runtime state.
2. **Model & UI decomposition:**
   - Split `AppSettings` into domain configs and unify `HomeStyle` / `LockLook` via a shared `ScreenAppearance`.
   - Use `SaveableStateHolder` in `MainActivity` so switching bottom tabs preserves scroll position and chart state; replace string routes with `@Serializable` sealed `Route` types; remove dead `LimitsScreen` route/composable (keeping `LimitCard` in `ui/limits/LimitCard.kt`).
   - Decompose `BlockerService.kt` into focused coordinators behind a thin accessibility adapter.
3. **Build & runtime polish:**
   - Fix remaining 14 Android lint warnings (`InlinedApi` SDK guards, `AutoboxingStateCreation`, `fullBackupContent`).
   - Re-record and gate Paparazzi snapshots in CI.
