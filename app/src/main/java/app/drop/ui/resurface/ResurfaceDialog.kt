package app.drop.ui.resurface

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.drop.R
import app.drop.resurface.Preset
import app.drop.resurface.ResurfaceTime
import app.drop.ui.icons.ActionIcons
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.destructiveTextButtonColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

const val RESURFACE_DIALOG_TAG = "resurface-dialog"

/** "Sat 6 Dec, 09:00", in the phone's language and clock style. */
fun formatResurfaceTime(context: Context, time: LocalDateTime): String {
    val skeleton = if (DateFormat.is24HourFormat(context)) "EEEdMMMHHmm" else "EEEdMMMhmma"
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)
    return time.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

private enum class Step { Presets, Date, Time }

/**
 * Asks when a note should come back: a few quick choices, or a date then a time. [onRemove] is
 * offered when the note already has a time. Past times are refused.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResurfaceDialog(
    now: () -> LocalDateTime,
    onSchedule: (LocalDateTime) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val c = DropTheme.colors
    val context = LocalContext.current
    var step by rememberSaveable { mutableStateOf(Step.Presets) }
    var pickedDate by rememberSaveable { mutableStateOf<String?>(null) }
    var tooEarly by rememberSaveable { mutableStateOf(false) }
    val dialogModifier = Modifier.testTag(RESURFACE_DIALOG_TAG)

    when (step) {
        Step.Presets -> AlertDialog(
            onDismissRequest = onDismiss,
            modifier = dialogModifier,
            containerColor = c.surfaceElevated,
            title = { Text(stringResource(R.string.resurface_dialog_title), color = c.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.resurface_dialog_body), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    val current = now()
                    Preset.entries.forEach { preset ->
                        val at = ResurfaceTime.presetTime(preset, current) ?: return@forEach
                        val label = when (preset) {
                            Preset.LaterToday -> R.string.resurface_later_today
                            Preset.Tomorrow -> R.string.resurface_tomorrow
                            Preset.Weekend -> R.string.resurface_weekend
                            Preset.NextWeek -> R.string.resurface_next_week
                        }
                        OptionRow(stringResource(label), formatResurfaceTime(context, at), "resurface-preset-${preset.name}") { onSchedule(at) }
                    }
                    OptionRow(stringResource(R.string.resurface_pick), null, "resurface-pick") { step = Step.Date }
                    Text(stringResource(R.string.resurface_timing_note), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_cancel)) }
            },
            dismissButton = onRemove?.let { remove ->
                {
                    TextButton(onClick = remove, colors = destructiveTextButtonColors(), modifier = Modifier.testTag("resurface-remove")) {
                        Text(stringResource(R.string.resurface_remove))
                    }
                }
            },
        )

        Step.Date -> {
            val today = now().toLocalDate()
            val state = rememberDatePickerState(
                initialSelectedDateMillis = today.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                        !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isBefore(today)
                },
            )
            DatePickerDialog(
                onDismissRequest = onDismiss,
                modifier = dialogModifier,
                confirmButton = {
                    TextButton(
                        onClick = {
                            state.selectedDateMillis?.let {
                                pickedDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()
                                step = Step.Time
                            }
                        },
                        enabled = state.selectedDateMillis != null,
                        colors = accentTextButtonColors(),
                        modifier = Modifier.testTag("resurface-date-next"),
                    ) { Text(stringResource(R.string.resurface_next)) }
                },
                dismissButton = {
                    TextButton(onClick = { step = Step.Presets }, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_cancel)) }
                },
                colors = DatePickerDefaults.colors(containerColor = c.surfaceElevated),
            ) {
                DatePicker(
                    state = state,
                    title = { Text(stringResource(R.string.resurface_pick_date), modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
                    colors = DatePickerDefaults.colors(
                        containerColor = c.surfaceElevated,
                        selectedDayContainerColor = c.accent,
                        selectedDayContentColor = c.onAccent,
                        todayDateBorderColor = c.accent,
                        todayContentColor = c.accentContent,
                        selectedYearContainerColor = c.accent,
                        selectedYearContentColor = c.onAccent,
                    ),
                )
            }
        }

        Step.Time -> {
            val state = rememberTimePickerState(initialHour = ResurfaceTime.MORNING.hour, initialMinute = 0, is24Hour = DateFormat.is24HourFormat(context))
            AlertDialog(
                onDismissRequest = onDismiss,
                modifier = dialogModifier,
                containerColor = c.surfaceElevated,
                properties = DialogProperties(usePlatformDefaultWidth = false),
                title = { Text(stringResource(R.string.resurface_pick_time), color = c.textPrimary) },
                text = {
                    Column {
                        TimePicker(
                            state = state,
                            colors = TimePickerDefaults.colors(
                                clockDialSelectedContentColor = c.onAccent,
                                selectorColor = c.accent,
                                periodSelectorSelectedContainerColor = c.accent,
                                periodSelectorSelectedContentColor = c.onAccent,
                                timeSelectorSelectedContainerColor = c.accent,
                                timeSelectorSelectedContentColor = c.onAccent,
                            ),
                        )
                        if (tooEarly) {
                            Text(stringResource(R.string.resurface_past_time), color = c.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("resurface-past"))
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val date = pickedDate?.let(LocalDate::parse) ?: return@TextButton
                            val at = date.atTime(LocalTime.of(state.hour, state.minute))
                            if (at.isAfter(now())) onSchedule(at) else tooEarly = true
                        },
                        colors = accentTextButtonColors(),
                        modifier = Modifier.testTag("resurface-time-done"),
                    ) { Text(stringResource(R.string.resurface_done)) }
                },
                dismissButton = {
                    TextButton(onClick = { step = Step.Date }, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_cancel)) }
                },
            )
        }
    }
}

@Composable
private fun OptionRow(label: String, detail: String?, tag: String, onClick: () -> Unit) {
    val c = DropTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(tag),
    ) {
        Text(label, color = c.textPrimary, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

/** "Resurfaces Sat 6 Dec, 09:00" under a note's title; tapping it changes or removes the time. */
@Composable
fun ResurfaceChip(at: LocalDateTime, onClick: () -> Unit) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val label = stringResource(R.string.resurface_set, formatResurfaceTime(context, at))
    val change = stringResource(R.string.resurface_change)
    Surface(
        onClick = onClick,
        modifier = Modifier.semantics { onClick(label = change, action = null) }.testTag("resurface-chip"),
        shape = RoundedCornerShape(8.dp),
        color = c.accentSubtle,
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(ActionIcons.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.accentContent)
            Spacer(Modifier.width(6.dp))
            Text(label, color = c.textPrimary, style = MaterialTheme.typography.labelLarge)
        }
    }
}
