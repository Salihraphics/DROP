package app.drop.ui.portability

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.drop.DropApplication
import app.drop.R
import app.drop.data.BackupManager
import app.drop.data.Note
import app.drop.portability.ImportCandidate
import app.drop.portability.MarkdownImport
import app.drop.portability.NoteExport
import app.drop.portability.PdfExport
import app.drop.portability.PortabilityError
import app.drop.ui.notes.cardTitle
import app.drop.ui.paper.fileProviderAuthority
import app.drop.ui.theme.DropSnackbarHost
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.LocalDate

const val PORTABILITY_TAG = "portability"
const val IMPORT_PREVIEW_TAG = "import_preview"
private const val MAX_PICKED = 200

enum class NoteFileType(val extension: String, val mime: String, @StringRes val label: Int) {
    Markdown("md", "text/markdown", R.string.export_markdown),
    Text("txt", "text/plain", R.string.export_text),
    Pdf("pdf", "application/pdf", R.string.export_pdf),
}

/** Writes [note] as [type] to [out]. */
suspend fun writeNote(app: DropApplication, note: Note, type: NoteFileType, out: OutputStream) = withContext(Dispatchers.IO) {
    when (type) {
        NoteFileType.Markdown -> out.write(app.portability.noteMarkdown(note).toByteArray(Charsets.UTF_8))
        NoteFileType.Text -> out.write(NoteExport.text(note).toByteArray(Charsets.UTF_8))
        NoteFileType.Pdf -> PdfExport.write(note, out)
    }
}

/** Writes a file into the app's share folder and offers it to other apps; false when nothing could be written. */
suspend fun shareFile(context: Context, name: String, mime: String, write: suspend (OutputStream) -> Unit): Boolean {
    val file = withContext(NonCancellable + Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, name)
        try {
            file.outputStream().buffered().use { write(it) }
            file.takeIf { it.length() > 0 }
        } catch (e: Exception) {
            null
        } ?: run {
            file.delete()
            null
        }
    } ?: return false
    val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context.packageName), file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }
}

/** The name a picked file goes by, for the import preview. */
fun displayName(context: Context, uri: Uri): String {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()
    return name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "note.md"
}

/**
 * Saves or shares one note. The file pickers belong to the screen, not to the export dialog, and the
 * write runs in the app's scope: closing the dialog or leaving the screen can't stop it halfway.
 */
class NoteExporter internal constructor(private val start: (Note, NoteFileType, Boolean) -> Unit) {
    fun save(note: Note, type: NoteFileType) = start(note, type, false)

    fun share(note: Note, type: NoteFileType) = start(note, type, true)
}

/** [onResult] hears whether a saved file was written, and about shares that failed. */
@Composable
fun rememberNoteExporter(onResult: (Boolean) -> Unit): NoteExporter {
    val context = LocalContext.current
    val app = context.applicationContext as DropApplication
    val result by rememberUpdatedState(onResult)
    val untitled = stringResource(R.string.history_untitled)
    // Which note the open file picker is for; kept if Android recreates the screen meanwhile.
    var pending by rememberSaveable { mutableLongStateOf(-1L) }
    val launchers = NoteFileType.entries.associateWith { type ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(type.mime)) { uri ->
            val id = pending
            pending = -1L
            if (uri == null || id < 0) return@rememberLauncherForActivityResult
            app.appScope.launch(Dispatchers.Main) {
                val note = withContext(Dispatchers.IO) { app.database.noteDao().getById(id) }
                val ok = note != null && app.documents.write(uri) { writeNote(app, note, type, it) }
                result(ok)
            }
        }
    }
    return remember(launchers) {
        NoteExporter { note, type, share ->
            val name = NoteExport.fileName(cardTitle(note), type.extension, HashSet(), untitled)
            if (share) {
                app.appScope.launch(Dispatchers.Main) {
                    if (!shareFile(app, name, type.mime) { writeNote(app, note, type, it) }) result(false)
                }
            } else {
                pending = note.id
                launchers.getValue(type).launch(name)
            }
        }
    }
}

