package app.drop.ui.spaces

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drop.DropApplication
import app.drop.R
import app.drop.data.Note
import app.drop.links.LinkState
import app.drop.ui.icons.ActionIcons
import app.drop.ui.notes.cardTitle
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.destructiveTextButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A yes-or-cancel question; [destructive] shows the confirm button in the warning colour. */
@Composable
fun Confirm(title: String, body: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false) {
    val c = DropTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm, colors = if (destructive) destructiveTextButtonColors() else accentTextButtonColors()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_cancel)) } },
        title = { Text(title, color = c.textPrimary) },
        text = { Text(body, color = c.textSecondary) },
        containerColor = c.surfaceElevated,
    )
}

/**
 * Under a note: the [[links]] in it (open, choose between notes with the same title, create the
 * missing note, or restore one from Trash) and the notes that link here. [version] changes when the
 * note was saved, so the links are worked out again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectedNotesSection(noteId: Long, version: Any?, onOpenNote: (Long) -> Unit) {
    val app = LocalContext.current.applicationContext as DropApplication
    val scope = rememberCoroutineScope()
    val outgoing by remember(noteId) { app.database.linkDao().observeOutgoing(noteId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val backlinks by remember(noteId) { app.database.linkDao().observeBacklinks(noteId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    var states by remember { mutableStateOf(emptyList<LinkState>()) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(noteId, version, outgoing, reload) {
        val note = app.database.noteDao().getById(noteId) ?: return@LaunchedEffect
        app.links.sync(note)
        states = app.links.states(note)
    }
    var choosing by remember { mutableStateOf<LinkState.Ambiguous?>(null) }
    var creating by remember { mutableStateOf<LinkState.Missing?>(null) }
    var restoring by remember { mutableStateOf<LinkState.InTrash?>(null) }

    if (states.isNotEmpty()) {
        Spacer(Modifier.padding(top = 16.dp))
        SectionLabel(stringResource(R.string.links_in_note))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("links-in-note")) {
            states.forEach { state ->
                val (text, hint) = when (state) {
                    is LinkState.Linked -> state.title.ifBlank { state.label } to null
                    is LinkState.InTrash -> state.title.ifBlank { state.label } to stringResource(R.string.links_in_trash)
                    is LinkState.Ambiguous -> state.label to stringResource(R.string.links_choose)
                    is LinkState.Missing -> state.label to stringResource(R.string.links_missing)
                }
                LinkChip(text, hint, linked = state is LinkState.Linked) {
                    when (state) {
                        is LinkState.Linked -> onOpenNote(state.targetId)
                        is LinkState.InTrash -> restoring = state
                        is LinkState.Ambiguous -> choosing = state
                        is LinkState.Missing -> creating = state
                    }
                }
            }
        }
    }
    if (backlinks.isNotEmpty()) {
        Spacer(Modifier.padding(top = 16.dp))
        SectionLabel(stringResource(R.string.links_backlinks))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("backlinks")) {
            backlinks.forEach { note -> BacklinkRow(note) { onOpenNote(note.id) } }
        }
    }

    choosing?.let { state ->
        NotePicker(
            title = stringResource(R.string.links_choose_title, state.label),
            notes = state.candidates,
            multiple = false,
            onPick = { ids ->
                choosing = null
                scope.launch {
                    app.links.choose(noteId, state.label, ids.single())
                    reload++
                }
            },
            onDismiss = { choosing = null },
        )
    }
    creating?.let { state ->
        Confirm(
            title = stringResource(R.string.links_create_title, state.label),
            body = stringResource(R.string.links_create_body),
            confirmLabel = stringResource(R.string.links_create),
            onConfirm = {
                creating = null
                scope.launch {
                    val now = System.currentTimeMillis()
                    val id = app.database.noteDao().insert(Note(title = state.label, body = "", createdAt = now, updatedAt = now))
                    app.links.choose(noteId, state.label, id)
                    withContext(Dispatchers.Main) { onOpenNote(id) }
                }
            },
            onDismiss = { creating = null },
        )
    }
    restoring?.let { state ->
        Confirm(
            title = stringResource(R.string.links_restore_title),
            body = stringResource(R.string.links_restore_body, state.title.ifBlank { state.label }),
            confirmLabel = stringResource(R.string.links_restore),
            onConfirm = {
                restoring = null
                scope.launch {
                    app.database.noteDao().setDeletedAt(state.targetId, null)
                    withContext(Dispatchers.Main) { onOpenNote(state.targetId) }
                }
            },
            onDismiss = { restoring = null },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = DropTheme.colors.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
}

/** A [[link]]: linked ones look settled, the rest carry a warning border and say what a tap does. */
@Composable
fun LinkChip(text: String, hint: String?, linked: Boolean, onClick: () -> Unit) {
    val c = DropTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (linked) c.accentSubtle else c.surface,
        border = BorderStroke(1.dp, if (linked) c.border else c.warning),
        modifier = Modifier.heightIn(min = 40.dp).testTag("link-chip"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Icon(ActionIcons.Link, contentDescription = null, tint = if (linked) c.accentContent else c.warning, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hint != null) {
                Spacer(Modifier.width(6.dp))
                Text(hint, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            }
        }
    }
}

@Composable
private fun BacklinkRow(note: Note, onClick: () -> Unit) {
    val c = DropTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("backlink-${note.id}"),
    ) {
        Text(
            cardTitle(note).ifBlank { stringResource(R.string.note_empty) },
            style = MaterialTheme.typography.bodyMedium,
            color = c.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
        )
    }
}
