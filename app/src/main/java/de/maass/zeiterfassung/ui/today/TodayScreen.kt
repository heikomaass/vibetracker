package de.maass.zeiterfassung.ui.today

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.maass.zeiterfassung.R
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.ui.entry.EntryDraft
import de.maass.zeiterfassung.ui.entry.EntryEditorDialog
import de.maass.zeiterfassung.ui.formatBalance
import de.maass.zeiterfassung.ui.formatDuration
import de.maass.zeiterfassung.ui.theme.LocalBalanceColors
import de.maass.zeiterfassung.ui.theme.ZeiterfassungTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val DATE = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN)
private val TIME = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun TodayScreen(onOpenDay: (LocalDate) -> Unit, viewModel: TodayViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onNotificationPermissionResult()
    }
    var editor by remember { mutableStateOf<EditorRequest?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    TodayContent(
        state = state,
        onToggle = {
            viewModel.toggleTimer()
            if (!state.isRunning && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onEdit = { onOpenDay(state.today) },
        onAddManual = { scope.launch { editor = EditorRequest(viewModel.newDraft(), isRunning = false, "Zeit nachtragen") } },
        onEditEntry = { row ->
            editor = EditorRequest(
                EntryDraft(
                    id = row.entry.id,
                    start = row.from,
                    end = row.to,
                    breakMinutes = row.breakMinutes,
                    note = row.entry.note.orEmpty(),
                ),
                isRunning = row.entry.end == null,
                title = "Eintrag bearbeiten",
            )
        },
        snackbar = snackbar,
        onDelete = { entry ->
            viewModel.delete(entry)
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                val result = snackbar.showSnackbar("Eintrag gelöscht", actionLabel = "Rückgängig")
                if (result == SnackbarResult.ActionPerformed) viewModel.restore(entry)
            }
        },
    )

    editor?.let {
        EntryEditorDialog(
            initial = it.draft,
            isRunning = it.isRunning,
            title = it.title,
            onDismiss = { editor = null },
            onSave = viewModel::save,
        )
    }
}

/** Opens the entry dialog for a new ([EntryDraft.id] 0) or an existing entry of today. */
private data class EditorRequest(val draft: EntryDraft, val isRunning: Boolean, val title: String)

@Composable
fun TodayContent(
    state: TodayUiState,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onAddManual: () -> Unit,
    snackbar: SnackbarHostState,
    onDelete: (WorkEntry) -> Unit,
    onEditEntry: (EntryRow) -> Unit,
) {
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Heute", style = MaterialTheme.typography.headlineMedium)
            Text(
                DATE.format(state.today),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            dayLabel(state)?.let { label ->
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        label,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
            Text(
                formatDuration(state.workedMinutes + state.creditMinutes) + " h",
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                "von ${formatDuration(state.targetMinutes)} h",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.targetMinutes > 0) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = {
                        ((state.workedMinutes + state.creditMinutes).toFloat() / state.targetMinutes).coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth(0.7f),
                )
            }

            Spacer(Modifier.height(32.dp))
            Button(
                onClick = onToggle,
                enabled = !state.loading,
                shape = CircleShape,
                modifier = Modifier.size(160.dp),
                colors = if (state.isRunning) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(if (state.isRunning) "Stopp" else "Start", style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                state.runningSince?.let { "Läuft seit ${TIME.format(it)} Uhr" } ?: "Gestoppt",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onAddManual, enabled = !state.loading) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Zeit nachtragen")
            }

            Spacer(Modifier.height(32.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BalanceCard("Woche", state.weekBalanceMinutes, Modifier.weight(1f))
                BalanceCard("Gesamt", state.totalBalanceMinutes, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Ein Minus von heute wird erst ab morgen verrechnet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Einträge heute", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onEdit) { Text("Bearbeiten") }
            }
            if (state.entries.isNotEmpty()) {
                Text(
                    "Tippen zum Bearbeiten, nach links wischen zum Löschen",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            state.entries.forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider()
                // Keyed so a deleted-then-restored entry gets a fresh swipe state.
                key(entry.entry.id) {
                    SwipeToDelete(onDelete = { onDelete(entry.entry) }) {
                        EntryRowItem(entry, onClick = { onEditEntry(entry) })
                    }
                }
            }
        }
    }
}

private fun dayLabel(state: TodayUiState): String? = when {
    state.holidayName != null -> state.holidayName
    state.absenceType == AbsenceType.VACATION -> "Urlaub"
    state.absenceType == AbsenceType.SICK -> "Krank"
    state.absenceType == AbsenceType.OTHER -> "Abwesend"
    state.targetMinutes == 0 -> "Kein Arbeitstag"
    else -> null
}

@Composable
private fun BalanceCard(label: String, minutes: Int, modifier: Modifier = Modifier) {
    val colors = LocalBalanceColors.current
    Card(modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                formatBalance(minutes) + " h",
                style = MaterialTheme.typography.headlineSmall,
                color = when {
                    minutes > 0 -> colors.positive
                    minutes < 0 -> colors.negative
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

/**
 * Swipe left to delete: past a third of the width or with a quick fling.
 * Hand-rolled because Material's SwipeToDismissBox (1.4.0) snaps back unless dragged all the way.
 */
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    val flingVelocity = with(LocalDensity.current) { 400.dp.toPx() }
    // Updated synchronously while dragging; animated only after release.
    val dragState = rememberDraggableState { delta ->
        offset = (offset + delta).coerceIn(-width.toFloat(), 0f)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width }
            .clipToBounds(),
    ) {
        if (offset < 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    contentDescription = "Löschen",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .offset { IntOffset(offset.roundToInt(), 0) }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStopped = { velocity ->
                        val delete = offset < -width / 3f || velocity < -flingVelocity
                        animate(offset, if (delete) -width.toFloat() else 0f) { value, _ -> offset = value }
                        if (delete) onDelete()
                    },
                ),
        ) { content() }
    }
}

@Composable
private fun EntryRowItem(entry: EntryRow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text("${TIME.format(entry.from)} – ${entry.to?.let(TIME::format) ?: "läuft"}")
            if (entry.breakMinutes > 0) {
                Text(
                    "Pause ${entry.breakMinutes} min",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(formatDuration(entry.minutes) + " h")
    }
}

@PreviewLightDark
@Composable
private fun TodayPreview() {
    ZeiterfassungTheme(dynamicColor = false) {
        TodayContent(
            state = TodayUiState(
                loading = false,
                today = LocalDate.of(2026, 11, 19),
                runningSince = LocalTime.of(13, 0),
                workedMinutes = 215,
                targetMinutes = 240,
                weekBalanceMinutes = 45,
                totalBalanceMinutes = -30,
                entries = listOf(
                    EntryRow(WorkEntry(1, Instant.EPOCH, Instant.EPOCH), LocalTime.of(8, 0), LocalTime.of(10, 0), 0, 120),
                    EntryRow(WorkEntry(2, Instant.EPOCH, null), LocalTime.of(13, 0), null, 0, 95),
                ),
            ),
            onToggle = {},
            onEdit = {},
            onAddManual = {},
            snackbar = SnackbarHostState(),
            onDelete = {},
            onEditEntry = {},
        )
    }
}
