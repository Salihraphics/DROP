package app.drop.ui.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.drop.DropApplication
import app.drop.R
import app.drop.data.Note
import app.drop.richtext.DropMarkdown
import app.drop.review.ReviewSnapshot
import app.drop.ui.notes.BulkProjectDialog
import app.drop.ui.notes.rememberTimestampFormatter
import app.drop.ui.theme.DropSnackbarHost
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.destructiveTextButtonColors
import kotlinx.coroutines.launch

const val REVIEW_TAG = "review"

/** The weekly review: old open tasks and the week's notes that aren't in a project yet, one decision each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(onBack: () -> Unit, onOpenNote: (Long) -> Unit) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val app = context.applicationContext as DropApplication
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val formatter = rememberTimestampFormatter()
    var snapshot by remember { mutableStateOf<ReviewSnapshot?>(null) }
    // Decided this session: hidden from the lists (a note can be in both lists only once anyway).
    val handled = remember { mutableStateListOf<Long>() }
    var projectFor by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) { snapshot = app.review.load() }

    fun finish() {
        app.settings.recordReview(System.currentTimeMillis())
        onBack()
    }

    fun complete(note: Note) {
        handled += note.id
        scope.launch {
            app.database.noteDao().completeIfOpen(note.id, System.currentTimeMillis())
            val r = snackbar.showSnackbar(context.getString(R.string.review_completed), context.getString(R.string.home_undo), duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) {
                app.database.noteDao().setCompletedAt(note.id, null)
                handled -= note.id
            }
        }
    }

    fun trash(note: Note) {
        handled += note.id
        scope.launch {
            val at = System.currentTimeMillis()
            app.bulk.trash(listOf(note.id), at)
            val r = snackbar.showSnackbar(context.getString(R.string.home_moved_to_trash), context.getString(R.string.home_undo), duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) {
                app.bulk.untrash(listOf(note.id), at)
                handled -= note.id
            }
        }
    }

    Scaffold(
        modifier = Modifier.testTag(REVIEW_TAG),
        containerColor = c.background,
        snackbarHost = { DropSnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.textPrimary),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back), tint = c.textPrimary)
                    }
                },
                title = { Text(stringResource(R.string.review_title)) },
            )
        },
    ) { padding ->
        val s = snapshot ?: return@Scaffold
        val tasks = s.openTasks.filter { it.id !in handled }
        val loose = s.loose.filter { it.id !in handled }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("review-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    stringResource(
                        R.string.review_summary,
                        pluralStringResource(R.plurals.review_notes_written, s.createdThisWeek, s.createdThisWeek),
                        pluralStringResource(R.plurals.review_tasks_done, s.completedThisWeek, s.completedThisWeek),
                    ),
                    color = c.textSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("review-summary"),
                )
            }
            if (tasks.isEmpty() && loose.isEmpty()) {
                item { Text(stringResource(R.string.review_all_clear), color = c.textPrimary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("review-clear")) }
            }
            if (tasks.isNotEmpty()) {
                item { Heading(stringResource(R.string.review_tasks, tasks.size), stringResource(R.string.review_tasks_body)) }
                items(tasks, key = { "t${it.id}" }) { note ->
                    ReviewRow(note, formatter.format(note.createdAt), onOpen = { onOpenNote(note.id) }) {
                        TextButton(onClick = { complete(note) }, colors = accentTextButtonColors(), modifier = Modifier.testTag("review-complete-${note.id}")) { Text(stringResource(R.string.review_complete)) }
                        TextButton(onClick = { projectFor = note.id }, colors = accentTextButtonColors(), modifier = Modifier.testTag("review-project-${note.id}")) { Text(stringResource(R.string.review_to_project)) }
                        TextButton(onClick = { trash(note) }, colors = destructiveTextButtonColors(), modifier = Modifier.testTag("review-trash-${note.id}")) { Text(stringResource(R.string.review_trash)) }
                        TextButton(onClick = { handled += note.id }, colors = accentTextButtonColors(), modifier = Modifier.testTag("review-keep-${note.id}")) { Text(stringResource(R.string.review_keep)) }
                    }
                }
            }
            if (loose.isNotEmpty()) {
                item { Heading(stringResource(R.string.review_loose, loose.size), stringResource(R.string.review_loose_body)) }
                items(loose, key = { "n${it.id}" }) { note ->
                    ReviewRow(note, formatter.format(note.createdAt), onOpen = { onOpenNote(note.id) }) {
                        TextButton(onClick = { projectFor = note.id }, colors = accentTextButtonColors(), modifier = Modifier.testTag("review-project-${note.id}")) { Text(stringResource(R.string.review_to_project)) }
                        TextButton(onClick = { trash(note) }, colors = destructiveTextButtonColors(), modifier = Modifier.testTag("review-trash-${note.id}")) { Text(stringResource(R.string.review_trash)) }
                        TextButton(onClick = { handled += note.id }, colors = accentTextButtonColors(), modifier = Modifier.testTag("review-keep-${note.id}")) { Text(stringResource(R.string.review_keep)) }
                    }
                }
            }
            item {
                Button(
                    onClick = ::finish,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("review-finish"),
                ) { Text(stringResource(R.string.review_finish)) }
            }
        }
    }

    projectFor?.let { id ->
        BulkProjectDialog(
            count = 1,
            allowRemove = false,
            onAdd = { projectId, newName ->
                projectFor = null
                handled += id
                scope.launch {
                    app.bulk.addToProject(listOf(id), projectId, newName)
                    snackbar.showSnackbar(context.getString(R.string.review_added_to_project))
                }
            },
            onRemove = {},
            onDismiss = { projectFor = null },
        )
    }
}

@Composable
private fun Heading(title: String, body: String) {
    val c = DropTheme.colors
    Column(Modifier.padding(top = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Text(body, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewRow(note: Note, meta: String, onOpen: () -> Unit, actions: @Composable () -> Unit) {
    val c = DropTheme.colors
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier.fillMaxWidth().testTag("review-item-${note.id}"),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            val title = note.title.ifBlank { DropMarkdown.previewOf(note.body, note.format).lineSequence().firstOrNull().orEmpty() }
            Text(title.ifBlank { stringResource(R.string.note_empty) }, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(meta, color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
            FlowRow { actions() }
        }
    }
}
