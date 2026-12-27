package com.bolbuddy

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.core.content.getSystemService
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.data.BolBuddyDatabase
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.reminders.LessonReminders
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real notifications of a plan that is only in memory. */
@RunWith(AndroidJUnit4::class)
class LessonRemindersTest {
    private class Settings : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = transform(data.value).also { data.value = it }
    }

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService<NotificationManager>()!!
    private val database = Room.inMemoryDatabaseBuilder(context, BolBuddyDatabase::class.java).build()
    private val repository = PracticeDataRepository(database)
    private val preferences = BolBuddyPreferences(Settings())
    private val reminders = LessonReminders(context, repository, preferences)

    @Before
    fun allow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        manager.cancelAll()
    }

    @After
    fun cleanUp() = runBlocking {
        preferences.update { it.copy(remindersEnabled = false) }
        reminders.askAgain() // takes the alarm back
        manager.cancelAll()
        database.close()
    }

    /** Plans the table of 7 for Meera so many minutes from now. */
    private suspend fun planTable(minutesFromNow: Long): LocalDateTime {
        val start = LocalDateTime.now().plusMinutes(minutesFromNow)
        val meera = repository.createProfile("Meera", "Class 4")
        repository.addToPlan(meera.id, PlanTarget(tableNumber = 7), setOf(start.dayOfWeek.value), start.hour * 60 + start.minute)
        return start.withSecond(0).withNano(0)
    }

    private suspend fun shown(): List<StatusBarNotification> {
        delay(700) // the system shows them a moment later
        return manager.activeNotifications.toList()
    }

    private val StatusBarNotification.title get() = notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    @Test
    fun aCounterRunsToTheStartAndComesBackAfterItWasSwipedAway() = runBlocking {
        preferences.update { it.copy(remindersEnabled = true) }
        val start = planTable(minutesFromNow = 9)
        reminders.remind(meantFor = start.minusMinutes(10))
        val first = shown().single()
        assertTrue(first.title.startsWith("Meera, your lesson is at"))
        assertEquals("Table of 7", first.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertTrue(first.notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(first.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)

        reminders.remind(meantFor = start.minusMinutes(10))
        assertEquals(1, shown().size) // never two of one lesson
        manager.cancelAll()
        assertEquals(0, shown().size)
        reminders.remind(meantFor = start.minusMinutes(10))
        assertEquals(1, shown().size)
    }

    @Test
    fun atTheStartItSaysSo() = runBlocking {
        preferences.update { it.copy(remindersEnabled = true) }
        val start = planTable(minutesFromNow = 0)
        reminders.remind(meantFor = start)
        assertEquals("Meera, time to start", shown().single().title)
    }

    @Test
    fun aSingleLessonIsAnnouncedOnItsDayOnly() = runBlocking {
        preferences.update { it.copy(remindersEnabled = true) }
        val start = LocalDateTime.now().plusMinutes(9).withSecond(0).withNano(0)
        val riya = repository.createProfile("Riya", "Class 4")
        fun minuteOfDay() = start.hour * 60 + start.minute
        repository.addToPlanOnce(riya.id, PlanTarget(tableNumber = 7), start.toLocalDate().plusWeeks(1), minuteOfDay())
        reminders.remind(meantFor = start.minusMinutes(10))
        assertEquals(0, shown().size)
        repository.addToPlanOnce(riya.id, PlanTarget(tableNumber = 7), start.toLocalDate(), minuteOfDay())
        reminders.remind(meantFor = start.minusMinutes(10))
        assertEquals(1, shown().size)
    }

    @Test
    fun nothingComesWhenRemindersAreOffOrTheLessonIsLater() = runBlocking {
        val start = planTable(minutesFromNow = 9)
        reminders.remind(meantFor = start.minusMinutes(10)) // not asked yet
        assertEquals(0, shown().size)
        preferences.update { it.copy(remindersEnabled = false) }
        reminders.remind(meantFor = start.minusMinutes(10))
        assertEquals(0, shown().size)
        preferences.update { it.copy(remindersEnabled = true) }
        reminders.remind(meantFor = start.minusMinutes(8)) // that one is still to come
        assertEquals(0, shown().size)
    }
}
