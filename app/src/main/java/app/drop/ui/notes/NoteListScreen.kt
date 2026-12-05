package app.drop.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.drop.DropApplication
import app.drop.R
import app.drop.data.AttachmentKind
import app.drop.data.AttachmentSummary
import app.drop.data.Note
import app.drop.meta.PropertyResult
import app.drop.meta.PropertyType
import app.drop.palette.CommandId
import app.drop.ui.LinkActions
import app.drop.ui.attach.formatDuration
import app.drop.ui.attach.icon
import app.drop.ui.icons.ActionIcons
import app.drop.ui.icons.PinIcons
import app.drop.ui.palette.CommandPalette
import app.drop.ui.portability.rememberArchiveExport
import app.drop.ui.resurface.DueBanner
import app.drop.ui.theme.DropLogoTile
import app.drop.ui.theme.DropSnackbarHost
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.destructiveTextButtonColors
import app.drop.ui.theme.dropTextFieldColors
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListScreen(
    onOpen: (Long) -> Unit,
    onNew: (task: Boolean) -> Unit,
    onTrash: () -> Unit,
    onSettings: () -> Unit,
    /** Runs a command from the spaces menu or the command palette; only [spaces] and [commands] are offered. */
    onOpenSpace: (CommandId) -> Unit = {},
    spaces: Set<CommandId> = emptySet(),
    commands: Set<CommandId> = emptySet(),
    initialFilter: HomeFilter? = null,
    onFilterConsumed: () -> Unit = {},
    startSearch: Boolean = false,
    onSearchConsumed: () -> Unit = {},
    /** How many resurfaced notes wait; a banner leads to [onOpenResurface]. */
    dueReminders: Int = 0,
    onOpenResurface: () -> Unit = {},
    /** A match in scanned text opens the attachment it was read from. */
    onOpenAttachment: (Long) -> Unit = {},
    vm: NoteListViewModel = viewModel(factory = NoteListViewModel.Factory),
) {
    val c = DropTheme.colors
    val state by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val selecting = selection.isNotEmpty()
    var searching by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    var showCompleted by rememberSaveable { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var confirmTrash by remember { mutableStateOf(false) }
    var bulkProject by rememberSaveable { mutableStateOf(false) }
    var bulkProperty by rememberSaveable { mutableStateOf(false) }
    var bulkPropertyError by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val noBrowser = stringResource(R.string.link_no_app)
    val scope = rememberCoroutineScope()
    // Which notes the open file picker is exporting; kept if Android recreates the screen meanwhile.
    var exportIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    val exportApp = LocalContext.current.applicationContext as DropApplication
    val bulkExport = rememberArchiveExport(
        title = { null },
        notes = { exportIds.toList().mapNotNull { exportApp.database.noteDao().getById(it) } },
        message = { text -> scope.launch { snackbar.showSnackbar(text) } },
    )
    val context = LocalContext.current
    val formatter = rememberTimestampFormatter()

    var paletteOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialFilter) {
        initialFilter?.let {
            vm.onFilterChange(it)
            onFilterConsumed()
        }
    }
    LaunchedEffect(startSearch) {
        if (startSearch) {
            searching = true
            onSearchConsumed()
        }
    }
    BackHandler(enabled = selecting) { vm.clearSelection() }
    BackHandler(enabled = searching && !selecting) {
        searching = false
        vm.onQueryChange("")
    }

    Scaffold(
        modifier = Modifier.testTag("library"),
        containerColor = c.background,
        snackbarHost = { DropSnackbarHost(snackbar) },
        topBar = {
            if (selecting) {
                SelectionTopBar(
                    count = selection.size,
                    allPinned = vm.selectedNotes().let { it.isNotEmpty() && it.all { n -> n.pinned } },
                    onClear = vm::clearSelection,
                    onSelectAll = vm::selectAllVisible,
                    onPin = vm::setPinnedSelected,
                    onProject = { bulkProject = true },
                    onProperty = {
                        bulkPropertyError = null
                        bulkProperty = true
                    },
                    onExport = {
                        exportIds = selection.toLongArray()
                        bulkExport("drop-selection-${LocalDate.now()}.zip")
                    },
                    onTrash = { confirmTrash = true },
                )
            } else if (searching) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.textPrimary),
                    navigationIcon = {
                        IconButton(onClick = {
                            searching = false
                            vm.onQueryChange("")
                        }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.home_search_close), tint = c.textPrimary) }
                    },
                    title = {
                        OutlinedTextField(
                            value = query,
                            onValueChange = vm::onQueryChange,
                            placeholder = { Text(stringResource(R.string.home_search_hint)) },
                            singleLine = true,
                            colors = dropTextFieldColors(),
                            shape = RoundedCornerShape(24.dp),
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { vm.onQueryChange("") }) {
                                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.home_search_clear), tint = c.textSecondary)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(end = 8.dp).testTag("search-field"),
                        )
                    },
                )
            } else {
                HomeTopBar(
                    onSearch = { searching = true },
                    onCommands = { paletteOpen = true },
                    onOpenSpace = onOpenSpace,
                    spaces = spaces,
                    onOpenTrash = onTrash,
                    onOpenSettings = onSettings,
                )
            }
        },
        floatingActionButton = {
            if (!selecting) {
                val task = filter == HomeFilter.Tasks
                FloatingActionButton(
                    onClick = { onNew(task) },
                    containerColor = c.accent,
                    contentColor = c.onAccent,
                    modifier = Modifier.testTag("new-note"),
                ) { Icon(Icons.Default.Add, contentDescription = stringResource(if (task) R.string.task_new else R.string.note_new)) }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(HomeFilter.entries) { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { vm.onFilterChange(f) },
                        label = {
                            Text(
                                stringResource(
                                    when (f) {
                                        HomeFilter.All -> R.string.filter_all
                                        HomeFilter.Tasks -> R.string.filter_tasks
                                        HomeFilter.Links -> R.string.filter_links
                                        HomeFilter.Pinned -> R.string.filter_pinned
                                    },
                                ),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = c.accentSubtle,
                            selectedLabelColor = c.textPrimary,
                            labelColor = c.textSecondary,
                        ),
                        modifier = Modifier.testTag("filter-${f.name}"),
                    )
                }
            }
            if (dueReminders > 0 && !searching) {
                DueBanner(dueReminders, onOpenResurface, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            val s = state ?: return@Column
            if (s.isEmpty) {
                EmptyLibrary(s, query)
                return@Column
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                fun cards(notes: List<Note>) = items(notes, key = { it.id }) { note ->
                    val hit = s.ocrHits[note.id]
                    NoteCard(
                        note = note,
                        meta = formatter.format(note.updatedAt),
                        query = s.query,
                        selected = if (selecting) note.id in selection else null,
                        onClick = {
                            when {
                                selecting -> vm.toggleSelected(note.id)
                                hit != null -> onOpenAttachment(hit.attachmentId)
                                else -> onOpen(note.id)
                            }
                        },
                        onLongClick = { vm.toggleSelected(note.id) },
                        onCompletedChange = { vm.setCompleted(note.id, it) },
                        onOpenLink = note.url?.let { url ->
                            {
                                if (!LinkActions.open(context, url)) scope.launch { snackbar.showSnackbar(noBrowser) }
                            }
                        },
                    ) {
                        CardFooter(hit, s.attachments[note.id].orEmpty())
                    }
                }
                if (s.pinned.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.home_section_pinned)) }
                    cards(s.pinned)
                    if (s.others.isNotEmpty()) item { SectionHeader(stringResource(R.string.home_section_others)) }
                }
                cards(s.others)
                if (s.completed.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionHeader(stringResource(R.string.home_section_completed, s.completed.size), Modifier.weight(1f))
                            TextButton(onClick = { showCompleted = !showCompleted }, colors = accentTextButtonColors()) {
                                Text(stringResource(if (showCompleted) R.string.home_hide else R.string.home_show))
                            }
                        }
                    }
                    if (showCompleted) cards(s.completed)
                }
            }
        }
    }
    if (paletteOpen) CommandPalette(onRun = onOpenSpace, onDismiss = { paletteOpen = false }, available = commands)
    if (bulkProject) {
        val app = LocalContext.current.applicationContext as DropApplication
        val done = stringResource(R.string.bulk_done)
        val ids = selection.toList()
        BulkProjectDialog(
            count = ids.size,
            onAdd = { projectId, newName ->
                bulkProject = false
                scope.launch {
                    app.bulk.addToProject(ids, projectId, newName)
                    snackbar.showSnackbar(done)
                }
            },
            onRemove = { projectId ->
                bulkProject = false
                scope.launch {
                    app.bulk.removeFromProject(ids, projectId)
                    snackbar.showSnackbar(done)
                }
            },
            onDismiss = { bulkProject = false },
        )
    }
    if (bulkProperty) {
        val app = LocalContext.current.applicationContext as DropApplication
        val res = LocalContext.current.resources
        BulkPropertyDialog(
            count = selection.size,
            error = bulkPropertyError,
            onSave = { name, type, value ->
                val ids = selection.toList()
                scope.launch {
                    val (done, problem) = app.bulk.setProperty(ids, name, type, value)
                    when (problem) {
                        PropertyResult.InvalidName -> bulkPropertyError = res.getString(R.string.prop_invalid_name)
                        PropertyResult.InvalidValue -> bulkPropertyError = res.getString(
                            when (type) {
                                PropertyType.Number -> R.string.prop_invalid_number
                                PropertyType.Date -> R.string.bulk_property_date_invalid
                                else -> R.string.prop_invalid_text
                            },
                        )
                        else -> {
                            bulkProperty = false
                            snackbar.showSnackbar(res.getQuantityString(R.plurals.bulk_property_done, done, done))
                        }
                    }
                }
            },
            onDismiss = { bulkProperty = false },
        )
    }
    if (confirmTrash) {
        val n = selection.size
        AlertDialog(
            onDismissRequest = { confirmTrash = false },
            title = { Text(pluralStringResource(R.plurals.bulk_trash_title, n, n)) },
            text = { Text(stringResource(R.string.bulk_trash_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmTrash = false
                    scope.launch {
                        val (ids, at) = vm.trashSelected() ?: return@launch
                        val result = snackbar.showSnackbar(
                            context.resources.getQuantityString(R.plurals.bulk_trashed, ids.size, ids.size),
                            actionLabel = context.getString(R.string.home_undo),
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) vm.untrash(ids, at)
                    }
                }, colors = destructiveTextButtonColors()) { Text(stringResource(R.string.home_trash)) }
            },
            dismissButton = { TextButton(onClick = { confirmTrash = false }, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}

@Composable
private fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = DropTheme.colors.textSecondary, modifier = modifier.padding(top = 8.dp))
}

@Composable
private fun EmptyLibrary(s: HomeState, query: String) {
    val c = DropTheme.colors
    val (title, body) = when {
        query.isNotBlank() -> stringResource(R.string.home_search_no_results, query) to null
        s.filter == HomeFilter.Tasks -> stringResource(R.string.empty_tasks_title) to stringResource(R.string.empty_tasks_body)
        s.filter == HomeFilter.Links -> stringResource(R.string.empty_links_title) to stringResource(R.string.empty_links_body)
        s.filter == HomeFilter.Pinned -> stringResource(R.string.empty_pinned_title) to stringResource(R.string.empty_pinned_body)
        s.totalCount > 0 -> stringResource(R.string.empty_all_done_title) to stringResource(R.string.empty_all_done_body)
        else -> stringResource(R.string.home_empty_title) to stringResource(R.string.home_empty_body)
    }
    Box(Modifier.fillMaxSize().padding(32.dp).testTag("library-empty"), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, textAlign = TextAlign.Center)
            body?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center) }
        }
    }
}

