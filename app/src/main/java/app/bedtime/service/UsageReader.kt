package app.bedtime.service

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import app.bedtime.data.UseEvent
import app.bedtime.data.UseMonths

/**
 * Android's own record of which app was in front and when, the one Digital Wellbeing reads. Only with
 * usage access, which you grant in Android's settings; refuge's own count stands in without it.
 */
object UsageReader {
    fun hasAccess(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Android's usage access page, at digital refuge where the phone allows it. */
    fun accessIntent(context: Context): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Opens Android's usage access page, falling back to the general list on older or custom ROMs. */
    fun openAccessSettings(context: Context) {
        val attempts = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(accessIntent(context))
            add(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            add(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        attempts.firstOrNull { intent -> runCatching { context.startActivity(intent) }.isSuccess }
    }

    /**
     * Apps whose time isn't phone use: the home screens, refuge's own home and lock screens among them.
     * The rest of refuge (notes, insights, settings) counts like any app.
     */
    fun excluded(context: Context): Set<String> {
        val homes = runCatching {
            context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
                .map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        return (homes - context.packageName + app.bedtime.data.OwnScreens.homeAndLock(context.packageName)).toSet()
    }

    /** For Android's monthly records, which can't tell refuge's screens apart: refuge left out altogether there. */
    fun excludedMonths(context: Context): Set<String> = excluded(context) + context.packageName

    /** The events from [from] to [to], as far back as Android keeps them; empty without access. */
    /** Each app's time in Android's monthly records between [from] and [to]; empty without access. */
    fun monthBuckets(context: Context, from: Long, to: Long): List<UseMonths.Bucket> {
        if (!hasAccess(context)) return emptyList()
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        return runCatching {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_MONTHLY, from, to).orEmpty()
                .map { UseMonths.Bucket(it.packageName, it.firstTimeStamp, it.lastTimeStamp, it.totalTimeInForeground / 1000) }
        }.getOrDefault(emptyList())
    }

    /** Local midnight epoch millis for [day] in [zone]. */
    fun dayStartMillis(day: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long =
        java.time.LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant().toEpochMilli()

    /** Today's Android usage events (with a 2-hour lookback before midnight for sessions crossing 00:00); empty without usage access. */
    fun todayEvents(
        context: Context,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
        now: Long = System.currentTimeMillis(),
    ): List<UseEvent> {
        if (!hasAccess(context)) return emptyList()
        val day = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
        val start = dayStartMillis(day, zone)
        return events(context, start - 2 * 3_600_000L, now)
    }

    fun events(context: Context, from: Long, to: Long): List<UseEvent> {
        if (!hasAccess(context)) return emptyList()
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val out = mutableListOf<UseEvent>()
        runCatching {
            val events = manager.queryEvents(from, to)
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                val kind = when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> UseEvent.Kind.RESUMED
                    UsageEvents.Event.ACTIVITY_PAUSED -> UseEvent.Kind.PAUSED
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UseEvent.Kind.SCREEN_OFF
                    UsageEvents.Event.KEYGUARD_HIDDEN -> UseEvent.Kind.UNLOCK
                    else -> null
                } ?: continue
                out.add(UseEvent(e.timeStamp, kind, app.bedtime.data.OwnScreens.marked(e.packageName.orEmpty(), e.className, context.packageName)))
            }
        }
        return out
    }
}
