package app.drop.ui.spaces

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.drop.DropApplication
import app.drop.R
import app.drop.data.DailyDao
import app.drop.data.DailyEntry
import app.drop.data.Note
import app.drop.data.NoteDao
import app.drop.data.TaskWithTime
import app.drop.resurface.ResurfaceTime
import app.drop.ui.home.plannedDate
import app.drop.ui.notes.cardTitle
import app.drop.ui.resurface.formatResurfaceTime
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

const val DAILY_TAG = "daily"

/** The start of [date] and of the next day, in this zone's time. */
fun dayBounds(date: LocalDate, zone: ZoneId): Pair<Long, Long> =
    date.atStartOfDay(zone).toInstant().toEpochMilli() to date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

/** What happened on one day, and the tasks planned for it. */
data class DayView(
    val created: List<Note>,
    val lastEdited: List<Note>,
    val completed: List<Note>,
    val planned: List<TaskWithTime>,
) {
    fun isEmpty(): Boolean = created.isEmpty() && lastEdited.isEmpty() && completed.isEmpty() && planned.isEmpty()
}

/**
 * Builds a day as 0.10.0 did. Tasks planned for [date] are listed, and on today also the overdue
 * ones. A planned task is shown only under "Tasks for this day", not again as created or edited.
 */
fun dayView(date: LocalDate, today: LocalDate, created: List<Note>, edited: List<Note>, completed: List<Note>, scheduled: List<TaskWithTime>): DayView {
    val planFor = scheduled.associate { it.id to plannedDate(it) }
    val planned = scheduled.filter { t ->
        val d = planFor[t.id]
        d != null && (d == date || (date == today && d.isBefore(today)))
    }
    val elsewhere = planFor.keys
    return DayView(
        created = created.filterNot { it.id in elsewhere },
        lastEdited = edited.filterNot { it.id in elsewhere },
        completed = completed,
        planned = planned,
    )
}

/** One day at a time: a few words about it, and what was captured, completed and edited. */
@OptIn(ExperimentalCoroutinesApi::class)
class DailyLogViewModel(
    private val handle: SavedStateHandle,
    notes: NoteDao,
    private val daily: DailyDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val saveDelayMs: Long = 600,
    scheduled: Flow<List<TaskWithTime>> = flowOf(emptyList()),
) : ViewModel() {
    val date: StateFlow<String> = handle.getStateFlow(KEY_DATE, today().toString())

    val day: StateFlow<DayView?> = date.flatMapLatest { d ->
        val (start, end) = dayBounds(LocalDate.parse(d), zone())
        combine(notes.observeCreatedBetween(start, end), notes.observeLastEditedBetween(start, end), notes.observeCompletedBetween(start, end), scheduled) { created, edited, completed, plans ->
            dayView(LocalDate.parse(d), today(), created, edited, completed, plans)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var entry by mutableStateOf("")
        private set

    /** The field stays read-only until the day's words are loaded, so nothing typed is lost. */
    var entryLoaded by mutableStateOf(false)
        private set

    private var loadJob: Job? = null
    private var saveJob: Job? = null

    init {
        load()
    }

    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()

    private fun load() {
        loadJob?.cancel()
        entryLoaded = false
        val d = date.value
        loadJob = viewModelScope.launch {
            entry = daily.get(d)?.text.orEmpty()
            entryLoaded = true
        }
    }

    /** Saved shortly after typing stops; an emptied entry is removed. */
    fun onEntryChange(text: String) {
        if (!entryLoaded) return
        entry = text
        val d = date.value
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(saveDelayMs)
            write(d, text)
        }
    }

    private suspend fun write(d: String, text: String) = withContext(NonCancellable) {
        if (text.isBlank()) daily.delete(d) else daily.put(DailyEntry(d, text.trim(), clock()))
    }

    /** Saves typing that is still waiting, when leaving the screen or the day. */
    fun flush() {
        val job = saveJob ?: return
        if (!job.isActive) return
        job.cancel()
        val d = date.value
        val text = entry
        viewModelScope.launch { write(d, text) }
    }

    fun go(to: LocalDate) {
        flush()
        handle[KEY_DATE] = to.toString()
        load()
    }

    fun previous() = go(LocalDate.parse(date.value).minusDays(1))

    fun next() = go(LocalDate.parse(date.value).plusDays(1))

    fun goToToday() = go(today())

    companion object {
        private const val KEY_DATE = "dailyDate"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as DropApplication
                DailyLogViewModel(
                    createSavedStateHandle(), app.database.noteDao(), app.database.dailyDao(),
                    scheduled = app.database.dashboardDao().observeScheduledOpenTasks(),
                )
            }
        }
    }
}

