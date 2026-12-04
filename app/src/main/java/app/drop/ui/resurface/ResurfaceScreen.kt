package app.drop.ui.resurface

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.drop.DropApplication
import app.drop.R
import app.drop.data.Note
import app.drop.data.ReminderDao
import app.drop.data.ReminderWithNote
import app.drop.echo.EchoIndex
import app.drop.resurface.ResurfaceNotifier
import app.drop.resurface.ResurfaceTime
import app.drop.resurface.Resurfacer
import app.drop.ui.echo.EchoCard
import app.drop.ui.echo.EchoSuggestionRow
import app.drop.ui.echo.cards
import app.drop.ui.icons.ActionIcons
import app.drop.ui.notes.cardTitle
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

const val RESURFACE_TAG = "resurface"

/** Notes waiting to come back, notes that came back, and older notes worth another look. */
@OptIn(ExperimentalCoroutinesApi::class)
class ResurfaceViewModel(
    reminders: ReminderDao,
    private val resurfacer: Resurfacer,
    private val notifier: ResurfaceNotifier,
    echoIndex: Flow<EchoIndex?> = flowOf(null),
    echoSuppressed: Flow<Map<Long, Long>> = flowOf(emptyMap()),
    private val onEchoDismissed: (Long) -> Unit = {},
    private val onEchoOpened: (Long) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    val revisit: StateFlow<List<EchoCard>> = combine(echoIndex, echoSuppressed) { index, held -> index to held }
        .mapLatest { (index, held) ->
            if (index == null) {
                emptyList()
            } else {
                withContext(Dispatchers.Default) {
                    val now = clock()
                    index.cards(index.rediscover(now, REVISIT_AFTER_MS, REVISIT_LIMIT, held.filterValues { it > now }.keys))
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Null until the first read, so the empty message does not flash. */
    val items: StateFlow<List<ReminderWithNote>?> = reminders.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var notificationsOn by mutableStateOf(notifier.canNotify())
        private set

    fun refreshNotificationState() {
        notificationsOn = notifier.canNotify()
    }

    fun reschedule(noteId: Long, at: LocalDateTime) {
        viewModelScope.launch { resurfacer.schedule(noteId, at) }
    }

    /** The note has come back and been seen, or is no longer wanted back. */
    fun done(noteId: Long) {
        viewModelScope.launch { resurfacer.cancel(noteId) }
    }

    fun dismissRevisit(noteId: Long) = onEchoDismissed(noteId)

    fun openedRevisit(noteId: Long) = onEchoOpened(noteId)

    companion object {
        /** Notes untouched for 30 days can be suggested again here. */
        const val REVISIT_AFTER_MS = 30L * 24 * 60 * 60 * 1000
        const val REVISIT_LIMIT = 5

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as DropApplication
                ResurfaceViewModel(
                    app.database.reminderDao(), app.resurfacer, app.resurfaceNotifier,
                    echoIndex = app.echo.index,
                    echoSuppressed = app.echoMemory.suppressedUntil,
                    onEchoDismissed = app.echoMemory::dismiss,
                    onEchoOpened = app.echoMemory::opened,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResurfaceScreen(onBack: () -> Unit, onOpenNote: (Long) -> Unit, vm: ResurfaceViewModel = viewModel(factory = ResurfaceViewModel.Factory)) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val list by vm.items.collectAsStateWithLifecycle()
    val revisit by vm.revisit.collectAsStateWithLifecycle()
    var changing by rememberSaveable { mutableStateOf<Long?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshNotificationState() }

    Scaffold(
        modifier = Modifier.testTag(RESURFACE_TAG),
        containerColor = c.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.textPrimary),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back), tint = c.textPrimary) }
                },
                title = { Text(stringResource(R.string.resurface_title)) },
            )
        },
    ) { padding ->
        val all = list ?: return@Scaffold
        val (due, upcoming) = all.partition { it.firedAt != null }
        LazyColumn(
            Modifier.fillMaxSize().testTag("resurface-list"),
            contentPadding = PaddingValues(start = 16.dp, top = padding.calculateTopPadding() + 4.dp, end = 16.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!vm.notificationsOn) {
                item("notifications") {
                    Surface(
                        Modifier.fillMaxWidth().testTag("resurface-notifications-off"),
                        shape = RoundedCornerShape(12.dp),
                        color = c.surface,
                        border = BorderStroke(1.dp, c.border),
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(stringResource(R.string.resurface_notifications_off), color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
                            TextButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                },
                                colors = accentTextButtonColors(),
                            ) { Text(stringResource(R.string.resurface_notifications_settings)) }
                        }
                    }
                }
            }
            if (all.isEmpty() && revisit.isEmpty()) {
                item("empty") {
                    Column(Modifier.fillMaxWidth().padding(top = 48.dp, start = 24.dp, end = 24.dp).testTag("resurface-empty"), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.resurface_empty_title), color = c.textPrimary, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.resurface_empty_body), color = c.textSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (due.isNotEmpty()) {
                item("due-header") { Header(stringResource(R.string.resurface_section_due)) }
                items(due, key = { "due-${it.noteId}" }) { r ->
                    ReminderCard(
                        r,
                        primary = stringResource(R.string.resurface_open) to {
                            vm.done(r.noteId)
                            onOpenNote(r.noteId)
                        },
                        secondary = stringResource(R.string.resurface_dismiss) to { vm.done(r.noteId) },
                    )
                }
            }
            if (upcoming.isNotEmpty()) {
                item("upcoming-header") { Header(stringResource(R.string.resurface_section_upcoming)) }
                items(upcoming, key = { "upcoming-${it.noteId}" }) { r ->
                    ReminderCard(
                        r,
                        primary = stringResource(R.string.resurface_open) to { onOpenNote(r.noteId) },
                        secondary = stringResource(R.string.resurface_change) to { changing = r.noteId },
                    )
                }
            }
            if (revisit.isNotEmpty()) {
                item("revisit-header") {
                    Column {
                        Header(stringResource(R.string.echo_revisit_title))
                        Text(
                            stringResource(R.string.echo_revisit_body),
                            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                            color = c.textSecondary,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                items(revisit, key = { "revisit-${it.noteId}" }) { card ->
                    EchoSuggestionRow(
                        card,
                        onOpen = {
                            vm.openedRevisit(card.noteId)
                            onOpenNote(card.noteId)
                        },
                        onDismiss = { vm.dismissRevisit(card.noteId) },
                    )
                }
            }
        }
    }

    changing?.let { noteId ->
        ResurfaceDialog(
            now = { LocalDateTime.now() },
            onSchedule = { at ->
                changing = null
                vm.reschedule(noteId, at)
            },
            onRemove = {
                changing = null
                vm.done(noteId)
            },
            onDismiss = { changing = null },
        )
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp).semantics { heading() },
        color = DropTheme.colors.textSecondary,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
private fun ReminderCard(reminder: ReminderWithNote, primary: Pair<String, () -> Unit>, secondary: Pair<String, () -> Unit>) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val title = remember(reminder) {
        cardTitle(Note(title = reminder.title, body = reminder.body, createdAt = 0, updatedAt = 0, format = reminder.format))
    }.ifBlank { stringResource(R.string.note_empty) }
    val time = ResurfaceTime.parse(reminder.localTime)?.let { formatResurfaceTime(context, it) }.orEmpty()
    Surface(
        Modifier.fillMaxWidth().testTag("reminder-${reminder.noteId}"),
        shape = RoundedCornerShape(16.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp)) {
            Text(title, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(time, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = secondary.second, modifier = Modifier.heightIn(min = 48.dp), colors = accentTextButtonColors()) { Text(secondary.first) }
                TextButton(onClick = primary.second, modifier = Modifier.heightIn(min = 48.dp), colors = accentTextButtonColors()) { Text(primary.first) }
            }
        }
    }
}

/** "2 notes resurfaced · View", shown on Home and in the Library while resurfaced notes wait. */
@Composable
fun DueBanner(count: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = DropTheme.colors
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth().testTag("due-banner"),
        shape = RoundedCornerShape(12.dp),
        color = c.accentSubtle,
        border = BorderStroke(1.dp, c.border),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(ActionIcons.Schedule, contentDescription = null, modifier = Modifier.size(18.dp), tint = c.textPrimary)
            Spacer(Modifier.width(10.dp))
            Text(pluralStringResource(R.plurals.resurface_due_banner, count, count), modifier = Modifier.weight(1f), color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.resurface_view), modifier = Modifier.padding(horizontal = 12.dp), color = c.accentContent, style = MaterialTheme.typography.labelLarge)
        }
    }
}
