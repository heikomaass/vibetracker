package de.maass.zeiterfassung.notification

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** "Rückgängig" for automatic starts/stops from the notifications. */
@AndroidEntryPoint
class AutoUndoReceiver : BroadcastReceiver() {

    @Inject lateinit var timer: TimerController

    override fun onReceive(context: Context, intent: Intent) {
        val entryId = intent.getLongExtra(EXTRA_ENTRY_ID, -1).takeIf { it >= 0 } ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_UNDO_START -> timer.undoAutoStart(entryId)
                    ACTION_UNDO_STOP -> timer.undoAutoStop(entryId)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_UNDO_START = "de.maass.zeiterfassung.UNDO_AUTO_START"
        const val ACTION_UNDO_STOP = "de.maass.zeiterfassung.UNDO_AUTO_STOP"
        private const val EXTRA_ENTRY_ID = "entry_id"

        fun intent(context: Context, action: String, entryId: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            // Distinct request codes so start/stop undo intents don't replace each other.
            if (action == ACTION_UNDO_START) 10 else 11,
            Intent(context, AutoUndoReceiver::class.java).setAction(action).putExtra(EXTRA_ENTRY_ID, entryId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
