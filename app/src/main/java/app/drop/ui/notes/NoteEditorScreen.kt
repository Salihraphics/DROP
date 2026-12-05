package app.drop.ui.notes

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.drop.DropApplication
import app.drop.R
import app.drop.data.Links
import app.drop.data.Note
import app.drop.data.Project
import app.drop.data.ProjectItem
import app.drop.links.WikiLinks
import app.drop.resurface.ResurfaceTime
import app.drop.richtext.Heading
import app.drop.richtext.Outline
import app.drop.richtext.RichDoc
import app.drop.richtext.TextStats
import app.drop.ui.LinkActions
import app.drop.ui.attach.AttachmentList
import app.drop.ui.budget.NoteTotalsPanel
import app.drop.ui.echo.RelatedNotesSection
import app.drop.ui.history.HistoryScreen
import app.drop.ui.icons.ActionIcons
import app.drop.ui.icons.FormatIcons
import app.drop.ui.icons.PinIcons
import app.drop.ui.portability.ExportNoteDialog
import app.drop.ui.portability.rememberNoteExporter
import app.drop.ui.resurface.ResurfaceChip
import app.drop.ui.resurface.ResurfaceDialog
import app.drop.ui.resurface.formatResurfaceTime
import app.drop.ui.richtext.FormattingToolbar
import app.drop.ui.richtext.LinkBar
import app.drop.ui.richtext.LinkDialog
import app.drop.ui.richtext.PrefixMapping
import app.drop.ui.richtext.RichTextField
import app.drop.ui.spaces.ConnectedNotesSection
import app.drop.ui.spaces.NotePicker
import app.drop.ui.spaces.ProjectMembershipDialog
import app.drop.ui.theme.DropSnackbarHost
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.destructiveTextButtonColors
import app.drop.ui.theme.noteTextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/**
 * Edits a note, task or link. Nothing needs saving by hand: the note is saved as the person
 * types, when the app goes to the background and when the screen closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    onClose: (EditorResult) -> Unit,
    onSaveAsTemplate: ((noteId: Long) -> Unit)? = null,
    onOpenNote: (Long) -> Unit = {},
    onOpenAttachment: (Long) -> Unit = {},
    onAddScan: ((noteId: Long) -> Unit)? = null,
    vm: NoteEditorViewModel = viewModel(factory = NoteEditorViewModel.Factory),
) {
    val c = DropTheme.colors
    val result = vm.result
    LaunchedEffect(result) { result?.let(onClose) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.saveInBackground() }
    BackHandler { vm.saveAndClose() }

    var menu by remember { mutableStateOf(false) }
    var linkDialog by rememberSaveable { mutableStateOf(false) }
    var projectsOpen by rememberSaveable { mutableStateOf(false) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var metaOpen by rememberSaveable { mutableStateOf(false) }
    var linkPickerOpen by rememberSaveable { mutableStateOf(false) }
    var resurfaceOpen by rememberSaveable { mutableStateOf(false) }
    var focusMode by rememberSaveable { mutableStateOf(false) }
    var outlineOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = focusMode) { focusMode = false }
    val scroll = rememberScrollState()
    val bodyFocus = remember { FocusRequester() }
    var bodyTop by remember { mutableFloatStateOf(0f) }
    var bodyLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    val restoredMessage = stringResource(R.string.history_restored)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val noApp = stringResource(R.string.link_no_app)
    val formatter = rememberTimestampFormatter()
    val editorApp = LocalContext.current.applicationContext as DropApplication
    var exporting by remember { mutableStateOf<Note?>(null) }
    val exportDone = stringResource(R.string.export_done)
    val exportFailed = stringResource(R.string.export_failed)
    val exporter = rememberNoteExporter { ok -> scope.launch { snackbar.showSnackbar(if (ok) exportDone else exportFailed) } }
    val context = LocalContext.current
    val reminderId = vm.noteId
    val reminder by remember(reminderId) { reminderId?.let { editorApp.database.reminderDao().observe(it) } ?: flowOf(null) }
        .collectAsStateWithLifecycle(initialValue = null)
    val deniedMessage = stringResource(R.string.resurface_notifications_denied)
    val removedMessage = stringResource(R.string.resurface_removed)
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) scope.launch { snackbar.showSnackbar(deniedMessage) }
    }

    Scaffold(
        modifier = Modifier.testTag("editor"),
        containerColor = c.background,
        snackbarHost = { DropSnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.textPrimary),
                navigationIcon = {
                    if (focusMode) {
                        IconButton(onClick = { focusMode = false }, modifier = Modifier.testTag(FOCUS_EXIT_TAG)) {
                            Icon(FormatIcons.FullscreenExit, contentDescription = stringResource(R.string.fw_exit), tint = c.textPrimary)
                        }
                    } else {
                        IconButton(onClick = { vm.saveAndClose() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.note_back), tint = c.textPrimary)
                        }
                    }
                },
                title = {
                    val status = when {
                        vm.saveState == SaveState.Saving -> stringResource(R.string.save_saving)
                        vm.saveState == SaveState.Saved -> stringResource(R.string.save_saved)
                        else -> vm.editedAt?.let { stringResource(R.string.note_edited, formatter.format(it)) }.orEmpty()
                    }
                    Text(status, style = MaterialTheme.typography.labelMedium, color = c.textSecondary, modifier = Modifier.testTag("save-state"))
                },
                actions = {
                    if (focusMode) {
                        IconButton(onClick = { outlineOpen = true }, modifier = Modifier.testTag("focus_outline")) {
                            Icon(FormatIcons.Outline, contentDescription = stringResource(R.string.fw_outline), tint = c.textPrimary)
                        }
                    }
                    IconButton(onClick = { vm.onPinnedChange(!vm.pinned) }, modifier = Modifier.testTag("pin")) {
                        Icon(
                            if (vm.pinned) PinIcons.Filled else PinIcons.Outlined,
                            contentDescription = stringResource(if (vm.pinned) R.string.note_pinned else R.string.note_pin),
                            tint = if (vm.pinned) c.accentContent else c.textSecondary,
                        )
                    }
                    TextButton(onClick = { vm.saveAndClose() }, colors = accentTextButtonColors(), modifier = Modifier.testTag("done")) {
                        Text(stringResource(R.string.note_done))
                    }
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.note_more), tint = c.textPrimary)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.surfaceElevated) {
                        @Composable
                        fun Item(text: String, icon: ImageVector, tag: String, onClick: () -> Unit) = DropdownMenuItem(
                            text = { Text(text, color = c.textPrimary) },
                            leadingIcon = { Icon(icon, contentDescription = null, tint = c.textPrimary) },
                            onClick = {
                                menu = false
                                onClick()
                            },
                            modifier = Modifier.testTag(tag),
                        )
                        val noteId = vm.noteId
                        Item(stringResource(if (vm.isTask) R.string.convert_to_note else R.string.convert_to_task), Icons.Filled.CheckCircle, "convert") {
                            vm.onTaskChange(!vm.isTask)
                        }
                        if (noteId != null) {
                            Item(stringResource(R.string.resurface_action), ActionIcons.Schedule, "note-resurface") { resurfaceOpen = true }
                        }
                        if (onAddScan != null && noteId != null) {
                            Item(stringResource(R.string.attachment_add), ActionIcons.Attach, "add-scan") {
                                scope.launch {
                                    vm.save()
                                    withContext(Dispatchers.Main) { onAddScan(noteId) }
                                }
                            }
                        }
                        if (noteId != null) {
                            Item(stringResource(R.string.projects_action), ActionIcons.Spaces, "note-projects") { projectsOpen = true }
                        }
                        if (noteId != null) {
                            Item(stringResource(R.string.links_action), ActionIcons.Link, "link-to-note") { linkPickerOpen = true }
                        }
                        if (noteId != null) {
                            Item(stringResource(R.string.meta_title), FormatIcons.Label, "note-metadata") { metaOpen = true }
                        }
                        if (noteId != null) {
                            Item(stringResource(R.string.history_title), FormatIcons.History, "note-history") { historyOpen = true }
                        }
                        if (noteId != null) {
                            Item(stringResource(R.string.export_note_menu), FormatIcons.Export, "export-note-menu") {
                                // What is exported is what was saved, typed words included.
                                scope.launch {
                                    vm.save()
                                    exporting = withContext(Dispatchers.IO) { editorApp.database.noteDao().getById(noteId) }
                                }
                            }
                        }
                        if (onSaveAsTemplate != null && noteId != null) {
                            Item(stringResource(R.string.save_as_template), FormatIcons.Template, "save-as-template") {
                                scope.launch {
                                    vm.save()
                                    withContext(Dispatchers.Main) { onSaveAsTemplate(noteId) }
                                }
                            }
                        }
                        if (!focusMode) {
                            Item(stringResource(R.string.fw_enter), FormatIcons.Fullscreen, "focus-writer") { focusMode = true }
                        }
                        Item(stringResource(R.string.note_move_to_trash), Icons.Outlined.Delete, "move-to-trash") { vm.moveToTrash() }
                    }
                },
            )
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().imePadding()) {
                LinkBar(vm.editor, onEdit = { linkDialog = true }, onCannotOpen = { scope.launch { snackbar.showSnackbar(noApp) } })
                FormattingToolbar(vm.editor, onLink = { linkDialog = true })
            }
        },
    ) { padding ->
        // Focus Writer keeps lines to a comfortable width and hides everything but the words.
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier
                .weight(1f)
                .widthIn(max = if (focusMode) 720.dp else Dp.Infinity)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(horizontal = if (focusMode) 28.dp else 20.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (vm.isTask) {
                    Checkbox(
                        checked = vm.completedAt != null,
                        onCheckedChange = { vm.onCompletedChange(it) },
                        colors = CheckboxDefaults.colors(checkedColor = c.accent, checkmarkColor = c.onAccent, uncheckedColor = c.textSecondary),
                        modifier = Modifier.testTag("task-done"),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                val titleStyle = noteTextStyle(MaterialTheme.typography.headlineMedium).copy(color = c.textPrimary)
                BasicTextField(
                    value = vm.title,
                    onValueChange = { vm.onTitleChange(it.replace('\n', ' ')) },
                    textStyle = titleStyle,
                    cursorBrush = SolidColor(c.accentContent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f).testTag("note-title"),
                    decorationBox = { inner ->
                        if (vm.title.isEmpty()) {
                            Text(stringResource(if (vm.isTask) R.string.task_title_hint else R.string.note_title_hint), style = titleStyle, color = c.textSecondary)
                        }
                        inner()
                    },
                )
            }
            if (!focusMode) vm.noteId?.let { id -> MetadataSummary(editorApp.metadata, id, onOpen = { metaOpen = true }) }
            if (!focusMode) vm.url?.let { url ->
                Spacer(Modifier.padding(top = 12.dp))
                LinkRow(url, snackbar)
            }
            // Only a time still to come is shown; a reminder that already fired waits in Resurface.
            reminder?.takeIf { it.firedAt == null && !focusMode }?.let { ResurfaceTime.parse(it.localTime) }?.let { at ->
                Spacer(Modifier.padding(top = 12.dp))
                ResurfaceChip(at, onClick = { resurfaceOpen = true })
            }
            Spacer(Modifier.padding(top = 12.dp))
            RichTextField(
                model = vm.editor,
                textStyle = noteTextStyle(MaterialTheme.typography.bodyLarge),
                placeholder = stringResource(if (vm.isTask) R.string.task_body_hint else R.string.note_body_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(bodyFocus)
                    .onGloballyPositioned { bodyTop = it.positionInParent().y },
                onTextLayout = { bodyLayout = it },
            )
            if (!focusMode) {
                NoteTotalsPanel(vm.body)
                vm.noteId?.let { id ->
                    NoteAttachments(id, onOpenAttachment)
                    ConnectedNotesSection(id, vm.editedAt, onOpenNote)
                    RelatedNotesSection(id, onOpenNote)
                }
            }
            Spacer(Modifier.padding(bottom = 96.dp))
        }
        if (focusMode) FocusStats(vm.body)
        }
    }
    if (outlineOpen) {
        OutlineDialog(
            vm.editor.doc,
            onDismiss = { outlineOpen = false },
            onJump = { heading ->
                outlineOpen = false
                vm.editor.moveCursor(heading.offset)
                runCatching { bodyFocus.requestFocus() }
                bodyLayout?.let { layout ->
                    val shown = PrefixMapping.of(vm.editor.doc).originalToTransformed(heading.offset).coerceAtMost(layout.layoutInput.text.length)
                    val margin = with(density) { 24.dp.toPx() }
                    val target = (bodyTop + layout.getLineTop(layout.getLineForOffset(shown)) - margin).toInt().coerceAtLeast(0)
                    scope.launch { scroll.animateScrollTo(target) }
                }
            },
        )
    }
    if (linkDialog) LinkDialog(vm.editor, onDismiss = { linkDialog = false })
    val noteId = vm.noteId
    if (projectsOpen && noteId != null) NoteProjectsDialog(noteId, onDismiss = { projectsOpen = false })
    if (linkPickerOpen && noteId != null) {
        val active by remember { editorApp.database.noteDao().observeActive() }.collectAsStateWithLifecycle(initialValue = emptyList())
        NotePicker(
            title = stringResource(R.string.links_pick),
            notes = active,
            multiple = false,
            exclude = setOf(noteId),
            onPick = { ids ->
                linkPickerOpen = false
                val target = active.firstOrNull { it.id == ids.single() } ?: return@NotePicker
                val label = WikiLinks.cleanLabel(cardTitle(target))
                if (label.isBlank()) return@NotePicker
                vm.appendWikiLink(label)
                // The link points at the picked note even when another note has the same title.
                scope.launch {
                    vm.save()
                    editorApp.links.choose(noteId, label, target.id)
                }
            },
            onDismiss = { linkPickerOpen = false },
        )
    }
    if (resurfaceOpen && noteId != null) {
        ResurfaceDialog(
            now = { LocalDateTime.now() },
            onSchedule = { at ->
                resurfaceOpen = false
                editorApp.appScope.launch { editorApp.resurfacer.schedule(noteId, at) }
                scope.launch { snackbar.showSnackbar(context.getString(R.string.resurface_scheduled, formatResurfaceTime(context, at))) }
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onRemove = reminder?.let {
                {
                    resurfaceOpen = false
                    editorApp.appScope.launch { editorApp.resurfacer.cancel(noteId) }
                    scope.launch { snackbar.showSnackbar(removedMessage) }
                }
            },
            onDismiss = { resurfaceOpen = false },
        )
    }
    if (metaOpen && noteId != null) MetadataSheet(editorApp.metadata, noteId, vm.title, onDismiss = { metaOpen = false })
    exporting?.let { ExportNoteDialog(it, exporter, onDismiss = { exporting = null }) }
    if (historyOpen && noteId != null) {
        val app = LocalContext.current.applicationContext as DropApplication
        HistoryScreen(
            history = app.history,
            noteId = noteId,
            currentTitle = vm.title,
            currentText = vm.body,
            onRestore = { revisionId ->
                historyOpen = false
                vm.restore(revisionId) { ok -> if (ok) scope.launch { snackbar.showSnackbar(restoredMessage) } }
            },
            onDismiss = { historyOpen = false },
        )
    }
}

/** The photos, PDFs and recordings kept with this note. */
@Composable
private fun NoteAttachments(noteId: Long, onOpen: (Long) -> Unit) {
    val app = LocalContext.current.applicationContext as DropApplication
    val attachments by remember(noteId) { app.database.attachmentDao().observeForNote(noteId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    if (attachments.isEmpty()) return
    Spacer(Modifier.padding(top = 16.dp))
    AttachmentList(attachments, onOpen)
}

/** Which projects this note is in; changes apply at once. */
@Composable
private fun NoteProjectsDialog(noteId: Long, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as DropApplication
    val dao = app.database.projectDao()
    val scope = rememberCoroutineScope()
    val projects by remember { dao.observeAll() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val memberOf by remember(noteId) { dao.observeProjectIdsFor(noteId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    ProjectMembershipDialog(
        projects = projects,
        memberOf = memberOf.toSet(),
        onToggle = { projectId, member ->
            scope.launch {
                if (member) dao.addItem(ProjectItem(projectId, noteId, System.currentTimeMillis())) else dao.removeItem(projectId, noteId)
            }
        },
        onCreate = { name ->
            scope.launch {
                val now = System.currentTimeMillis()
                val projectId = dao.insert(Project(name = name, createdAt = now, updatedAt = now))
                dao.addItem(ProjectItem(projectId, noteId, now))
            }
        },
        onDismiss = onDismiss,
    )
}

const val FOCUS_EXIT_TAG = "focus_exit"
const val STATS_TAG = "focus_stats"

/** Words, characters and reading time of the note's text, with how they are counted. */
@Composable
private fun FocusStats(text: String) {
    val c = DropTheme.colors
    val stats = remember(text) { TextStats.of(text) }
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    val res = LocalContext.current.resources
    val line = listOf(
        res.getQuantityString(R.plurals.fw_words, stats.words, stats.words),
        res.getQuantityString(R.plurals.fw_characters, stats.characters, stats.characters),
        res.getQuantityString(R.plurals.fw_minutes, stats.readingMinutes, stats.readingMinutes),
    ).joinToString(" · ")
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(line, modifier = Modifier.weight(1f).testTag(STATS_TAG), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
        IconButton(onClick = { aboutOpen = true }, modifier = Modifier.testTag("focus_stats_about")) {
            Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.fw_about_title), modifier = Modifier.size(18.dp), tint = c.textSecondary)
        }
    }
    if (aboutOpen) {
        AlertDialog(
            onDismissRequest = { aboutOpen = false },
            containerColor = c.surfaceElevated,
            title = { Text(stringResource(R.string.fw_about_title), color = c.textPrimary) },
            text = { Text(stringResource(R.string.fw_about_body, TextStats.WORDS_PER_MINUTE), color = c.textPrimary) },
            confirmButton = { TextButton(onClick = { aboutOpen = false }, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_ok)) } },
        )
    }
}

/** The note's headings; choosing one moves to it. */
@Composable
private fun OutlineDialog(doc: RichDoc, onDismiss: () -> Unit, onJump: (Heading) -> Unit) {
    val c = DropTheme.colors
    val headings = remember(doc) { Outline.of(doc) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("focus_outline_dialog"),
        containerColor = c.surfaceElevated,
        title = { Text(stringResource(R.string.fw_outline), color = c.textPrimary) },
        text = {
            if (headings.isEmpty()) {
                Text(stringResource(R.string.fw_outline_empty), color = c.textSecondary)
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    headings.forEach { h ->
                        TextButton(
                            onClick = { onJump(h) },
                            modifier = Modifier.fillMaxWidth().padding(start = ((h.level - 1) * 16).dp).testTag("outline-${h.line}"),
                            colors = ButtonDefaults.textButtonColors(contentColor = c.textPrimary),
                        ) {
                            Text(
                                h.text,
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (h.level == 1) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_close)) } },
    )
}


/** The note's web link: open it, or copy it. */
@Composable
private fun LinkRow(url: String, snackbar: SnackbarHostState) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.link_copied)
    val noApp = stringResource(R.string.link_no_app)
    val host = remember(url) { Links.host(url) }
    Surface(shape = RoundedCornerShape(12.dp), color = c.surface, border = BorderStroke(1.dp, c.border), modifier = Modifier.testTag("link-row")) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(ActionIcons.Link, contentDescription = null, modifier = Modifier.size(18.dp), tint = c.textSecondary)
            Spacer(Modifier.width(8.dp))
            Text(host ?: url, modifier = Modifier.weight(1f), color = c.textPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(
                onClick = { if (!LinkActions.open(context, url)) scope.launch { snackbar.showSnackbar(noApp) } },
                colors = accentTextButtonColors(),
                modifier = Modifier.testTag("link-open"),
            ) { Text(stringResource(R.string.link_open)) }
            IconButton(onClick = {
                LinkActions.copy(context, url)
                scope.launch { snackbar.showSnackbar(copied) }
            }, modifier = Modifier.testTag("link-copy")) {
                Icon(ActionIcons.Copy, contentDescription = stringResource(R.string.link_copy), modifier = Modifier.size(20.dp), tint = c.textSecondary)
            }
        }
    }
}
