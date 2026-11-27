package de.maass.zeiterfassung.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Handles the "Stopp" action of the ongoing notification. */
@AndroidEntryPoint
class StopTimerReceiver : BroadcastReceiver() {

    @Inject lateinit var timer: TimerController

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                timer.stop()
            } finally {
                pending.finish()
            }
        }
    }
}
