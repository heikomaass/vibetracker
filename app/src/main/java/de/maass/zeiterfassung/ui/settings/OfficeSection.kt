package de.maass.zeiterfassung.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.maass.zeiterfassung.location.GeofenceStatus
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val LOG_TIME = DateTimeFormatter.ofPattern("dd.MM. HH:mm")
private const val MIN_RADIUS = 25f
private const val MAX_RADIUS = 150f
private const val LOG_PREVIEW = 10

/** Settings for automatic tracking at the office (geofence). */
@Composable
fun OfficeSection(viewModel: OfficeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    val foregroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        viewModel.refresh()
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) viewModel.setOfficeHere()
    }
    // From Android 11 on this opens the app's location settings, where "Immer zulassen" is chosen.
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refresh()
    }
    val requestBackground = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    val settings = state.settings
    val office = settings.location

    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            "Startet die Erfassung, wenn du 2 Minuten im Büro bist, und beendet sie, wenn du es verlässt. " +
                "Beides kannst du in der Benachrichtigung rückgängig machen. Nur an Arbeitstagen, nicht an " +
                "Wochenenden, Feiertagen und ganztägigen Abwesenheiten.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    ListItem(
        headlineContent = { Text("Im Büro automatisch erfassen") },
        supportingContent = {
            Text(
                when {
                    office == null -> "Zuerst den Büro-Standort festlegen"
                    !settings.enabled -> "Aus"
                    state.status == GeofenceStatus.MISSING_PERMISSION || !state.hasBackgroundLocation ->
                        "Wartet auf Standortzugriff „Immer zulassen“"
                    state.status == GeofenceStatus.FAILED -> "Fehler, siehe Protokoll"
                    state.status == GeofenceStatus.PAUSED -> "Heute pausiert (kein Arbeitstag)"
                    else -> "Aktiv (Radius ${office.radiusMeters} m)"
                },
            )
        },
        trailingContent = {
            Switch(
                checked = settings.enabled,
                enabled = office != null,
                onCheckedChange = { enabled ->
                    viewModel.setEnabled(enabled)
                    if (enabled && !state.hasBackgroundLocation) requestBackground()
                },
            )
        },
    )
    if (settings.enabled && office != null && !state.hasBackgroundLocation) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                "Damit das Büro auch bei geschlossener App erkannt wird, braucht die App den Standortzugriff " +
                    "„Immer zulassen“.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Button(onClick = requestBackground) { Text("Standortzugriff erlauben") }
        }
    }

    ListItem(
        headlineContent = { Text("Büro-Standort") },
        supportingContent = {
            Text(
                office?.let {
                    "%.5f, %.5f".format(java.util.Locale.ROOT, it.latitude, it.longitude) +
                        (settings.setupAccuracyMeters?.let { acc -> " · gemessen mit ±$acc m" } ?: "")
                } ?: "Noch nicht festgelegt",
            )
        },
    )
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                enabled = !state.measuring,
                onClick = {
                    if (state.hasFineLocation) {
                        viewModel.setOfficeHere()
                    } else {
                        foregroundLauncher.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                        )
                    }
                },
            ) { Text("Hier ist mein Büro") }
            if (state.measuring) {
                Spacer(Modifier.width(12.dp))
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Position wird bestimmt …", style = MaterialTheme.typography.bodySmall)
            }
        }
        state.measureResult?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
        Text(
            "Am besten an deinem Arbeitsplatz drücken. Die App misst einige Sekunden und nimmt die genaueste Position.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        if (office != null) {
            var radius by remember(office.radiusMeters) { mutableFloatStateOf(office.radiusMeters.toFloat()) }
            Spacer(Modifier.height(16.dp))
            Text("Radius: ${radius.roundToInt()} m", style = MaterialTheme.typography.bodyLarge)
            Slider(
                value = radius,
                onValueChange = { radius = it },
                onValueChangeFinished = { viewModel.setRadius(radius.roundToInt()) },
                valueRange = MIN_RADIUS..MAX_RADIUS,
                steps = ((MAX_RADIUS - MIN_RADIUS) / 5).toInt() - 1,
            )
            Text(
                "Kleiner = gebäudegenauer, aber GPS im Gebäude springt öfter heraus. Liegt ein anderes Gebäude " +
                    "100 m entfernt, sollte der Radius höchstens etwa 50 m betragen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "Akku: Auf manchen Geräten (z. B. Xiaomi) kommen Ereignisse verspätet oder gar nicht, wenn die App " +
                "im Energiesparmodus ist. Stelle „Akku-Sparmodus“ für die App auf „Keine Einschränkungen“.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        }) { Text("App-Einstellungen öffnen") }
    }
}

/** Event log of the automatic tracking (office and notebook), for calibration and checking. */
@Composable
fun AutomationLog(viewModel: OfficeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Protokoll (automatische Erfassung)", style = MaterialTheme.typography.titleSmall)
            if (state.log.isNotEmpty()) TextButton(onClick = viewModel::clearLog) { Text("Leeren") }
        }
        if (state.log.isEmpty()) {
            Text(
                "Noch keine Ereignisse.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.log.take(LOG_PREVIEW).forEach { entry ->
            Text(
                "${LOG_TIME.format(entry.time.atZone(ZoneId.systemDefault()))}  ${entry.message}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }
}