@Composable
fun DailyLogScreen(onBack: () -> Unit, onOpenNote: (Long) -> Unit, vm: DailyLogViewModel = viewModel(factory = DailyLogViewModel.Factory)) {
    val c = DropTheme.colors
    val dateText by vm.date.collectAsStateWithLifecycle()
    val day by vm.day.collectAsStateWithLifecycle()
    val date = LocalDate.parse(dateText)
    val isToday = date == vm.today()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.flush() }
    val label = remember(dateText) {
        date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMMy"), Locale.getDefault()))
    }

    Scaffold(
        modifier = Modifier.testTag(DAILY_TAG),
        containerColor = c.background,
        topBar = {
            SpacesTopBar(
                stringResource(R.string.daily_title),
                onBack = {
                    vm.flush()
                    onBack()
                },
            ) {
                if (!isToday) {
                    TextButton(onClick = vm::goToToday, colors = accentTextButtonColors(), modifier = Modifier.testTag("daily-today")) {
                        Text(stringResource(R.string.daily_today))
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().testTag("daily-list"),
            contentPadding = PaddingValues(start = 16.dp, top = padding.calculateTopPadding(), end = 16.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item("nav") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = vm::previous, modifier = Modifier.testTag("daily-previous")) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.daily_previous), tint = c.textPrimary)
                    }
                    Text(
                        label,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("daily-date"),
                        color = c.textPrimary,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    IconButton(onClick = vm::next, modifier = Modifier.testTag("daily-next")) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.daily_next), tint = c.textPrimary)
                    }
                }
            }
            item("entry") {
                OutlinedTextField(
                    value = vm.entry,
                    onValueChange = vm::onEntryChange,
                    modifier = Modifier.fillMaxWidth().testTag("daily-entry"),
                    enabled = vm.entryLoaded,
                    placeholder = { Text(stringResource(R.string.daily_entry_hint)) },
                    minLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = c.textPrimary,
                        unfocusedTextColor = c.textPrimary,
                        focusedBorderColor = c.accentContent,
                        unfocusedBorderColor = c.border,
                        cursorColor = c.accentContent,
                    ),
                )
            }
            val d = day ?: return@LazyColumn
            if (d.isEmpty()) {
                item("nothing") {
                    Text(
                        stringResource(R.string.daily_nothing),
                        modifier = Modifier.padding(top = 16.dp).testTag("daily-nothing"),
                        color = c.textSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (d.planned.isNotEmpty()) {
                item("h-planned") { SectionHeader(stringResource(R.string.daily_planned)) }
                items(d.planned, key = { "planned-${it.id}" }) { t ->
                    val at = ResurfaceTime.parse(t.localTime.orEmpty())
                    val overdue = at != null && at.toLocalDate().isBefore(vm.today())
                    PlannedRow(t, overdue) { onOpenNote(t.id) }
                }
            }
            section(R.string.daily_created, d.created, time = { it.createdAt }, onOpenNote)
            section(R.string.daily_completed, d.completed, time = { it.completedAt ?: 0L }, onOpenNote)
            section(R.string.daily_edited, d.lastEdited, time = { it.updatedAt }, onOpenNote)
            if (d.lastEdited.isNotEmpty()) {
                item("edits-note") {
                    Text(stringResource(R.string.daily_edits_note), modifier = Modifier.padding(top = 8.dp), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 12.dp, start = 4.dp).semantics { heading() },
        color = DropTheme.colors.textSecondary,
        style = MaterialTheme.typography.labelLarge,
    )
}

private fun LazyListScope.section(title: Int, notes: List<Note>, time: (Note) -> Long, onOpenNote: (Long) -> Unit) {
    if (notes.isEmpty()) return
    item("h-$title") { SectionHeader(stringResource(title)) }
    items(notes, key = { "$title-${it.id}" }) { note -> NoteRow(note, time(note)) { onOpenNote(note.id) } }
}

@Composable
private fun NoteRow(note: Note, at: Long, onClick: () -> Unit) {
    val c = DropTheme.colors
    val context = LocalContext.current
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("daily-note-${note.id}"),
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                cardTitle(note).ifBlank { stringResource(R.string.note_empty) },
                modifier = Modifier.weight(1f),
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.width(8.dp))
            Text(DateFormat.getTimeFormat(context).format(Date(at)), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PlannedRow(task: TaskWithTime, overdue: Boolean, onClick: () -> Unit) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val title = cardTitle(Note(title = task.title, body = task.body, createdAt = 0, updatedAt = 0, format = task.format))
    val at = ResurfaceTime.parse(task.localTime.orEmpty())
    val label = when {
        at == null -> ""
        overdue -> stringResource(R.string.daily_overdue_since, formatResurfaceTime(context, at))
        else -> DateFormat.getTimeFormat(context).format(Date(ResurfaceTime.triggerAt(at, ZoneId.systemDefault())))
    }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("daily-planned-${task.id}"),
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title.ifBlank { stringResource(R.string.note_empty) },
                modifier = Modifier.weight(1f),
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.width(8.dp))
            Text(label, color = if (overdue) c.accentContent else c.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}