/** The bar of Home and the Library: DROP, search, commands, the spaces menu, Trash and Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeTopBar(
    onSearch: () -> Unit,
    onCommands: () -> Unit,
    onOpenSpace: (CommandId) -> Unit,
    spaces: Set<CommandId>,
    onOpenTrash: () -> Unit,
    onOpenSettings: () -> Unit,
    showSearch: Boolean = true,
) {
    val c = DropTheme.colors
    var spacesOpen by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            // The logo and the name, small: the notes are the point of the screen.
            Row(verticalAlignment = Alignment.CenterVertically) {
                DropLogoTile(28.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp),
                )
            }
        },
        actions = {
            if (showSearch) {
                IconButton(onClick = onSearch, modifier = Modifier.testTag("search")) { Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.home_search)) }
            }
            IconButton(onClick = onCommands, modifier = Modifier.testTag("commands")) { Icon(ActionIcons.Bolt, contentDescription = stringResource(R.string.palette_open)) }
            Box {
                IconButton(onClick = { spacesOpen = true }, modifier = Modifier.testTag("spaces")) { Icon(ActionIcons.Spaces, contentDescription = stringResource(R.string.spaces_menu)) }
                DropdownMenu(expanded = spacesOpen, onDismissRequest = { spacesOpen = false }, containerColor = c.surfaceElevated) {
                    listOf(
                        CommandId.Projects to R.string.projects_title,
                        CommandId.DailyLog to R.string.daily_title,
                        CommandId.Canvas to R.string.canvas_title,
                        CommandId.Templates to R.string.templates_title,
                        CommandId.Collections to R.string.collections_title,
                        CommandId.Health to R.string.health_title,
                        CommandId.Portability to R.string.portability_title,
                        CommandId.Review to R.string.review_title,
                    ).filter { it.first in spaces }.forEach { (id, label) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(label), color = c.textPrimary) },
                            onClick = {
                                spacesOpen = false
                                onOpenSpace(id)
                            },
                            modifier = Modifier.testTag("space-${id.name}"),
                        )
                    }
                }
            }
            IconButton(onClick = onOpenTrash) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.home_trash)) }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.home_settings)) }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = c.background,
            scrolledContainerColor = c.background,
            titleContentColor = c.textPrimary,
            actionIconContentColor = c.textSecondary,
        ),
    )
}

/** Under a card: the scanned text that matched the search, or else up to three attachments. */
@Composable
private fun CardFooter(hit: OcrHit?, attachments: List<AttachmentSummary>) {
    val c = DropTheme.colors
    if (hit != null) {
        val highlight = SpanStyle(color = c.onAccent, fontWeight = FontWeight.SemiBold, background = c.accent)
        Surface(Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("ocr-hit"), shape = RoundedCornerShape(10.dp), color = c.accentSubtle) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(ActionIcons.Document, contentDescription = null, modifier = Modifier.size(14.dp), tint = c.textSecondary)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.search_in_scanned_text), color = c.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(2.dp))
                val text = remember(hit) {
                    buildAnnotatedString {
                        append(hit.snippet.text)
                        hit.snippet.highlights.forEach { addStyle(highlight, it.first, it.last + 1) }
                    }
                }
                Text(text, color = c.textPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }
    if (attachments.isEmpty()) return
    Row(Modifier.padding(bottom = 12.dp).testTag("card-attachments"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        attachments.take(3).forEach { a ->
            val kind = AttachmentKind.of(a.kind)
            val label = when (kind) {
                AttachmentKind.Audio -> formatDuration(a.durationMs ?: 0L)
                AttachmentKind.Pdf -> a.pageCount?.let { pluralStringResource(R.plurals.paper_pages, it, it) } ?: stringResource(R.string.attachment_kind_pdf)
                else -> stringResource(R.string.attachment_kind_image)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(kind.icon(), contentDescription = null, modifier = Modifier.size(14.dp), tint = c.textSecondary)
                Spacer(Modifier.width(4.dp))
                Text(label, color = c.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (attachments.size > 3) Text("+${attachments.size - 3}", color = c.textSecondary, style = MaterialTheme.typography.labelSmall)
    }
}
