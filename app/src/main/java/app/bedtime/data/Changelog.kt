package app.bedtime.data

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

/** One update, in a few lines written for someone using the app rather than reading its code. */
data class ChangelogEntry(val versionCode: Int, val versionName: String, val lines: List<String>)

/**
 * What changed, shown once on home after an update. Add an entry with each version worth telling
 * people about; versions without one simply show nothing.
 */
object Changelog {
    val entries: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            127,
            "0.9.81",
            listOf(
                "Saved dictionary words now keep their full definitions in the Words note, opening in a tappable reader where tapping any word opens its full styled entry (with an Edit button for Markdown); editing any note also offers “look up” for the word under the cursor.",
                "Added a Font option to the Clock widget (independent on Home and Lock screens) with five built-in defaults: Inter, Inter Light, Josefin Sans, Bricolage, and Playfair (plus your custom font).",
                "Made empty dots in the small habits widget much clearer with tinted hollow rings, and added all accent color swatches and custom hex colors to the habits widget's colour options.",
                "Daily app limits now count time and opens from Android's Usage Access when granted, so time spent while accessibility is off still counts, while brand-new limits created mid-day start fresh from when they were made.",
            ),
        ),
        ChangelogEntry(
            126,
            "0.9.80",
            listOf(
                "Added an option (under Moods and journal prompt settings) to choose whether moods start shown open or folded behind “how do you feel?” when asked to journal before opening an app or unlocking.",
                "Kept full-screen session reminders portrait and scrollable, stopped them from keeping the screen awake indefinitely, and hid them during phone calls.",
                "Improved Do Not Disturb on Android 15+ so sessions activate reliably even over manual Priority mode, respect stricter system modes, and release cleanly when sessions end.",
                "Hardened backups against invalid or oversized files, blocked restoring during an active session, and cleaned up device-specific folder and voice-model paths on restore.",
                "Made turning off optional features in Choose features (launcher, lock screen, microjournal) take effect everywhere immediately, and closed daily app limit pause loopholes.",
                "Protected the lock-screen notification reader from crashing on malformed notifications from other apps, and updated the on-device Whisper library for 16 KB memory-page devices.",
                "Fixed setup and everyday glitches: restoring colour when backing out of the greyscale preview, reliable onboarding finish and usage-access links, emergency dialer fallback, rich-text sharing, newly placed block widgets, and fresh check-in popups.",
            ),
        ),
        ChangelogEntry(
            125,
            "0.9.79",
            listOf(
                "Hardened the lock screen curtain against flashing Android's default lock screen after overnight idle, memory trims, rotation, or cold wakes: re-warms its buffer on resize/memory trim/unlock, recovers if detached, waits for LockScreenActivity to gain window focus plus a brief settle beat before lifting, and only hides during doze when Always-On Display is enabled.",
            ),
        ),
        ChangelogEntry(
            124,
            "0.9.78",
            listOf(
                "Switched the lock screen to a hybrid architecture: a lightweight pre-drawn background curtain hides Android's default lock screen at wake while LockScreenActivity stays closed during sleep (preventing Android 17's screen-off fingerprint black screen) and opens underneath so Android's notification shade, PIN prompt, Quick Note, and sheets all work natively.",
            ),
        ),
        ChangelogEntry(
            123,
            "0.9.77",
            listOf(
                "Dragging down from the top edge of the overlay lock screen now opens Quick Settings while locked (and the full notification shade once unlocked) instead of revealing Android's bare lock screen.",
            ),
        ),
        ChangelogEntry(
            122,
            "0.9.76",
            listOf(
                "Fixed tapping to unlock on the overlay lock screen flashing Android's original lock screen and bouncing back instead of opening the PIN/pattern prompt.",
            ),
        ),
        ChangelogEntry(
            121,
            "0.9.75",
            listOf(
                "Moved digital refuge's lock screen onto a pre-drawn accessibility overlay so Android's keyguard stays un-occluded — fixing the Android 17 screen-off fingerprint black screen, allowing fingerprint unlock directly while viewing refuge's lock screen, and avoiding Android's default lock screen flash on wake.",
            ),
        ),
        ChangelogEntry(
            120,
            "0.9.74",
            listOf(
                "Restored instant digital refuge lock screen on wake (no flash of Android's default lock screen) while fixing the lit black screen on screen-off fingerprint unlock on Android 17 by letting the wake/unlock transition settle and closing cleanly.",
            ),
        ),
        ChangelogEntry(
            119,
            "0.9.73",
            listOf(
                "Fixed unlocking with fingerprint from screen off leaving a black screen while still showing digital refuge's lock screen immediately on wake without flashing Android's default lock screen.",
                "Added an optional \"Unlock through lock screen\" setting (under Screens › Lock screen and Lock screen gestures): when switched on, waking the phone always pauses on digital refuge's lock screen — even after fingerprint unlock — until you tap the refuge logo to enter.",
            ),
        ),
        ChangelogEntry(
            118,
            "0.9.72",
            listOf(
                "Restored instant lock screen display (no flash of the phone's default lock screen on wake) while explicitly waking the display on screen-off fingerprint unlock so it no longer stays dark.",
                "Added a new Compact habits view (Loop-inspired 5-day checkmark columns, circular strength ring, date paging, and inline steppers/steps) alongside Grid and Rows.",
                "Habit names now wrap cleanly and stay fully readable without cutting off in Grid, Rows, and Compact views.",
            ),
        ),
        ChangelogEntry(
            117,
            "0.9.71",
            listOf(
                "Fixed unlocking with fingerprint from screen off leaving a dark screen until you pressed the power button: digital refuge's lock screen now appears only when waking locked and steps aside while asleep.",
                "The to-do note widget now keeps completed items hidden both when viewing and when tapping to write, placing your cursor at the end of open items.",
                "You can now long-press and drag to reorder notes in List, Cards, and Titles views (automatically switching to Your order), with smoother swapping across notes of different heights.",
            ),
        ),
        ChangelogEntry(
            116,
            "0.9.70",
            listOf(
                "Added Pine as a default text colour and Forest as a default accent colour for crisp readability on Paper and Sand backgrounds.",
                "The weather widget now has its own independent Tint option per screen (defaulting to Text), tinting the sky icons and current temperature right from its long-press sheet or widget settings.",
                "The habits widget now has a per-screen Colour option (Their own, Accent, or Text) for both line and dot layouts.",
            ),
        ),
        ChangelogEntry(
            115,
            "0.9.69",
            listOf(
                "Long-pressing the quote now lets you pick its font right in place, with each chip previewing its own typeface.",
                "Fixed long-press on the music player (on both home and lock screens) and made long-press and tap areas consistent across habits' today dot, note checkboxes, distraction tracker dots, microjournal, and short quotes.",
                "Home widgets now respect Choose features consistently, and the subtle mark above the app list hides when no ambient widgets are shown.",
                "Whisper voice transcription now keeps the model warm for 60 seconds across back-to-back recordings and automatically unloads it when idle or under memory pressure.",
            ),
        ),
        ChangelogEntry(
            114,
            "0.9.68",
            listOf(
                "Each widget now has its own independent frame setting (Plain, Soft tint, Top & bottom, plus Left rule for Quote), with neighbouring soft-tinted widgets merging cleanly into one card.",
                "Long-pressing an empty spot on your home or lock screen opens a calmer sheet with compact widget chips and quick tiles for Order, Look, and Gestures.",
                "Per-widget long-press sheets are quieter and shorter: Hide moves to a header pill, colours show as circular swatches (tucked under Colours on the distraction tracker), habits and tracker figures wrap as chips, the note picker folds away until you tap Change, and Quote opens one unified sheet with Favourite, Another, and Never show on both home and lock.",
                "Fixed monthly insights losing older days when Android's short event window rolled over, fell back cleanly to saved month totals and top apps, and stopped counting still-running sessions in the weekly look-back.",
                "Aligned limit card typography with blocks and schedules, fixed the microjournal widget's settings link, and enabled R8 shrinking to cut the app's install size by more than half.",
            ),
        ),
        ChangelogEntry(
            113,
            "0.9.67",
            listOf(
                "Limits on the focus page are back to their original tide-fill look with no icon.",
                "The lock screen quote sits at the bottom by default and reliably snaps to the bottom whenever it's the last widget in your list.",
            ),
        ),
        ChangelogEntry(
            112,
            "0.9.66",
            listOf(
                "First-run setup is shorter: pick your distracting apps, bedtime, and permissions, with the full walkthrough still in settings › get started.",
                "Swipe to delete now gives you five seconds to undo before a schedule or journal entry is gone.",
                "Just next time: skip the next run of a repeating schedule or shift its start (−30 min to +2 h) without changing the rest of the week.",
                "Insights: one quiet suggestion at a time from your own relative patterns (worth-it answers, heaviest hours with the apps used most then, extended limits, escaped schedules, and mood loops), with 30-day dismissal, a quiet rest of the day, and a switch to turn them off.",
                "Insights charts gain a dashed daily-budget line, sage/rose change pills, a Y-axis on day hours, and total hours with top apps when tapping a month.",
                "Settings are grouped into fewer pages with a shared home/lock switcher on gestures, and settings › get started › choose features lets you hide launcher, lock screen, notes, microjournal, habits, or voice notes without losing any data.",
                "Focus tab sections share one heading style with inline + block, + limit, and + schedule actions.",
                "Minimal home screen: compact clickable schedule pill beside the date (opens focus on tap), right-aligned habit dots, a single-line music row, and a subtle mark above the app list. Notes put indent/outdent first, and search recognises keywords as soon as you type them.",
                "Deeper warm charcoal surfaces across the app while keeping warm cream text, plus Charcoal as a home and lock screen background option alongside default Graphite.",
            ),
        ),
        ChangelogEntry(
            111,
            "0.9.65",
            listOf(
                "The clock shows the right time as soon as you wake the phone, instead of up to a minute late.",
            ),
        ),
        ChangelogEntry(
            110,
            "0.9.64",
            listOf(
                "Insights opens with the whole month in view: day, week and month share a line with the month's name, the figures are slimmer, and the month's totals and what it's set against are under the days.",
                "The last months grow from six to twelve as they're kept, with a faint line for the day on average and the lowest month. refuge now keeps Android's older months before Android lets them go.",
                "The hours of a day are marked every two hours, as plain numbers.",
                "A limit without a budget says on its cover how long you've spent in it today.",
                "Gentler words in insights' sessions: when sessions end early, and how you felt in them.",
            ),
        ),
        ChangelogEntry(
            109,
            "0.9.63",
            listOf(
                "Was it worth it? After a while in a distracting app, a small question once you leave it: once a day for each app, three times a day at most. The nudge asks it too, without leaving the app. Switch it on in settings › focus; the answers show beside the apps in insights.",
                "Insights: a week and a month show a day on average, with the totals in a line under them. Moods run from good to hard in four colours you can tell apart; tap a mood in settings to change its name or colour, and the mood calendar has a key.",
                "Habits show how many of the last 7 days were kept, and sessions how many of the last 10, instead of days in a row.",
                "Permissions are asked where they're needed: an allow button in the schedule, and the full-screen reminder asking for its own. Setup counts only the steps that something you use needs.",
                "The Sunday note is in settings › focus, and the rain alert in the weather widget's options.",
                "Writing in the journal moves up with the keyboard, and you can scroll back through what you wrote. Gentler words after taking more time, and in your week.",
            ),
        ),
        ChangelogEntry(
            108,
            "0.9.62",
            listOf(
                "Every cover has one frame: where you are and how far along at the top, a ring, the words, and the way on at the foot. A session's covers have a faint green light at the top; a limit's are plain.",
                "The pause before opening shows how much of the limit is gone, with a ring around the breathing circle. \"The 4th time today\" is plain text after a small dot.",
                "Typing to open an app or to unlock happens in one box: type over the passage, and the letters turn from faint to cream. The wait shows the time left small, inside the ring.",
                "Covers that send you home offer a line in the microjournal instead. When an emergency break ends, the full screen says so, and can ask how you feel on the same screen.",
                "Asking why, \"not now\" is the main button. Each mood has a colour, green, cream, tan or rose: a new mood asks for one, and in settings a tap on a mood's dot changes it.",
                "Page titles are set in Literata. Section labels are muted, so green is left for what you can tap. The insights heatmap runs from green through cream to clay rose.",
            ),
        ),
        ChangelogEntry(
            107,
            "0.9.61",
            listOf(
                "The weather sheet no longer fills the screen: the next days and your weather app are back under the hours. Below zero reads −2°.",
                "Focus remembers the sections you fold, until you open them again.",
            ),
        ),
        ChangelogEntry(
            106,
            "0.9.60",
            listOf(
                "Notes: delete from a note's menu, sort by your order, last edited or created, and in cards, hold and drag one to move it.",
                "Habits: a whole year for each habit, with the share of your goal, month by month, its strength through the year, and its runs. From the widget, a habit and a set's steps open as sheets.",
                "The dots and the budget line open the same sheet: today's time, the day hour by hour, and the apps used most, with more a tap away.",
                "The weather sheet shows the rain in a line, the weather now, the next hours to scroll through, and the next days.",
                "Insights: the hours are easier to read, with a dot for unlocks and an hour's numbers a tap away. A day or a month tapped opens as a sheet.",
            ),
        ),
        ChangelogEntry(
            105,
            "0.9.59",
            listOf(
                "Search can open a folder: tap it, or type its name with a / (books/), to see what's inside. Back goes up a level.",
                "The rain popup shows each hour's temperature next to the chance of rain.",
                "Today so far shows time in distracting apps and distracted hours in the distracted colour.",
                "The calendar widget can stay on one line: switch on one line in its options.",
                "The session notification names the running session, instead of sometimes saying none is running.",
            ),
        ),
        ChangelogEntry(
            104,
            "0.9.58",
            listOf(
                "Greyscale comes back when blocking is on again, even if you switched it off during an emergency break.",
            ),
        ),
        ChangelogEntry(
            103,
            "0.9.57",
            listOf(
                "Habits show as a grid of the last seven days: tap any day to tick it. The button beside \"today\" switches to compact rows.",
                "The week's summary sits under your habits, so ticking comes first.",
                "Writing a note: the bar of keys sits right on the keyboard again. ↑ and ↓ move a line up or down, and numbered lists keep their order.",
                "If you like, a full screen asks you to switch blocking back on when it's been off for a while outside a session. \"later\" asks again after the same time. It's in settings › focus › when blocking stays off.",
            ),
        ),
        ChangelogEntry(
            102,
            "0.9.56",
            listOf(
                "Discover features: swipe between the pages, or use previous and next at the foot. Each page has a card that says where to set it up.",
                "When a session runs shows a wait, then the journal: why you're opening the app, and how you feel.",
                "The widgets page is less crowded, with weather icons and pills for each widget. The dictionary page says to download a dictionary first.",
            ),
        ),
        ChangelogEntry(
            101,
            "0.9.55",
            listOf(
                "Notes have one icon everywhere, the filled pen, the notes tab included. Insights use the bars everywhere too.",
                "The week at the top of habits is smaller. Tap it to fold the bars away; refuge remembers.",
            ),
        ),
        ChangelogEntry(
            100,
            "0.9.54",
            listOf(
                "You can drag the sheets from the widgets down to close them: rain, calendar, today's dots and a widget's options.",
                "A list inside a sheet scrolls, like the rain by the hour. Once it's back at the top, dragging down closes the sheet.",
            ),
        ),
        ChangelogEntry(
            99,
            "0.9.53",
            listOf(
                "A calmer look all over: thin line icons, cards without outlines, and buttons shaped as pills.",
                "Time in distracting apps is now a soft rose, so it stands apart from the rest of your phone time. Orange is only for the \"2nd time today\" note.",
                "While a session runs, focus shows a small ring for the time that has passed.",
                "Covers and unlock steps read top to bottom: the steps by name at the top, one main button at the foot. Your own cover message is the biggest text.",
                "Emergency puts calling first. Notifications on the lock screen drop their icon, and the extra buttons wait behind ⋯.",
                "Holding a widget opens a sheet from the bottom. Settings come in grouped cards, and setup folds the steps you've done.",
                "Small text is easier to read, and you feel a light tick when you start a block or tick a habit.",
            ),
        ),
        ChangelogEntry(
            98,
            "0.9.52",
            listOf(
                "Discover features replaces the tour: a list of what refuge does, each with a short look at how it works. It's in settings › get started.",
                "Get started is the first thing in settings: permissions, setting up again, how it works and discover features, all in one place.",
                "Texts across the app are plainer and shorter: setup, how it works, settings, schedules, limits and widgets.",
                "Tapping the calendar, the weather or the dots opens a sheet from the bottom. The calendar shows when each event ends, and today's finished ones crossed out.",
            ),
        ),
        ChangelogEntry(
            97,
            "0.9.51",
            listOf(
                "Notes can be shown as a list (as before), as cards in two columns, or as titles alone: the grid button at the top of notes. A note can have a colour too, from its menu.",
                "A #word in a note, a quick note too, is a label, as Obsidian reads it.",
                "Export on every change: once your notes go to a folder, each change can follow a few seconds later, a deleted note deleted there too. Off until you switch it on.",
                "Refuge's own screens count as phone use now, except its home and lock screens, as with any launcher.",
                "Setup: a bedtime picks its nights and how hard leaving early is; limits say one can hold several apps.",
                "Moods come last among the check-ins, said for what they are.",
            ),
        ),
        ChangelogEntry(
            96,
            "0.9.50",
            listOf(
                "A voice note that can't reach your folder says why in a notice that stays, and in recent problems; it's kept safe and filed when refuge next opens. The record screen says \"saving\" until it's really there.",
                "If transcribing ever closes refuge, it's noted, and after twice the recording is kept without its words rather than tried again and again.",
                "Save a word from the dictionary look-up: it goes, with a little of its meaning, into a note called words.",
                "Settings, rearranged: apps right under setup; a focus page with the off switches, the full-screen reminder, cover messages and the check-ins; notes, the microjournal (now a page of its own) and habits under writing & habits; shortcuts at the foot.",
                "\"Ask why\" is called \"journal\" now, in settings, schedules and limits.",
                "Writing why or a few lines: the moods start open and fold away once the keyboard comes up.",
                "Insights: distracting time is in orange, each chart says what its colours and outlines are, and the six months show each one's day on average, with more about a month a tap away.",
            ),
        ),
        ChangelogEntry(
            95,
            "0.9.49",
            listOf(
                "Fixed: since 0.9.46 a schedule could start or end late, or seem not to, while the phone slept.",
                "Search finds the folders inside your folder of files too, and opens them in the files app.",
                "An unlock budget, just to keep track: the tracker reads \"12 of 40 unlocks\", insights count against it, and the month's \"each day\" can show unlocks with their own budget.",
                "Distracting apps: \"an hour counts as distracted after\" takes any number of minutes up to 45, in these apps or on the phone at all.",
            ),
        ),
        ChangelogEntry(
            94,
            "0.9.48",
            listOf(
                "The + buttons are solid, so what scrolls under them no longer shows through.",
                "Fewer colours from outside the theme: warnings are grey with a warning sign, \"more than before\" in insights is grey, and the \"when you break\" bars are green.",
                "Credits thank Primary, by Cecilia May, the Obsidian theme refuge's colours come from; settings' foot links to refuge on GitHub.",
            ),
        ),
        ChangelogEntry(
            93,
            "0.9.47",
            listOf(
                "Long-press the event widget to hide that event until it's over; the line moves on to the next one.",
                "The emergency break sits in more options, on blocks and schedules alike.",
                "Writing why or a few lines: moods fold behind \"how do you feel?\", the question moves up and shrinks while the keyboard is up, and the word count stays in view inside the box.",
            ),
        ),
        ChangelogEntry(
            92,
            "0.9.46",
            listOf(
                "A first-run setup: your distracting apps, a day's budget, a bedtime, limits for your most used apps, always-available apps, the one permission and the quiet home screen. Each step can be left for now; settings › about › set up again goes through it from what you have.",
                "A tour of what else refuge does (habits, notes and the microjournal, voice notes, check-ins, Obsidian, widgets, search, gestures), from the end of setup or settings › about.",
                "A schedule's page has four folds: what it shuts, how the phone feels, leaving early, more options. It shuts \"these apps\" or \"all but these\", and its quiet home screen has its own list of apps.",
                "Leaving early shows only the steps you add, with + for more; gentle, firm and strict are starting points to change. Notifications read as who can ring, what's silenced and refuge's lock screen, with as usual, quiet and silent to start from.",
                "Switching off the emergency break asks first, as some apps may ask you to switch refuge off before they open.",
                "Greyscale greys refuge's own screens too. Covering Android's off switches and the full-screen reminder are one switch each on settings' first page, and can't be changed while a session runs.",
                "A limit's page matches: start from a pause or minutes a day, then before it opens, each day, when it runs out and more options.",
                "Waiting it out keeps counting with the screen off or the phone locked; it only pauses while you're in another app.",
            ),
        ),
        ChangelogEntry(
            91,
            "0.9.45",
            listOf(
                "The week in insights shows each day's time over its bar, on the phone or in distracting apps, as you switch.",
                "Tap a day of the week to see it against the same day of what you compare with: its time, unlocks and top apps, and how each moved.",
                "A day's unlocks have a small chart of their own under its hours, with how many in each.",
                "The home screen's foot: choose up to three buttons besides unlock and emergency (the refuge mark, all apps, notes, habits, insights) and drag all five into your order; settings › home screen › look.",
                "Unlock and emergency can be icons alone, and the foot's buttons can be spread evenly across the width.",
            ),
        ),
        ChangelogEntry(
            90,
            "0.9.44",
            listOf(
                "Setup is clearer: needed, recommended and optional, with how many are done; each step says what it's for in a line, and done ones keep only a quiet link.",
                "Greyscale is part of the do not disturb step, as it comes with that access. Android's warning for the accessibility switch is explained a tap away.",
                "Info boxes are a calm grey instead of blue.",
            ),
        ),
        ChangelogEntry(
            89,
            "0.9.43",
            listOf(
                "Backups can be sealed with a passphrase: settings › about & backup › backup passphrase. Exports and the weekly backup then can't be read without it, wherever they end up.",
                "The microjournal, its moods and why answers stay out of backups unless you switch on \"microjournal in backups\".",
                "Choosing the weekly backup's folder first says what the file holds, and that a folder which syncs puts a copy there too.",
                "The microjournal's mood chips start folded each time it opens.",
            ),
        ),
        ChangelogEntry(
            88,
            "0.9.42",
            listOf(
                "The habits widget can show what today needs to keep each run going, rather than the habits you chose; on each screen apart, with the done ones kept or gone.",
                "The habits dots can sit under the date or beside the clock, with or without their words.",
                "Habits can be sets of steps, like a workout's exercises: ticked one by one on the habits page, or from a pop-up when you tap the set in the widget.",
                "A credits page in settings › about, with thanks and the open source refuge is built with.",
            ),
        ),
        ChangelogEntry(
            87,
            "0.9.41",
            listOf(
                "The + on focus makes limits too: \"limit\" sits beside schedule and block on the new page.",
                "Tap blocks, limits or schedules on focus to fold them to their count, for a quicker way about the page.",
            ),
        ),
        ChangelogEntry(
            86,
            "0.9.40",
            listOf(
                "Limits live on focus now, after your blocks, with what's left today; schedules come last. The limits tab is gone.",
                "Check-ins have a page of their own in settings: ask why, moods, and the nudge after time in a row; a link at the foot of focus too.",
                "Habits can have a tab of their own, like notes: switch it on at the foot of the habits page.",
                "Hold the notes button on the home screen for a new note, the microjournal, a to-do or a voice note.",
                "The everyday launcher is a choice in settings › home screen, not a step of setup. The greeting is gone.",
            ),
        ),
        ChangelogEntry(
            85,
            "0.9.39",
            listOf(
                "The note beside the clock shows the lines you choose again, and its own background colour.",
                "Setup explains Android's warning for the accessibility switch: what refuge is actually told, what it's for, and that it has no internet access at all.",
                "Small fixes from a check for bugs.",
            ),
        ),
        ChangelogEntry(
            84,
            "0.9.38",
            listOf(
                "Sessions in insights, by what they did: phone-free nights, phone time spared, kept week by week, when and why you break, the hour after, the apps used in them, and blocks' focus. Hours in refuge are one quiet line now.",
                "Notes are saved the moment you leave them, whatever takes you away, so nothing written is lost.",
                "Numbered lists renumber themselves as you add or take out a line.",
                "The note beside the clock is no taller than the clock, as wide as there's room, or the width you choose.",
                "Count habits can be changed for past days: tap the day, then − or +.",
                "Sessions can be switched off in insights; holding the note widget offers the note in full first.",
            ),
        ),
        ChangelogEntry(
            83,
            "0.9.37",
            listOf(
                "Voice notes: where it goes is offered as soon as you start, and choosing never stops it; only \"stop\" does. Not chosen by then, it asks.",
                "The month's colours: green, cream at your budget, and the month's worst day the reddest.",
                "The habits widget can be a row of dots, today's for each; a tap opens them all.",
                "Hold the notes button on focus: a new note, today's microjournal, a to-do or a voice note.",
            ),
        ),
        ChangelogEntry(
            82,
            "0.9.36",
            listOf(
                "Export your notes as Markdown files to a folder (your Obsidian vault, say): a file a note, the microjournal a file a day, recordings as embeds. Nothing comes back from the folder.",
                "Voice notes: stop first, then choose where it goes. A recording is kept safe from the moment you stop; if refuge is closed on the way, it carries on next time and asks again.",
                "The month's colour scale shows times: none, your budget, twice it.",
            ),
        ),
        ChangelogEntry(
            81,
            "0.9.35",
            listOf(
                "Voice notes, if you switch them on: recorded and heard on the phone by Whisper, kept in a folder of yours, the words in the microjournal or a new note. A tap plays it.",
                "Record from the microjournal or a note (it goes there), or from the quick note, the notes tab, a gesture or the app's icon (you choose where when you stop). It keeps recording with the screen off.",
                "A notes tab at refuge's foot if you want one; held, it starts a note, today's microjournal, a to-do or a voice note.",
                "Insights shows habits and moods only if you want them (the ⋮ at the top); switched off, nothing is lost.",
                "The month's heatmap is one smooth scale, green or cream to red, with amber at your budget.",
                "The mood chips fold away to one line while you write.",
            ),
        ),
        ChangelogEntry(
            80,
            "0.9.34",
            listOf(
                "The microjournal is a line at a time, each with its time, the newest at the foot; a mood tapped goes on the line you're on. Prompts wait until you ask, or can go for good.",
                "The microjournal is one more place for a quick note, with how you feel if you like; and a gesture, a widget, and \"add to microjournal\" in the share menu.",
                "Moods: rename yours, add one while writing; in insights, each mood's lines, its week, what came after it, and patterns over eight weeks.",
                "\"How do you feel now?\", where you choose: after a while on the phone, after a schedule's break, when a limit's time open is over.",
                "Limits: \"back within\" is now \"after the pause, open for\": a time to come and go as you like, or until you leave.",
                "Notifications: each swipe does what you choose (clear, later, mark as read, quiet, reply); the summary line swipes all of them; replied ones go.",
                "A day on the month's heatmap shows its time and top apps at a glance.",
            ),
        ),
        ChangelogEntry(
            79,
            "0.9.33",
            listOf(
                "Your answers to \"why\" go into that day's microjournal entry, the newest on top.",
                "Moods are back, yours to change: tap how you feel when answering why, or in the microjournal. Insights shows them on a calendar.",
                "Ask why can need a few words at least, in limits and in schedules; whether a session asks is now in each schedule's settings.",
                "Tap the weather for today's rain hour by hour; hold it for its options and the weather app.",
                "The player shows where it's playing, a tap to switch, and the app's own like button, such as Spotify's.",
                "Your most distracted hours, in your week and under a day's hours, for the day and for what you compare it with.",
                "Count habits line up with the others, and lock-screen notifications swipe away without opening.",
            ),
        ),
        ChangelogEntry(
            78,
            "0.9.32",
            listOf(
                "Ask why now shows after every unlock, however you unlock, with a different question each time and room to write.",
                "Before a limit's apps, \"ask why\" is a pause each limit can choose, with its own questions.",
                "Ask why's questions, and cover messages, are all yours to reword, delete or add to; cover messages have new suggestions.",
                "The quick note's microjournal opens today's entry in your notes.",
                "Dragging to reorder (habits, widgets, search) stays under your finger.",
                "No capitals, anywhere: what refuge writes into your notes too.",
            ),
        ),
        ChangelogEntry(
            77,
            "0.9.31",
            listOf(
                "Ask why: after unlocking, and before distracting apps, a moment to ask yourself why, with tags for how you feel. Off until you switch it on, in settings or from the focus page.",
                "Writing can be an unlock step for schedules, blocks and limits: a few lines, from the microjournal's prompts or \"why?\", typed rather than pasted.",
                "The microjournal's suggested sections are new, each question with an example where it helps.",
                "Notes: search, a trash that keeps deleted notes a month, undo after deleting, undo and redo while writing, pins, labels, moving and merging notes, and reminders.",
                "The to-do: ticked items gather at the end with their date, folded by when they were done.",
                "Share text from any app into refuge; share or copy a note out.",
                "A note added on the lock screen syncs once you unlock; leaving Obsidian can sync too.",
                "Murakami's quotes are gone, and Shelley has joined.",
            ),
        ),
        ChangelogEntry(
            76,
            "0.9.30",
            listOf(
                "A microjournal, if you want one: switch it on in settings › notes. An entry a day in your notes, and from the quick note.",
                "Prompts while you write: pick sections (vent, obligations, mindset, gratitude, ideation, trajectory, after the journalling system by Struthless) and tap a prompt to write from it.",
                "The sections and prompts are only a start: change, delete or add your own.",
                "Insights opens on the month's heatmap, with today outlined: tap it for today.",
                "Turning the screen off from the lock screen goes black at once, Android's bar at the foot too.",
            ),
        ),
        ChangelogEntry(
            75,
            "0.9.29",
            listOf(
                "Insights › phone › month opens with a heatmap: each day against your daily budget, green within it, rose over, red at twice it, the same scale every month.",
                "The whole phone first, distracting apps a tap away; tap a day to open it, Back returns to the month.",
                "No budget chosen yet? The heatmap suggests 1 h on the phone, 30 min distracting, and lets you choose yours right there.",
                "Lock-screen notifications: \"Quiet until…\" offers an hour, three, this evening, tomorrow morning, or the session's end.",
                "Each day's total is now kept with its month, so older months fill in the heatmap as time goes on.",
            ),
        ),
        ChangelogEntry(
            74,
            "0.9.28",
            listOf(
                "The quick note has an × at the top to close it.",
                "On the lock screen, Android's swipe up from the very bottom with the quick note open brings back refuge's lock screen, not Android's.",
                "Turning the screen off from the lock screen notes under recent problems when Android's own lock didn't do it, to see why.",
            ),
        ),
        ChangelogEntry(
            73,
            "0.9.27",
            listOf(
                "The quick note and look-up are one box: type a single word and your dictionaries show above where the note goes; a second word takes them away, and the note works as before.",
                "Entries show three lines at first; \"the whole entry\" opens the rest, and any word in one can still be tapped.",
                "Above where the note goes, when your words say so: a timer, an event for your calendar, a block to start, or a sum to copy. They follow your search settings.",
                "A gesture set to look up opens the same box.",
            ),
        ),
        ChangelogEntry(
            72,
            "0.9.26",
            listOf(
                "A double tap on the clock can do something of its own, on the home and lock screens; until you set it, it's a double tap like anywhere else.",
                "Look up opens at the top of the screen, above the keyboard. Swipe it up or down to put it away.",
                "Type \"timer 10\" in the look-up to start a timer, on the lock screen too.",
                "The search finds a word's meaning in every dictionary, the one you picked first, and with its keyword any word or phrase.",
                "Dictionaries that list word forms find \"running\" under run; add yours again to pick that up.",
                "Search settings show only what you use; the rest waits behind \"Add more\", with icons and a search.",
                "An Obsidian note found on the lock screen now opens that note, not Obsidian's start page.",
            ),
        ),
        ChangelogEntry(
            71,
            "0.9.25",
            listOf(
                "Dictionary entries read better: parts of speech in italics, in the accent colour, examples fainter.",
                "Tap any word in an entry to look it up; synonyms and other references are links. \"‹ back\" takes you back.",
                "With more than one dictionary, choose which to look in, or all.",
                "Dictionaries are kept by their own title, so two can't overwrite each other.",
                "A keyword left behind by an uninstalled app's look-up or search is cleared, and free again.",
                "The calendar the search adds to is chosen from a short menu.",
            ),
        ),
        ChangelogEntry(
            70,
            "0.9.24",
            listOf(
                "Look up: put it on a gesture to find a word in your dictionaries, right on the lock screen. Add StarDict dictionaries under settings › search; bilingual ones translate word by word.",
                "Look up finds your notes too. On the lock screen only by their titles, opening once you unlock.",
                "While a navigation app gives directions, refuge's lock screen steps aside for it.",
                "Every settings page has a search at the top right; on the search page it searches that page, and finds apps to give a keyword.",
                "A day's allowance can be any amount. Over it, the bar shows how far beyond.",
                "Days compare with a year back last, after the averages.",
                "An uninstalled app's keyword and name go with it, and voice messages no longer show in the player.",
            ),
        ),
        ChangelogEntry(
            69,
            "0.9.23",
            listOf(
                "Apps' own shortcuts in the search: type \"sync\" for a sync app's \"Sync now\".",
                "After a quick note goes into one of your files, refuge can run a shortcut too, under notes, e.g. a sync app's \"Sync now\".",
                "A day can be set against your 7-day or 30-day average, this year's average day, or a day you pick.",
                "Your week shows from Sunday evening to the end of Monday, with a × to put it away. Its Sunday note is under lock-screen notifications.",
            ),
        ),
        ChangelogEntry(
            68,
            "0.9.22",
            listOf(
                "Fixed: the lock screen closed the app as it opened, on newer Android versions, which also sent Home to your other launcher for a moment.",
                "The rain alert can come at any time you choose.",
                "A long quick note no longer pushes where it goes off the screen.",
            ),
        ),
        ChangelogEntry(
            67,
            "0.9.21",
            listOf(
                "Circles on the lock screen: up to three, like close and known, each with its people, its group chats and a colour. Theirs come first, from any app, and a schedule can let just one circle through.",
                "A rain alert in the morning, under lock-screen notifications: how likely rain is today, and when it's likeliest, from Breezy Weather.",
                "Backups now keep your phone use too.",
                "Recent problems, under about & backup: what went wrong lately, to copy into a message.",
                "Easier on the battery: the home and lock screens redraw once a minute, the lock screen notices unlocking without checking all the time, and day-to-day data is kept apart from your settings.",
                "An emergency break carries on if the app is restarted.",
            ),
        ),
        ChangelogEntry(
            66,
            "0.9.20",
            listOf(
                "Settings, one row per place: home screen, lock screen, search, apps, notes, cover messages, shortcuts, and about & backup. Every setting lives in one of them, and the search finds any.",
                "Each widget has one set of options, in the same order everywhere: what it shows, its size, its colours, what a tap does. Holding it on your screen shows the same ones.",
                "The app list: favourites in your order, hidden apps, your own names and keywords, in one place.",
                "Cover messages have a page of their own. The nudge after time in a row is on the limits tab, and the calendar the search adds to is on the search page.",
                "Limits can count opens: so many a day, shared or each.",
                "Your week, at the top of insights, and if you like a note about it on Sunday evening.",
                "A weekly backup to a folder you choose, the newest four kept.",
                "Fixed: resetting the look no longer resets your widgets and gestures; leaving early is never lost if the screen closes; the session's notification no longer refreshes every second.",
            ),
        ),
        ChangelogEntry(
            65,
            "0.9.19",
            listOf(
                "New tabs: focus (your blocks and schedules, and what's on now), limits, insights and settings. Your notes are a tap away at the top of focus.",
                "Insights: your phone by day, week or month, against the period before, your usual, or a year back; unlocks by the hour; how your sessions held; and your habits.",
                "Habits: hold one and drag it to reorder, add one with the round button, and see the week as plain figures.",
                "Settings are sorted by screen: home screen, lock screen, widgets, search, apps and notes.",
                "The lock screen has its own look and widget options: colours, fonts, sizes, the clock, the note, the quote.",
                "Widgets open their options in place; the ones not shown sit apart, a tap from showing.",
                "Search: each action is in every search, only with its keyword, or off, sorted into find, do and look up, each of which you can switch off. Try it right on the page.",
                "The budget bar opens today by app, and the whole phone's budget can start at 30 minutes.",
                "The quote stays on the lock screen; notifications slide over it. A running block no longer shows as a timer.",
                "The nudge after time in a row should now start reliably, however you unlock.",
            ),
        ),
        ChangelogEntry(
            64,
            "0.9.18",
            listOf(
                "Replying from the lock screen, the widgets step aside: you see the conversation and what you type.",
                "The distraction tracker can be a line, a daily budget (for distracting apps or the whole phone), or your top apps, and can show your unlocks. refuge counts them itself.",
                "A running timer counts down on the lock screen, from the search or the Clock app; swipe it away.",
                "Statistics go month by month too.",
                "An optional nudge after so many minutes in a row on the phone.",
                "The note widget: text size, as few as 1 line, fewer card colours, dark or light text, and \"Open this note in full\" from a long press.",
                "The next event can show tomorrow's first one once today's are done.",
                "Quick notes show where they go: refuge, Obsidian or a file.",
                "Emergency is on your everyday home too while a session runs.",
            ),
        ),
        ChangelogEntry(
            63,
            "0.9.17",
            listOf(
                "Swipe the player away, or close it; it comes back with the next track.",
                "To-do boxes look like boxes: soft squares, filled with a tick when done, as you write and on your screens.",
                "Hold an empty spot on your home or lock screen to switch its widgets on or off, or go to its settings.",
                "The note beside the clock has a column of its own on the right.",
                "The note widget can have a background colour of its own.",
                "The weather's style, and which habits the widget shows, can differ between the home and lock screen.",
                "The home tab's line shows your time in distracting apps this week.",
            ),
        ),
        ChangelogEntry(
            62,
            "0.9.16",
            listOf(
                "Tap a note on your home or lock screen to write in it, title included; the note beside the clock too.",
                "\"Beside the clock\" and the calendar icon are set for the home and lock screen apart.",
                "A habit's popup leads to all your habits.",
                "The quote and the other widgets get their space above them again.",
            ),
        ),
        ChangelogEntry(
            61,
            "0.9.15",
            listOf(
                "The note widget is quieter and saves as you type: tap its lines to write right there, Enter for a new line; close the keyboard or go back to stop. Choose 3, 6 or 10 lines.",
                "With a small clock, the note can sit beside it, top right.",
                "Notes save as you type in the notes editor too.",
                "An optional notes button at the bottom right of the home screen.",
                "Tap the player to open its app; tap the distraction tracker for today's detail, on the lock screen too, with a way to your statistics.",
                "On the lock screen, tap the next event for the week ahead; with nothing coming, a calendar icon does the same.",
                "Notifications on the lock screen get the room the quote took at the foot.",
                "Space at the top can differ between the home and lock screen; widgets have a little more room between them.",
                "The status bar, app icons, the mark, the arrow and the notes button are now under Look.",
            ),
        ),
        ChangelogEntry(
            60,
            "0.9.14",
            listOf(
                "Settings, arranged by what they're for, with a search at the top: type \"keyword\", \"weather\" or \"colour\" to go straight there.",
                "Settings now say plainly that refuge's home screen takes over in minimal sessions and can be your everyday launcher, and that its lock screen is up to you.",
                "Widgets: pick the home screen or the lock screen at the top of the page.",
                "A note widget: one of your refuge notes on the home or lock screen, with boxes to tick and a line to add. Hold it to choose which note.",
                "Hold a widget on your home or lock screen to hide it, or change it there: the weather's style, the clock's size, the quote, your habits.",
                "A search keyword that's already taken now says what has it, and isn't set twice.",
                "\"Today by the hour\" is now the distraction tracker.",
            ),
        ),
        ChangelogEntry(
            59,
            "0.9.13",
            listOf(
                "Schedules and blocks can bring their own widgets to your home and lock screen while they run (\"On the screens\" in each).",
                "Start a block from the minimal screen: hold the refuge mark, use a gesture, or type its name in the search (\"b\" for short).",
                "Your blocks also appear on digital refuge's icon: long-press it in any launcher and tap one to start it.",
            ),
        ),
        ChangelogEntry(
            58,
            "0.9.12",
            listOf(
                "Habits: daily, every few days, a few times a week or month, or a count like pages or reps, each in its own colour. Tick them from the home tab, Settings → Habits, or a widget on your home and lock screen.",
                "A to-do note, kept at the top of your notes; add to it from the search (\"td\") or a quick note.",
                "Notes show boxes, bullets and indents as you write; tap a box to tick it.",
                "A \"now playing\" widget with play, pause and skip.",
                "Each schedule can choose what refuge's lock screen shows: as usual, only some apps and people, or nothing.",
                "Tap an event in the week ahead for its details, and open it in your calendar.",
                "Simpler gesture choices, with a search for apps; the screen-off gesture now works on phones that ignored it.",
                "Your own colour for the hour dots, and for each habit.",
            ),
        ),
        ChangelogEntry(
            57,
            "0.9.11",
            listOf(
                "Statistics are now about your days on the phone: today, two weeks day by day, apps by time and opens, the hours you use it most, and this week against last. Time in refuge sits lower down.",
                "With usage access (asked on the statistics page), every app, your unlocks and the days before refuge are counted, from Android's own record. It stays on the phone.",
                "The hour dots still need nothing extra; with usage access they read the same record, so the numbers always agree.",
            ),
        ),
        ChangelogEntry(
            56,
            "0.9.10",
            listOf(
                "Widgets: pick and order what's on your home screen and lock screen, each its own (greeting, clock, date, weather, next event, hours, quote). Hiding the clock is now a switch.",
                "Weather can show just the five days, without \"now\".",
                "Search settings list only what you've added; \"Add to the search\" offers the rest.",
                "Up to three messaging apps beside contacts: message, WhatsApp, Signal, Telegram. \"@anna running late\" opens the chat with it typed (copied for Signal and Telegram).",
                "A calculator in the search: \"12 * 3\" shows the answer; a tap copies it.",
                "Limits' pause uses the same rows as a block's steps, with \"harder each time\" by how much you choose.",
                "Schedules and blocks can carry their own mark on the session pill.",
            ),
        ),
        ChangelogEntry(
            55,
            "0.9.9",
            listOf(
                "Alarms and timers each have their own keyword in the search: \"a 7:30\", \"t 10 min\".",
                "The search shows what it found first, then a line, then what it can do with your words, so a tap meant for one can't land on the other.",
                "File search can look in several folders.",
                "Notes: Enter carries a list, to-do or numbered list on, new keys indent and outdent, and H steps through three heading sizes.",
                "The refuge mark can sit at the bottom left of the minimal screen, and the arrow to all apps can be hidden.",
                "A lock-screen gesture can turn the screen off.",
                "The emergency screen no longer lists always-available apps; they're in the full list.",
            ),
        ),
        ChangelogEntry(
            54,
            "0.9.8",
            listOf(
                "Keywords in the search: \"m cafe\" goes straight to maps, \"@anna\" to contacts, and an app's keyword opens it on its own. Change them in Search settings.",
                "The search can set alarms and timers (\"alarm 7:30\", \"timer 10 min\"), open settings pages, search in Spotify, and find Obsidian notes and files by name in a folder you choose.",
                "Limits: the pause before opening can be a typing challenge, and it can grow with each open today.",
                "Lock-screen notifications can come from people you choose, not only apps.",
                "Pulling down from the very top of the lock screen opens the notification shade.",
            ),
        ),
        ChangelogEntry(
            53,
            "0.9.7",
            listOf(
                "Tap the hour dots for your day so far: time in distracting apps and on the phone at all, against yesterday; the heaviest hour; the distracting apps you used most; and every hour as a bar.",
            ),
        ),
        ChangelogEntry(
            52,
            "0.9.6",
            listOf(
                "A double tap on the lock screen, and every lock-screen gesture can now write a quick note or show notifications too.",
                "On the minimal screen, the right side beside your apps is free for a double tap.",
                "Search suggestions are as large as the apps in the full list.",
            ),
        ),
        ChangelogEntry(
            51,
            "0.9.5",
            listOf(
                "Drag the search's choices into your order; switched off, one moves below the rest.",
                "Contacts in the search, if you switch them on: call, message or WhatsApp.",
                "An hour can also count as distracted after a while on the phone at all, and the dots can take your colours.",
                "Hide Android's status bar on the minimal and lock screens, under what's shown.",
            ),
        ),
        ChangelogEntry(
            50,
            "0.9.4",
            listOf(
                "Today by the hour: 24 dots on home, lit when you spent more than a few minutes in apps you call distracting. Choose them in settings.",
                "Gestures on the minimal screen: swipe down, left, right or double tap to open an app, write a quick note, see notifications, lock the phone, and more.",
                "Choose what the search offers, and in what order. Wikipedia only through its own app.",
                "Your notes from the home tab; more or less space above the clock; the lock screen outside sessions too, if digital refuge is your launcher.",
                "The launcher choice now lives in setup, and uninstalling from a long press works.",
            ),
        ),
        ChangelogEntry(
            49,
            "0.9.3",
            listOf(
                "digital refuge can be your home screen, if you want: settings › use as your home screen. The same calm screen all day, with your favourite apps, narrowed during sessions.",
                "Hold an app for its shortcuts, to add it to your home screen, rename it, hide it, or see its info.",
                "Settings are grouped by place: your home screen, your lock screen, your sessions.",
                "Covers now show a different message each time by default.",
            ),
        ),
        ChangelogEntry(
            48,
            "0.9.2",
            listOf(
                "The weather sits beside the clock, with new drawings of the sky; its words, today's range or the next days end the date line. A tap opens Breezy Weather.",
                "Weather for five days, on a line under the date, and a choice of °C or °F.",
                "Drag a notification down to read it, and the summary line down to see them all, without the arrows.",
                "While you write a reply on the lock screen, the keyboard has the room to itself.",
                "Search results are as large as your app names.",
            ),
        ),
        ChangelogEntry(
            47,
            "0.9.1",
            listOf(
                "Quick notes can go to today's daily note in Obsidian, made if it isn't there yet. Each file chooses how notes land: a list item, a to-do or a plain line, dated or not.",
                "Notes show their Markdown as you type, with brackets, bold, italic, headings, lists and to-dos a tap away.",
                "Weather can show today's range, or three days with their skies.",
                "On the lock screen, the arrow or a drag down each open a notification fully.",
                "The full app list's text follows your minimal home's size.",
            ),
        ),
        ChangelogEntry(
            46,
            "0.9.0",
            listOf(
                "On the lock screen, notifications start as one calm line. Drag one down to read it, reply, mark it as read, keep it for later or quiet it until morning; replies unlock, send and lock again.",
                "Swipe up on the minimal home for all your apps, A–Z, and a search that also looks things up, saves quick notes (to the app or your own files, like Obsidian) and adds events to your calendar.",
                "Tap the calendar line for the week ahead.",
                "Weather after the date, sent by Breezy Weather; this app still never goes online.",
            ),
        ),
        ChangelogEntry(
            45,
            "0.8.8.1",
            listOf(
                "Swipe a notification on the lock screen aside to clear it, as in Android's own shade.",
                "The lock screen's app swipes now start at the top, around the clock. The middle is the notifications', and the bottom still unlocks.",
            ),
        ),
        ChangelogEntry(
            44,
            "0.8.8",
            listOf(
                "Notifications can show on the session lock screen, from the apps you choose: only those the session lets through, and only as much as Android's own lock screen would show.",
                "Tap one to unlock and open it. Switch it on in the minimal home's settings; it asks for notification access.",
            ),
        ),
        ChangelogEntry(
            43,
            "0.8.7",
            listOf(
                "Hold the quote on either home screen to make it a favourite, never see it again, or move on to another. Favourites come round three times as often.",
                "A quotes page, under the minimal home's settings: add your own, or paste many at once, and choose to see the app's and yours, only yours, or only favourites.",
                "Look back at the last ten quotes shown, and keep the one you liked.",
                "The typing challenge draws on the same quotes: your own in, hidden ones out.",
            ),
        ),
        ChangelogEntry(
            41,
            "0.8.6",
            listOf(
                "Minimal mode now lets the recent-apps view through, where your phone shows it as a screen of its own: close stuck or unused apps there. Anything you open from it follows the usual rules.",
                "The calendar line only appears when something is still to come today.",
            ),
        ),
        ChangelogEntry(
            40,
            "0.8.5",
            listOf(
                "Choose the words a cover shows, for each schedule, block and limit: one in particular, a different one each time, or your own.",
                "Your own words can join the mix, or wait to be picked.",
            ),
        ),
        ChangelogEntry(
            39,
            "0.8.4",
            listOf(
                "The minimal home's text is the app's cream again, and you can choose its colour.",
                "The clock has a size of its own now, and can go much smaller.",
                "The bright green is back among the accents, if you miss it. Sage stays the default.",
                "On the lock screen, a swipe from the middle can open an app, or the camera without unlocking.",
                "Today's next event can sit under the date, read from the calendar already on your phone.",
            ),
        ),
        ChangelogEntry(
            38,
            "0.8.3",
            listOf(
                "A calmer sage green throughout, and the app now stays dark whatever your phone is set to.",
                "Gentler buttons where you're asked to pause, and limits that fill like a tide as the day's minutes go.",
                "Choose the minimal home's fonts: one for the clock and apps, one for the quote — or add your own.",
                "A limit can now be changeable only at the hours you pick, like a schedule.",
            ),
        ),
        ChangelogEntry(
            37,
            "0.8.2",
            listOf(
                "Every page now starts the same way: a large, light title on the same soft green fade.",
                "In light mode that fade is a pale green, instead of the dark band some pages had.",
                "The full screens in front of an app — blocked, paused, out of time — share one calm layout.",
                "A limit's page looks like a schedule's: tap its name to rename it.",
            ),
        ),
        ChangelogEntry(
            36,
            "0.8.1",
            listOf(
                "Your week is back on home, as one quiet line at the foot. Tap it for the full picture.",
                "The days are now bars: how long you spent in refuge each day, green when it held. Tap one for its figures.",
                "Unlocking can ask how long you need: pick a few minutes, or the rest of it, then do the steps. Set it under \"how hard to leave\", or \"when it runs out\" for a limit.",
                "A limit's pause can let you into all its apps at once, or only the one you opened.",
            ),
        ),
        ChangelogEntry(
            35,
            "0.8.0",
            listOf(
                "A new limits tab: a few breaths before the apps that pull hardest, and a daily budget for them if you like.",
                "Your refuge, on the same tab: the week in figures, four weeks of days, and emergency breaks on a line of their own.",
                "Started a block by mistake? For ten seconds there's an undo, on home and in the notification. It doesn't count against you.",
                "The wait before unlocking now breathes with you: in for four, out for six.",
            ),
        ),
    )

    /** The newest entry you haven't seen yet, if any. */
    fun unseen(lastSeen: Int, installed: Int): ChangelogEntry? =
        entries.filter { it.versionCode in (lastSeen + 1)..installed }.maxByOrNull { it.versionCode }

    /** The installed app's versionCode. */
    fun installedVersion(context: Context): Int =
        runCatching {
            PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)).toInt()
        }.getOrDefault(0)
}