/** Choose a format, then save to a file or share. */
@Composable
fun ExportNoteDialog(note: Note, exporter: NoteExporter, onDismiss: () -> Unit) {
    val c = DropTheme.colors
    var type by rememberSaveable { mutableStateOf(NoteFileType.Markdown) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surfaceElevated,
        modifier = Modifier.testTag("export-note"),
        title = { Text(stringResource(R.string.export_note_title), color = c.textPrimary) },
        text = {
            Column {
                Text(stringResource(R.string.export_note_hint), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Spacer(Modifier.size(8.dp))
                NoteFileType.entries.forEach { t ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = type == t, role = Role.RadioButton, onClick = { type = t })
                            .testTag("export-type-${t.name}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = type == t, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.accentContent))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(t.label), color = c.textPrimary)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    exporter.save(note, type)
                    onDismiss()
                },
                colors = accentTextButtonColors(),
                modifier = Modifier.testTag("export-save"),
            ) { Text(stringResource(R.string.export_save)) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    exporter.share(note, type)
                    onDismiss()
                },
                modifier = Modifier.testTag("export-share"),
            ) { Text(stringResource(R.string.export_share), color = c.textPrimary) }
        },
    )
}

/** Saves a ZIP of [notes] where the person chooses; [message] gets what to say afterwards. */
@Composable
fun rememberArchiveExport(title: () -> String?, notes: suspend () -> List<Note>, message: (String) -> Unit): (String) -> Unit {
    val context = LocalContext.current
    val app = context.applicationContext as DropApplication
    val currentNotes by rememberUpdatedState(notes)
    val currentTitle by rememberUpdatedState(title)
    val say by rememberUpdatedState(message)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val projectTitle = currentTitle()
        app.appScope.launch(Dispatchers.Main) {
            var count = 0
            val ok = app.documents.write(uri) { out ->
                count = app.portability.writeArchive(currentNotes(), out, withAttachments = true, appVersion = app.versionName, includeBackup = false, title = projectTitle)
            }
            say(if (ok) context.resources.getQuantityString(R.plurals.export_archive_done, count, count) else context.getString(R.string.export_failed))
        }
    }
    return remember(launcher) { { name: String -> launcher.launch(name) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortabilityScreen(onBack: () -> Unit, onOpenNote: (Long) -> Unit) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val res = context.resources
    val app = context.applicationContext as DropApplication
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var busy by remember { mutableStateOf(false) }
    var previewing by rememberSaveable { mutableStateOf(false) }
    val candidates = remember { mutableStateListOf<ImportCandidate>() }
    val chosen = remember { mutableStateListOf<Boolean>() }
    if (previewing && candidates.isEmpty()) previewing = false

    /** Runs one job at a time in the app's scope, so leaving the screen can't cut it short. */
    fun run(block: suspend () -> String) {
        if (busy) return
        busy = true
        app.appScope.launch(Dispatchers.Main) {
            val text = try {
                block()
            } finally {
                busy = false
            }
            scope.launch { snackbar.showSnackbar(text) }
        }
    }

    val archive = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            run {
                var count = 0
                val ok = app.documents.write(uri) { out ->
                    count = app.portability.writeArchive(app.database.noteDao().getActive(), out, true, app.versionName, includeBackup = true)
                }
                if (ok) res.getQuantityString(R.plurals.export_archive_done, count, count) else res.getString(R.string.export_failed)
            }
        }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            run {
                val now = System.currentTimeMillis()
                var count = 0
                val ok = app.documents.write(uri) { out -> count = BackupManager(app.database).export(out, now, app.versionName) }
                if (ok) {
                    app.settings.recordBackup(now)
                    res.getQuantityString(R.plurals.backup_exported, count, count)
                } else {
                    res.getString(R.string.export_failed)
                }
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        run {
            try {
                val files = withContext(Dispatchers.IO) {
                    uris.take(MAX_PICKED).flatMap { uri ->
                        val name = displayName(context, uri)
                        context.contentResolver.openInputStream(uri)?.use { MarkdownImport.read(name, it) }.orEmpty()
                    }
                }
                val preview = app.portability.preview(files)
                candidates.clear()
                candidates.addAll(preview)
                chosen.clear()
                chosen.addAll(preview.map { it.status == ImportCandidate.Status.New })
                previewing = preview.isNotEmpty()
                if (preview.isEmpty()) res.getString(R.string.import_nothing) else res.getQuantityString(R.plurals.import_found, preview.size, preview.size)
            } catch (e: PortabilityError) {
                res.getString(
                    when (e) {
                        PortabilityError.TooLarge -> R.string.import_too_large
                        PortabilityError.TooManyFiles -> R.string.import_too_many
                        PortabilityError.NotReadable -> R.string.import_unreadable
                    },
                )
            } catch (e: Exception) {
                res.getString(R.string.import_unreadable)
            }
        }
    }

    BackHandler(enabled = previewing) { previewing = false }

    Scaffold(
        modifier = Modifier.testTag(PORTABILITY_TAG),
        containerColor = c.background,
        snackbarHost = { DropSnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.textPrimary),
                navigationIcon = {
                    IconButton(onClick = { if (previewing) previewing = false else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.note_back), tint = c.textPrimary)
                    }
                },
                title = { Text(stringResource(R.string.portability_title)) },
            )
        },
        bottomBar = {
            if (previewing) {
                val count = chosen.count { it }
                Surface(color = c.background) {
                    Button(
                        onClick = {
                            val picked = candidates.filterIndexed { i, _ -> chosen.getOrElse(i) { false } }
                            run {
                                val added = app.portability.import(picked)
                                // [[links]] in the new notes find their targets, as when a note is saved.
                                added.forEach { runCatching { app.links.sync(it) } }
                                withContext(Dispatchers.Main) { previewing = false }
                                res.getQuantityString(R.plurals.import_done, added.size, added.size)
                            }
                        },
                        enabled = count > 0 && !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).testTag("import-confirm"),
                    ) { Text(pluralStringResource(R.plurals.import_button, count, count)) }
                }
            }
        },
    ) { padding ->
        if (previewing) {
            ImportPreview(candidates, chosen, busy, Modifier.padding(padding))
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section(stringResource(R.string.portability_export))
            Choice(stringResource(R.string.export_archive), stringResource(R.string.export_archive_body), !busy, "export-archive") {
                archive.launch("drop-export-${LocalDate.now()}.zip")
            }
            Choice(stringResource(R.string.export_backup), stringResource(R.string.export_backup_body), !busy, "export-backup") {
                backup.launch("drop-backup-${LocalDate.now()}.json")
            }
            Text(stringResource(R.string.export_single_hint), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.size(8.dp))
            Section(stringResource(R.string.portability_import))
            Choice(stringResource(R.string.import_markdown), stringResource(R.string.import_markdown_body), !busy, "import-markdown") {
                picker.launch(arrayOf("text/markdown", "text/x-markdown", "text/plain", "application/zip", "application/octet-stream"))
            }
            Text(stringResource(R.string.import_backup_hint), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.portability_never), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = c.accentContent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.backup_working), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = DropTheme.colors.textPrimary,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun Choice(title: String, body: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    val c = DropTheme.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) c.textPrimary else c.textSecondary)
            Spacer(Modifier.size(4.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
    }
}

