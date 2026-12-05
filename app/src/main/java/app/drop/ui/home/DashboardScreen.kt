package app.drop.ui.home

import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.drop.DropApplication
import app.drop.R
import app.drop.data.Links
import app.drop.data.Note
import app.drop.data.ProjectSummary
import app.drop.data.TaskWithTime
import app.drop.experience.Capture as CaptureKind
import app.drop.experience.DashboardSection
import app.drop.experience.Tip
import app.drop.experience.captureOrder
import app.drop.experience.dashboardSections
import app.drop.experience.nextTip
import app.drop.palette.CommandId
import app.drop.resurface.ResurfaceTime
import app.drop.review.WeeklyReview
import app.drop.richtext.DropMarkdown
import app.drop.ui.echo.EchoCard
import app.drop.ui.echo.EchoSuggestionRow
import app.drop.ui.icons.ActionIcons
import app.drop.ui.icons.FormatIcons
import app.drop.ui.notes.HomeTopBar
import app.drop.ui.notes.NoteCard
import app.drop.ui.notes.cardTitle
import app.drop.ui.notes.rememberTimestampFormatter
import app.drop.ui.palette.CommandPalette
import app.drop.ui.resurface.DueBanner
import app.drop.ui.resurface.formatResurfaceTime
import app.drop.ui.theme.DropLogoTile
import app.drop.ui.theme.DropSnackbarHost
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the Dashboard can open. */
data class DashboardActions(
    val openNote: (Long) -> Unit,
    val newItem: (task: Boolean) -> Unit,
    val search: () -> Unit,
    val openTasks: () -> Unit,
    val openLibrary: () -> Unit,
    val openTrash: () -> Unit,
    val openSettings: () -> Unit,
    val openProject: (Long) -> Unit = {},
    /** Opens the project list; with true, straight into creating the first project. */
    val openProjects: (create: Boolean) -> Unit = {},
    /** Runs a command from the palette or the spaces menu. */
    val command: (CommandId) -> Unit = {},
    val spaces: Set<CommandId> = emptySet(),
    val commands: Set<CommandId> = emptySet(),
    val openResurface: () -> Unit = {},
    val openDaily: () -> Unit = {},
    /** Saves a link as a new note and returns its id. */
    val saveLink: suspend (String) -> Long = { -1L },
)

