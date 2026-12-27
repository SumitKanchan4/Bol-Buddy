package com.bolbuddy.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.bolbuddy.MainActivity
import com.bolbuddy.R
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PlannedLesson
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.domain.ReminderTimes
import com.bolbuddy.di.BolBuddyApplication
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.plan.clockTime
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/** The lesson that was tapped in a reminder. */
data class ReminderTap(val kidId: Long, val lessonId: Long) {
    companion object {
        private const val EXTRA_KID = "reminder_kid"
        private const val EXTRA_LESSON = "reminder_lesson"

        fun from(intent: Intent?): ReminderTap? {
            val lessonId = intent?.getLongExtra(EXTRA_LESSON, 0L)?.takeIf { it > 0L } ?: return null
            return ReminderTap(intent.getLongExtra(EXTRA_KID, 0L), lessonId)
        }
    }

    fun putInto(intent: Intent): Intent = intent.putExtra(EXTRA_KID, kidId).putExtra(EXTRA_LESSON, lessonId)
}

/**
 * Announces the planned lessons of every child. The phone is asked for one alarm at a time: the next one.
 * Each alarm shows what is due and asks for the one after it, and the open app keeps it right when the plan changes.
 */
class LessonReminders(
    private val context: Context,
    private val repository: PracticeDataRepository,
    private val preferences: BolBuddyPreferences,
) {
    private class Upcoming(val kid: KidProfileEntity, val lesson: PlannedLesson, val start: LocalDateTime)

    private val alarms = context.getSystemService<AlarmManager>()
    private val notifications = NotificationManagerCompat.from(context)

    /** Runs as long as the app is open. */
    suspend fun keepUpToDate() = observePlans().collect { plans ->
        val today = LocalDate.now()
        plans.forEach { (_, plan) -> plan.lessonsOn(today).filter { plan.isDone(it, today) }.forEach { notifications.cancel(it.notificationId) } }
        askForNext(upcoming(plans), after = LocalDateTime.now())
    }

    /** After the phone was started or its clock changed. */
    suspend fun askAgain() = askForNext(upcoming(observePlans().first()), after = LocalDateTime.now())

    /** [meantFor] is when the alarm should have come. */
    suspend fun remind(meantFor: LocalDateTime) {
        val now = LocalDateTime.now()
        val upcoming = upcoming(observePlans().first())
        upcoming.filter { ReminderTimes.isDue(it.start, meantFor, now) }.forEach { show(it, now) }
        askForNext(upcoming, after = now)
    }

    /** Every child with the plan of this year's class. Empty while reminders are off. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observePlans(): Flow<List<Pair<KidProfileEntity, StudyPlan>>> =
        combine(repository.observeProfiles(), preferences.preferences) { kids, prefs -> if (prefs.remindersEnabled == true) kids else emptyList() }
            .flatMapLatest { kids ->
                if (kids.isEmpty()) return@flatMapLatest flowOf(emptyList())
                combine(kids.map { repository.observePlan(it.id, it.activeClass, weekStart = LocalDate.now()) }) { plans -> kids.zip(plans) }
            }.flowOn(Dispatchers.Default)

    private fun upcoming(plans: List<Pair<KidProfileEntity, StudyPlan>>): List<Upcoming> {
        val today = LocalDate.now()
        return plans.flatMap { (kid, plan) ->
            // The same weekday next week is included, for a lesson that is over today. A single lesson may be far away.
            val days = (0L..DAYS_AHEAD).map(today::plusDays) + plan.lessons.mapNotNull { it.onlyDay }.filter { it > today.plusDays(DAYS_AHEAD) }.distinct()
            days.flatMap { day ->
                plan.lessonsOn(day).filterNot { plan.isDone(it, day) }.map { Upcoming(kid, it, day.atTime(LocalTime.MIN.plusMinutes(it.minuteOfDay.toLong()))) }
            }
        }
    }

    private fun askForNext(upcoming: List<Upcoming>, after: LocalDateTime) {
        val alarms = alarms ?: return
        val next = ReminderTimes.next(upcoming.map { it.start }, after)
        if (next == null) {
            AlarmKind.entries.forEach { alarms.cancel(alarmIntent(it, at = 0L)) }
            return
        }
        val at = next.toEpochMilli()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(AlarmKind.SLEEPING, at))
        } else {
            // Without the permission for exact alarms, the first one comes in time, but not while the phone sleeps deeply.
            // The second one does, and is the later the longer ahead it was asked for: up to an hour. So it only goes
            // half of the way and asks again from there. The one that comes first moves both on.
            alarms.setWindow(AlarmManager.RTC_WAKEUP, at, SHORTEST_WINDOW_MS, alarmIntent(AlarmKind.AWAKE, at))
            val step = ReminderTimes.stepTowards(next, after).toEpochMilli()
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, step, alarmIntent(AlarmKind.SLEEPING, step))
        }
    }

    private enum class AlarmKind { AWAKE, SLEEPING }

    private fun alarmIntent(kind: AlarmKind, at: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        kind.ordinal,
        Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_REMIND).putExtra(ReminderReceiver.EXTRA_MEANT_FOR, at),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission") // areAllowed checks it
    private fun show(upcoming: Upcoming, now: LocalDateTime) {
        if (!areAllowed(context)) return
        val texts = ContextCompat.getContextForLanguage(context) // the language chosen in the app, not that of the phone
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, texts.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_HIGH),
        )
        val lesson = upcoming.lesson
        val name = lesson.target.tableNumber?.let { texts.getString(R.string.home_table_title, it) } ?: lesson.title.orEmpty()
        val subject = lesson.subjectName?.let { subjectTitle(texts, it) }
        val hasBegun = now >= upcoming.start
        val start = upcoming.start.toEpochMilli()
        val tap = ReminderTap(upcoming.kid.id, lesson.id)
        val open = tap.putInto(Intent(context, MainActivity::class.java)).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setData(Uri.fromParts("lesson", "${lesson.id}", null)) // extras alone would not tell two lessons apart
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_plan)
            .setColor(BolBuddyColors.PrimaryBlue.toArgb())
            .setContentTitle(
                if (hasBegun) {
                    texts.getString(R.string.reminder_now, upcoming.kid.name)
                } else {
                    texts.getString(R.string.reminder_soon, upcoming.kid.name, clockTime(texts, lesson.minuteOfDay))
                },
            )
            .setContentText(if (subject == null) name else texts.getString(R.string.name_in_book, subject, name))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true) // it rings again only when it was swiped away
            .setShowWhen(!hasBegun)
            .setWhen(start)
            .setUsesChronometer(!hasBegun)
            .setChronometerCountDown(!hasBegun)
            // Not gone at the start itself: a sleeping phone may bring "time to start" some minutes late.
            .setTimeoutAfter(start + STAYS_AFTER_START_MS - now.toEpochMilli())
            .build()
        notifications.notify(lesson.notificationId, notification)
    }

    private val PlannedLesson.notificationId: Int get() = id.toInt()

    private fun LocalDateTime.toEpochMilli(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    companion object {
        private const val CHANNEL = "lesson_reminders"
        private const val DAYS_AHEAD = 7L

        /** Android 12 and newer make a shorter one this long. */
        private const val SHORTEST_WINDOW_MS = 10 * 60_000L
        private const val STAYS_AFTER_START_MS = 15 * 60_000L

        /** Whether the phone lets the app show reminders. The user can change this at any time in the phone's settings. */
        fun areAllowed(context: Context): Boolean =
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
}

/** Woken by the alarm, and by what makes a phone forget its alarms or changes when they are due. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminders = (context.applicationContext as BolBuddyApplication).container.lessonReminders
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val meantFor = intent.getLongExtra(EXTRA_MEANT_FOR, 0L)
                if (intent.action == ACTION_REMIND && meantFor > 0L) {
                    reminders.remind(LocalDateTime.ofInstant(Instant.ofEpochMilli(meantFor), ZoneId.systemDefault()))
                } else {
                    reminders.askAgain()
                }
            } catch (e: Exception) {
                Log.w(TAG, "No reminder this time", e) // the open app asks for the next one
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REMIND = "com.bolbuddy.REMIND"
        const val EXTRA_MEANT_FOR = "meant_for"
        private const val TAG = "LessonReminders"
    }
}