/** The notes found, ticked when they're new; notes DROP already has can't be ticked. */
@Composable
private fun ImportPreview(candidates: List<ImportCandidate>, chosen: MutableList<Boolean>, busy: Boolean, modifier: Modifier) {
    val c = DropTheme.colors
    LazyColumn(modifier.fillMaxSize().testTag(IMPORT_PREVIEW_TAG)) {
        item {
            Text(
                stringResource(R.string.import_preview_hint),
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        itemsIndexed(candidates) { i, cand ->
            val here = cand.status == ImportCandidate.Status.AlreadyHere
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = chosen[i], enabled = !here && !busy, role = Role.Checkbox) { chosen[i] = it }
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("import-item-$i"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = chosen[i],
                    onCheckedChange = null,
                    enabled = !here && !busy,
                    colors = CheckboxDefaults.colors(checkedColor = c.accent, checkmarkColor = c.onAccent),
                    modifier = Modifier.padding(8.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        cand.title.ifBlank { stringResource(R.string.history_untitled) },
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(cand.source, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    when (cand.status) {
                        ImportCandidate.Status.AlreadyHere -> Text(stringResource(R.string.import_already_here), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        ImportCandidate.Status.LooksDuplicate -> Text(stringResource(R.string.import_looks_duplicate), style = MaterialTheme.typography.bodySmall, color = c.accentContent)
                        ImportCandidate.Status.New -> Unit
                    }
                }
            }
        }
    }
}
