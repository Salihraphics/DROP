package app.drop.ui.health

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drop.DropApplication
import app.drop.R
import app.drop.data.Note
import app.drop.health.Finding
import app.drop.health.FindingKind
import app.drop.health.HealthChecks
import app.drop.ui.notes.cardTitle
import app.drop.ui.spaces.Confirm
import app.drop.ui.theme.DropSnackbarHost
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.destructiveTextButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val HEALTH_TAG = "health"

private class FindingActions(
    val open: (Long) -> Unit,
    val dismiss: (Finding) -> Unit,
    val undismiss: (Finding) -> Unit,
    val restoreFromTrash: (Finding) -> Unit,
    val trash: (Finding) -> Unit,
    val removeFromProject: (Finding) -> Unit,
)

/** Knowledge Health: problems (things that don't work as expected) and suggestions, each with what can be done. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(onBack: () -> Unit, onOpenNote: (Long) -> Unit) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val app = context.applicationContext as DropApplication
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val inputs by remember { app.health.observeInputs() }.collectAsStateWithLifecycle(initialValue = null)
    val dismissed by app.healthDismissals.dismissed.collectAsStateWithLifecycle()
    var findings by remember { mutableStateOf<List<Finding>?>(null) }
    var showDismissed by rememberSaveable { mutableStateOf(false) }
    var confirmTrash by remember { mutableStateOf<Finding?>(null) }
    var confirmUnlist by remember { mutableStateOf<Finding?>(null) }

    LaunchedEffect(inputs) {
        val i = inputs ?: return@LaunchedEffect
        findings = withContext(Dispatchers.Default) { HealthChecks.run(i, System.currentTimeMillis()) }
    }
    val notesById = remember(inputs) { inputs?.let { (it.notes + it.trashed).associateBy { n -> n.id } }.orEmpty() }

    val actions = FindingActions(
        open = onOpenNote,
        dismiss = { app.healthDismissals.dismiss(it.id) },
        undismiss = { app.healthDismissals.restore(it.id) },
        restoreFromTrash = { f ->
            val target = if (f.kind == FindingKind.LinkToTrash) f.targetId else f.noteIds.firstOrNull()
            if (target != null) {
                scope.launch {
                    app.database.noteDao().setDeletedAt(target, null)
                    snackbar.showSnackbar(context.getString(R.string.health_restored))
                }
            }
        },
        trash = { confirmTrash = it },
        removeFromProject = { confirmUnlist = it },
    )

    Scaffold(
        modifier = Modifier.testTag(HEALTH_TAG),
        containerColor = c.background,
        snackbarHost = { DropSnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.textPrimary),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.note_back), tint = c.textPrimary) }
                },
                title = { Text(stringResource(R.string.health_title)) },
            )
        },
    ) { padding ->
        val all = findings ?: return@Scaffold
        val visible = if (showDismissed) all else all.filter { it.id !in dismissed }
        val hiddenCount = all.count { it.id in dismissed }
        val problems = visible.filter { it.kind.integrity }
        val suggestions = visible.filter { !it.kind.integrity }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("health-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Text(stringResource(R.string.health_explain), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium) }
            item { Heading(stringResource(R.string.health_problems), pluralStringResource(R.plurals.health_problem_count, problems.size, problems.size)) }
            if (problems.isEmpty()) item { Quiet(stringResource(R.string.health_no_problems)) }
            items(problems, key = { it.id }) { f -> FindingCard(f, notesById, f.id in dismissed, actions) }
            item { Heading(stringResource(R.string.health_suggestions), pluralStringResource(R.plurals.health_suggestion_count, suggestions.size, suggestions.size)) }
            if (suggestions.isEmpty()) item { Quiet(stringResource(R.string.health_no_suggestions)) }
            items(suggestions, key = { it.id }) { f -> FindingCard(f, notesById, f.id in dismissed, actions) }
            if (hiddenCount > 0) {
                item {
                    TextButton(onClick = { showDismissed = !showDismissed }, colors = accentTextButtonColors(), modifier = Modifier.testTag("health-show-dismissed")) {
                        Text(pluralStringResource(if (showDismissed) R.plurals.health_hide_dismissed else R.plurals.health_show_dismissed, hiddenCount, hiddenCount))
                    }
                }
            }
        }
    }

    confirmTrash?.let { f ->
        Confirm(
            title = stringResource(R.string.health_trash_title),
            body = stringResource(R.string.health_trash_body),
            confirmLabel = stringResource(R.string.note_move_to_trash),
            destructive = true,
            onConfirm = {
                confirmTrash = null
                val id = f.noteIds.firstOrNull() ?: return@Confirm
                scope.launch {
                    app.database.noteDao().setDeletedAt(id, System.currentTimeMillis())
                    val r = snackbar.showSnackbar(context.getString(R.string.health_moved_to_trash), context.getString(R.string.health_undo), duration = SnackbarDuration.Long)
                    if (r == SnackbarResult.ActionPerformed) app.database.noteDao().setDeletedAt(id, null)
                }
            },
            onDismiss = { confirmTrash = null },
        )
    }
    confirmUnlist?.let { f ->
        Confirm(
            title = stringResource(R.string.health_unlist_title, f.detail),
            body = stringResource(R.string.health_unlist_body),
            confirmLabel = stringResource(R.string.health_unlist),
            destructive = true,
            onConfirm = {
                confirmUnlist = null
                val project = f.targetId ?: return@Confirm
                val note = f.noteIds.firstOrNull() ?: return@Confirm
                scope.launch { app.database.projectDao().removeItem(project, note) }
            },
            onDismiss = { confirmUnlist = null },
        )
    }
}

@Composable
private fun Heading(text: String, count: String) {
    val c = DropTheme.colors
    Column(Modifier.padding(top = 12.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(count, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, color = DropTheme.colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindingCard(f: Finding, notes: Map<Long, Note>, isDismissed: Boolean, actions: FindingActions) {
    val c = DropTheme.colors
    val untitled = stringResource(R.string.history_untitled)
    fun title(id: Long): String = notes[id]?.let { cardTitle(it) }?.ifBlank { null } ?: untitled
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier.fillMaxWidth().testTag("finding-${f.id}"),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(stringResource(kindTitle(f.kind)), style = MaterialTheme.typography.titleSmall, color = if (isDismissed) c.textSecondary else c.textPrimary)
            Text(explain(f, ::title), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp, end = 8.dp))
            FlowRow {
                f.noteIds.forEach { id ->
                    if (notes[id]?.deletedAt == null) {
                        TextButton(onClick = { actions.open(id) }, colors = accentTextButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("finding-open-$id")) {
                            Text(stringResource(R.string.health_open, title(id)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (f.kind == FindingKind.LinkToTrash || f.kind == FindingKind.TrashedInProject || f.kind == FindingKind.TrashedOnCanvas) {
                    TextButton(onClick = { actions.restoreFromTrash(f) }, colors = accentTextButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("finding-restore")) {
                        Text(stringResource(R.string.health_restore_note))
                    }
                }
                if (f.kind == FindingKind.TrashedInProject) {
                    TextButton(onClick = { actions.removeFromProject(f) }, colors = destructiveTextButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("finding-unlist")) {
                        Text(stringResource(R.string.health_unlist))
                    }
                }
                if (f.kind == FindingKind.EmptyNote) {
                    TextButton(onClick = { actions.trash(f) }, colors = destructiveTextButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("finding-trash")) {
                        Text(stringResource(R.string.note_move_to_trash))
                    }
                }
                TextButton(
                    onClick = { if (isDismissed) actions.undismiss(f) else actions.dismiss(f) },
                    colors = accentTextButtonColors(),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("finding-dismiss"),
                ) { Text(stringResource(if (isDismissed) R.string.health_undismiss else R.string.health_dismiss)) }
            }
        }
    }
}

fun kindTitle(k: FindingKind): Int = when (k) {
    FindingKind.BrokenLink -> R.string.health_k_broken
    FindingKind.AmbiguousLink -> R.string.health_k_ambiguous
    FindingKind.LinkToTrash -> R.string.health_k_link_trash
    FindingKind.AliasConflict -> R.string.health_k_alias
    FindingKind.PropertyTypeMismatch -> R.string.health_k_prop_type
    FindingKind.InvalidPropertyValue -> R.string.health_k_prop_value
    FindingKind.TrashedInProject -> R.string.health_k_trash_project
    FindingKind.TrashedOnCanvas -> R.string.health_k_trash_canvas
    FindingKind.CollectionMissingProject -> R.string.health_k_collection
    FindingKind.EmptyNote -> R.string.health_k_empty
    FindingKind.Duplicate -> R.string.health_k_duplicate
    FindingKind.NearDuplicate -> R.string.health_k_near
    FindingKind.Unconnected -> R.string.health_k_alone
    FindingKind.ForgottenDraft -> R.string.health_k_draft
    FindingKind.MissingTitle -> R.string.health_k_title
}

@Composable
private fun explain(f: Finding, title: (Long) -> String): String {
    val first = f.noteIds.firstOrNull()?.let(title).orEmpty()
    return when (f.kind) {
        FindingKind.BrokenLink -> stringResource(R.string.health_e_broken, first, f.detail)
        FindingKind.AmbiguousLink -> pluralStringResource(R.plurals.health_e_ambiguous, f.noteIds.size - 1, first, f.detail, f.noteIds.size - 1)
        FindingKind.LinkToTrash -> stringResource(R.string.health_e_link_trash, first, f.detail)
        FindingKind.AliasConflict -> stringResource(R.string.health_e_alias, f.detail, first, f.noteIds.drop(1).joinToString(", ") { "“${title(it)}”" })
        FindingKind.PropertyTypeMismatch -> pluralStringResource(R.plurals.health_e_prop_type, f.noteIds.size, f.detail, f.count, f.noteIds.size)
        FindingKind.InvalidPropertyValue -> stringResource(R.string.health_e_prop_value, f.detail, first)
        FindingKind.TrashedInProject -> stringResource(R.string.health_e_trash_project, f.detail, first)
        FindingKind.TrashedOnCanvas -> stringResource(R.string.health_e_trash_canvas, f.detail, first)
        FindingKind.CollectionMissingProject -> stringResource(R.string.health_e_collection, f.detail)
        FindingKind.EmptyNote -> stringResource(R.string.health_e_empty)
        FindingKind.Duplicate -> pluralStringResource(R.plurals.health_e_duplicate, f.count, f.count)
        FindingKind.NearDuplicate -> stringResource(R.string.health_e_near, f.count)
        FindingKind.Unconnected -> pluralStringResource(R.plurals.health_e_alone, f.count, f.count)
        FindingKind.ForgottenDraft -> pluralStringResource(R.plurals.health_e_draft, f.count, f.count)
        FindingKind.MissingTitle -> pluralStringResource(R.plurals.health_e_title, f.count, f.count)
    }
}