@Composable
fun DashboardScreen(actions: DashboardActions, vm: DashboardViewModel = viewModel(factory = DashboardViewModel.Factory)) {
    val c = DropTheme.colors
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val noLinkMessage = stringResource(R.string.dashboard_no_link)
    val formatter = rememberTimestampFormatter()
    val echo by vm.echo.collectAsStateWithLifecycle()
    val personalization by (context.applicationContext as DropApplication).settings.personalization.collectAsStateWithLifecycle()
    val echoHidden = stringResource(R.string.echo_dismissed)
    val settings = (context.applicationContext as DropApplication).settings
    val dismissedHints by settings.dismissedHints.collectAsStateWithLifecycle()
    val reviewDay by settings.reviewDay.collectAsStateWithLifecycle()
    val lastReview by settings.lastReviewAt.collectAsStateWithLifecycle()
    val reviewDue = remember(reviewDay, lastReview, state?.now) {
        WeeklyReview.isDue(lastReview, System.currentTimeMillis(), reviewDay, ZoneId.systemDefault())
    }

    fun complete(id: Long) {
        vm.setCompleted(id, true)
        scope.launch {
            val result = snackbar.showSnackbar(
                context.getString(R.string.dashboard_task_done_where),
                actionLabel = context.getString(R.string.home_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) vm.setCompleted(id, false)
        }
    }

    var paletteOpen by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.testTag("dashboard").onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && e.isCtrlPressed && e.key == Key.K) {
                paletteOpen = true
                true
            } else {
                false
            }
        },
        containerColor = c.background,
        snackbarHost = { DropSnackbarHost(snackbar) },
        topBar = {
            HomeTopBar(
                onSearch = actions.search,
                onCommands = { paletteOpen = true },
                onOpenSpace = actions.command,
                spaces = actions.spaces,
                onOpenTrash = actions.openTrash,
                onOpenSettings = actions.openSettings,
                showSearch = false,
            )
        },
    ) { padding ->
        val s = state ?: return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("dashboard-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Surface(
                    onClick = actions.search,
                    shape = RoundedCornerShape(16.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("dashboard-search"),
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp), tint = c.textSecondary)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.dashboard_search), color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // In the order personalisation chose; captures not rebuilt yet are left out.
                    for (capture in captureOrder(personalization)) {
                        when (capture) {
                            CaptureKind.Note -> item { Capture(Icons.Default.Add, R.string.dashboard_capture_note, "capture-note") { actions.newItem(false) } }
                            CaptureKind.Task -> item { Capture(FormatIcons.Checklist, R.string.dashboard_capture_task, "capture-task") { actions.newItem(true) } }
                            CaptureKind.Scan -> if (CommandId.PaperCapture in actions.commands) {
                                item { Capture(ActionIcons.Document, R.string.dashboard_capture_scan, "capture-scan") { actions.command(CommandId.PaperCapture) } }
                            }
                            CaptureKind.Voice -> if (CommandId.VoiceDump in actions.commands) {
                                item { Capture(ActionIcons.Mic, R.string.dashboard_capture_voice, "capture-voice") { actions.command(CommandId.VoiceDump) } }
                            }
                            CaptureKind.Link -> item {
                                Capture(ActionIcons.Link, R.string.dashboard_capture_link, "capture-link") {
                                    // The link on the clipboard becomes a note; without one, an empty note to paste into.
                                    val url = clipboardText(context)?.let { Links.find(it) }
                                    if (url != null) {
                                        scope.launch {
                                            val id = actions.saveLink(url)
                                            withContext(Dispatchers.Main) { actions.openNote(id) }
                                        }
                                    } else {
                                        actions.newItem(false)
                                        Toast.makeText(context, noLinkMessage, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // One tip at a time, chosen by the answers; never while the library is still empty.
            val tip = if (s.isFirstUse) null else nextTip(personalization, dismissedHints)
            if (tip != null) {
                item(key = "tip-${tip.id}") { TipCard(tip) { settings.dismissHint(tip.id) } }
            }
            if (s.dueReminders > 0) {
                item(key = "due") { DueBanner(s.dueReminders, actions.openResurface) }
            }
            if (s.isFirstUse) {
                item {
                    Section(stringResource(R.string.dashboard_first_action)) {
                        Text(stringResource(R.string.dashboard_first_more), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                return@LazyColumn
            }
            item { TasksSection(s, actions, onComplete = ::complete, onReopen = { vm.setCompleted(it, false) }) }
            if (reviewDue && CommandId.Review in actions.commands) {
                item(key = "review") {
                    Section(stringResource(R.string.review_title), subtitle = stringResource(R.string.review_card_body)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { actions.command(CommandId.Review) },
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                                modifier = Modifier.testTag("review-start"),
                            ) { Text(stringResource(R.string.review_start)) }
                            TextButton(
                                onClick = { settings.recordReview(System.currentTimeMillis()) },
                                colors = accentTextButtonColors(),
                                modifier = Modifier.testTag("review-skip"),
                            ) { Text(stringResource(R.string.review_skip)) }
                        }
                    }
                }
            }
            for (section in dashboardSections(personalization)) {
                when (section) {
                    DashboardSection.Daily -> item(key = "daily") { DailySection(s.daily, actions.openDaily) }
                    DashboardSection.Recent -> item(key = "recent") {
                Section(stringResource(R.string.dashboard_recent), action = stringResource(R.string.dashboard_view_all) to actions.openLibrary) {
                    if (s.recent.isEmpty()) Text(stringResource(R.string.dashboard_recent_empty), color = c.textSecondary)
                    s.recent.forEach { note ->
                        NoteCard(note, meta = formatter.format(note.updatedAt), onClick = { actions.openNote(note.id) })
                    }
                }
            }
                    DashboardSection.Projects -> item(key = "projects") { ProjectsSection(s.projects, s.shownProjects, actions) }
                    DashboardSection.Echo -> if (echo.isNotEmpty()) {
                        item(key = "echo") {
                            EchoSection(
                                echo,
                                onOpen = { id ->
                                    vm.openedEcho(id)
                                    actions.openNote(id)
                                },
                                onDismiss = { id ->
                                    vm.dismissEcho(id)
                                    scope.launch { snackbar.showSnackbar(echoHidden) }
                                },
                            )
                        }
                    }
                }
            }
            val next = s.nextReminder
            if (s.dueReminders == 0 && next != null) {
                item(key = "next") {
                    Section(stringResource(R.string.dashboard_next_resurface), action = stringResource(R.string.resurface_view) to actions.openResurface, actionTag = "next-resurface-view") {
                        val title = next.title.ifBlank { DropMarkdown.previewOf(next.body, next.format).lineSequence().firstOrNull().orEmpty() }
                        Text(title.ifBlank { stringResource(R.string.note_empty) }, color = c.textPrimary, modifier = Modifier.clickable { actions.openNote(next.noteId) })
                        val at = ResurfaceTime.parse(next.localTime)
                        Text(at?.let { formatResurfaceTime(context, it) }.orEmpty(), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    if (paletteOpen) CommandPalette(onRun = actions.command, onDismiss = { paletteOpen = false }, available = actions.commands)
}

@Composable
private fun Capture(icon: ImageVector, label: Int, tag: String, onClick: () -> Unit) {
    val c = DropTheme.colors
    AssistChip(
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        colors = AssistChipDefaults.assistChipColors(containerColor = c.surface, labelColor = c.textPrimary, leadingIconContentColor = c.accentContent),
        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = c.border),
        modifier = Modifier.testTag(tag),
    )
}

@Composable
private fun Section(
    title: String,
    action: Pair<String, () -> Unit>? = null,
    highlighted: Boolean = false,
    subtitle: String? = null,
    trailing: String? = null,
    actionTag: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = DropTheme.colors
    @Composable
    fun Body(modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = c.textPrimary,
            )
            trailing?.let {
                Spacer(Modifier.width(8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.testTag("task-summary"))
            }
            Spacer(Modifier.weight(1f))
            action?.let { (label, onClick) ->
                TextButton(
                    onClick = onClick,
                    colors = accentTextButtonColors(),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = actionTag?.let { Modifier.testTag(it) } ?: Modifier,
                ) { Text(label) }
            }
        }
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
        content()
    }
    // Only ECHO's suggestions sit in a tinted box; everything else reads as one calm page.
    if (highlighted) {
        Surface(shape = RoundedCornerShape(16.dp), color = c.accentSubtle, modifier = Modifier.fillMaxWidth()) {
            Body(Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
    } else {
        Body(Modifier.fillMaxWidth())
    }
}

@Composable
private fun ProjectsSection(all: List<ProjectSummary>, shown: List<ProjectSummary>, actions: DashboardActions) {
    val c = DropTheme.colors
    Section(
        stringResource(R.string.projects_title),
        action = stringResource(if (all.isEmpty()) R.string.projects_new else R.string.dashboard_all) to { actions.openProjects(all.isEmpty()) },
    ) {
        if (all.isEmpty()) Text(stringResource(R.string.projects_empty_body), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium)
        shown.forEach { p ->
            Surface(
                onClick = { actions.openProject(p.id) },
                modifier = Modifier.fillMaxWidth().testTag("dashboard-project-${p.id}"),
                shape = RoundedCornerShape(12.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.border),
            ) {
                Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ActionIcons.Spaces, contentDescription = null, modifier = Modifier.size(18.dp), tint = c.textSecondary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        if (p.description.isNotBlank()) {
                            Text(p.description, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Text(pluralStringResource(R.plurals.projects_items, p.itemCount, p.itemCount), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** ECHO's rediscoveries: older notes that fit what was written lately. */
@Composable
private fun EchoSection(cards: List<EchoCard>, onOpen: (Long) -> Unit, onDismiss: (Long) -> Unit) {
    Section(stringResource(R.string.echo_title), highlighted = true, subtitle = stringResource(R.string.echo_subtitle)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cards.forEach { card -> EchoSuggestionRow(card, onOpen = { onOpen(card.noteId) }, onDismiss = { onDismiss(card.noteId) }) }
        }
    }
}

/** Open tasks by day: due, today, tomorrow, later and undated, and what was completed today. */
@Composable
internal fun TasksSection(s: DashboardState, actions: DashboardActions, onComplete: (Long) -> Unit, onReopen: (Long) -> Unit) {
    val c = DropTheme.colors
    var showDone by rememberSaveable { mutableStateOf(false) }
    Section(stringResource(R.string.dashboard_tasks), action = stringResource(R.string.dashboard_view_all) to actions.openTasks, trailing = taskSummary(s)) {
        if (s.tasks.isEmpty()) {
            Text(
                stringResource(if (s.daily.completedTasks.isEmpty()) R.string.dashboard_no_tasks else R.string.dashboard_all_done),
                color = c.textSecondary,
            )
        }
        val groups = s.tasks.groupBy { it.whenDue }.toSortedMap()
        // Undated tasks alone need no heading.
        val grouped = groups.size > 1 || groups.keys.any { it != TaskWhen.None }
        groups.forEach { (whenDue, tasks) ->
            if (grouped) GroupLabel(groupTitle(whenDue))
            tasks.forEach { TaskRow(it, onOpen = actions.openNote, onComplete = onComplete) }
        }
        if (s.tasks.any { it.whenDue != TaskWhen.None }) {
            Text(
                stringResource(R.string.dashboard_times_note),
                color = c.textSecondary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(vertical = 6.dp).testTag("tasks-times-note"),
            )
        }
        val done = s.daily.completedTasks
        if (done.isNotEmpty()) {
            TextButton(
                onClick = { showDone = !showDone },
                colors = accentTextButtonColors(),
                contentPadding = PaddingValues(horizontal = 0.dp),
                modifier = Modifier.testTag("completed-today"),
            ) {
                Text(pluralStringResource(R.plurals.dashboard_completed_today, done.size, done.size))
            }
            if (showDone) done.forEach { CompletedRow(it, onOpen = actions.openNote, onReopen = onReopen) }
        }
    }
}

@Composable
private fun taskSummary(s: DashboardState): String {
    val k = s.counts
    val parts = buildList {
        add(pluralStringResource(R.plurals.dashboard_count_open, k.open, k.open))
        if (k.due > 0) add(pluralStringResource(R.plurals.dashboard_count_due, k.due, k.due))
        if (k.today > 0) add(pluralStringResource(R.plurals.dashboard_count_today, k.today, k.today))
        if (k.tomorrow > 0) add(pluralStringResource(R.plurals.dashboard_count_tomorrow, k.tomorrow, k.tomorrow))
        if (k.upcoming > 0) add(pluralStringResource(R.plurals.dashboard_count_upcoming, k.upcoming, k.upcoming))
    }
    return parts.joinToString(" · ")
}

@Composable
private fun groupTitle(whenDue: TaskWhen): String = stringResource(
    when (whenDue) {
        TaskWhen.Due -> R.string.dashboard_group_due
        TaskWhen.Today -> R.string.dashboard_group_today
        TaskWhen.Tomorrow -> R.string.dashboard_group_tomorrow
        TaskWhen.Upcoming -> R.string.dashboard_group_later
        TaskWhen.None -> R.string.dashboard_group_no_date
    },
)

@Composable
private fun GroupLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = DropTheme.colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
}

private fun taskTitle(task: TaskWithTime): String =
    task.title.ifBlank { DropMarkdown.previewOf(task.body, task.format).lineSequence().firstOrNull().orEmpty() }.trim()

@Composable
private fun TaskRow(task: DashboardTask, onOpen: (Long) -> Unit, onComplete: (Long) -> Unit) {
    val c = DropTheme.colors
    val title = taskTitle(task.task).ifEmpty { stringResource(R.string.note_empty) }
    val label = stringResource(R.string.task_done_toggle, title)
    Row(Modifier.fillMaxWidth().clickable { onOpen(task.task.id) }.testTag("task-${task.task.id}"), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = false,
            onCheckedChange = { if (it) onComplete(task.task.id) },
            colors = CheckboxDefaults.colors(uncheckedColor = c.textSecondary, checkedColor = c.accent, checkmarkColor = c.onAccent),
            modifier = Modifier.offset(x = (-12).dp).semantics { contentDescription = label },
        )
        Column(Modifier.weight(1f).offset(x = (-8).dp)) {
            Text(title, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val context = LocalContext.current
            val whenText = when (task.whenDue) {
                TaskWhen.Due -> stringResource(R.string.dashboard_when_due)
                TaskWhen.None -> null
                else -> task.time?.let { formatResurfaceTime(context, it) }
            }
            if (whenText != null) {
                Text(whenText, style = MaterialTheme.typography.bodySmall, color = if (task.whenDue == TaskWhen.Due) c.warning else c.textSecondary)
            }
        }
    }
}

@Composable
private fun CompletedRow(note: Note, onOpen: (Long) -> Unit, onReopen: (Long) -> Unit) {
    val c = DropTheme.colors
    val title = cardTitle(note).ifEmpty { stringResource(R.string.note_empty) }
    val label = stringResource(R.string.task_reopen_toggle, title)
    Row(Modifier.fillMaxWidth().clickable { onOpen(note.id) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = true,
            onCheckedChange = { if (!it) onReopen(note.id) },
            colors = CheckboxDefaults.colors(checkedColor = c.accent, checkmarkColor = c.onAccent),
            modifier = Modifier.offset(x = (-12).dp).semantics { contentDescription = label },
        )
        Text(title, color = c.textSecondary, textDecoration = TextDecoration.LineThrough, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(x = (-8).dp))
    }
}

@Composable
private fun DailySection(day: DailySummary, onOpen: () -> Unit) {
    val c = DropTheme.colors
    val date = remember(day.date) {
        runCatching {
            LocalDate.parse(day.date).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), Locale.getDefault()))
        }.getOrNull()
    }
    Section(stringResource(R.string.daily_title), action = stringResource(R.string.link_open) to onOpen, subtitle = date, actionTag = "daily-open") {
        if (day.isEmpty) {
            Text(stringResource(R.string.dashboard_daily_empty), color = c.textSecondary)
        } else {
            day.entry?.takeIf { it.isNotBlank() }?.let { Text(it, color = c.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            Text(
                listOf(
                    pluralStringResource(R.plurals.dashboard_daily_created, day.created, day.created),
                    pluralStringResource(R.plurals.dashboard_daily_completed, day.completed, day.completed),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
            )
        }
    }
}

@Composable
private fun TipCard(tip: Tip, onDismiss: () -> Unit) {
    val c = DropTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("tip-${tip.id}"),
        shape = RoundedCornerShape(16.dp),
        color = c.accentSubtle,
        border = BorderStroke(1.dp, c.border),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp)) {
            Text(stringResource(R.string.tip_label), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
            Text(stringResource(tip.text), modifier = Modifier.padding(end = 12.dp), color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("tip-dismiss"), colors = accentTextButtonColors()) {
                    Text(stringResource(R.string.tip_dismiss))
                }
            }
        }
    }
}

private fun clipboardText(context: Context): String? = runCatching {
    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }
    clip?.getItemAt(0)?.coerceToText(context)?.toString()
}.getOrNull()
