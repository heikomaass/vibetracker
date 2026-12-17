package de.maass.zeiterfassung

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.data.NotebookPreferences
import de.maass.zeiterfassung.location.DayChangeAlarm
import de.maass.zeiterfassung.location.OfficeGeofence
import de.maass.zeiterfassung.notebook.NotebookSyncWorker
import de.maass.zeiterfassung.notification.TimerController
import de.maass.zeiterfassung.notification.TimerNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

@HiltAndroidApp
class ZeiterfassungApp : Application() {

    @Inject lateinit var repository: TimeTrackingRepository
    @Inject lateinit var timer: TimerController
    @Inject lateinit var notification: TimerNotification
    @Inject lateinit var clock: Clock
    @Inject lateinit var officeGeofence: OfficeGeofence
    @Inject lateinit var dayChangeAlarm: DayChangeAlarm
    @Inject lateinit var notebookPreferences: NotebookPreferences

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        notification.createChannel()
        appScope.launch {
            repository.initializeIfEmpty(LocalDate.now(clock))
            timer.refreshNotification()
            // Once a day is enough: this also runs for every geofence/alarm broadcast.
            officeGeofence.syncIfNewDay()
            dayChangeAlarm.schedule()
            NotebookSyncWorker.schedule(this@ZeiterfassungApp, notebookPreferences.current().enabled)
        }
    }
}
