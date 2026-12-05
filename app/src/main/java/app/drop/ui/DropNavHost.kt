package app.drop.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.drop.DropApplication
import app.drop.R
import app.drop.data.Note
import app.drop.experience.ReleaseNotesCatalog
import app.drop.experience.StartupScreen
import app.drop.experience.startupScreen
import app.drop.palette.CommandId
import app.drop.ui.attach.AttachmentScreen
import app.drop.ui.attach.AttachmentViewModel
import app.drop.ui.collections.COLLECTIONS_TAG
import app.drop.ui.collections.CollectionEditorScreen
import app.drop.ui.collections.CollectionEditorViewModel
import app.drop.ui.collections.CollectionScreen
import app.drop.ui.collections.CollectionsScreen
import app.drop.ui.health.HEALTH_TAG
import app.drop.ui.health.HealthScreen
import app.drop.ui.home.DashboardActions
import app.drop.ui.home.DashboardScreen
import app.drop.ui.icons.ActionIcons
import app.drop.ui.notes.HomeFilter
import app.drop.ui.notes.NoteEditorScreen
import app.drop.ui.notes.NoteEditorViewModel
import app.drop.ui.notes.NoteListScreen
import app.drop.ui.onboarding.INTRO_TAG
import app.drop.ui.onboarding.IntroPages
import app.drop.ui.onboarding.OnboardingFlow
import app.drop.ui.onboarding.PERSONALIZE_TAG
import app.drop.ui.onboarding.PersonalizeQuestions
import app.drop.ui.onboarding.WHATS_NEW_TAG
import app.drop.ui.onboarding.WhatsNewCard
import app.drop.ui.onboarding.WhatsNewDialog
import app.drop.ui.paper.PaperScreen
import app.drop.ui.paper.PaperViewModel
import app.drop.ui.portability.PORTABILITY_TAG
import app.drop.ui.portability.PortabilityScreen
import app.drop.ui.resurface.RESURFACE_TAG
import app.drop.ui.resurface.ResurfaceScreen
import app.drop.ui.review.REVIEW_TAG
import app.drop.ui.review.ReviewScreen
import app.drop.ui.settings.SettingsScreen
import app.drop.ui.spaces.CanvasListScreen
import app.drop.ui.spaces.CanvasScreen
import app.drop.ui.spaces.CanvasViewModel
import app.drop.ui.spaces.DAILY_TAG
import app.drop.ui.spaces.DailyLogScreen
import app.drop.ui.spaces.ProjectScreen
import app.drop.ui.spaces.ProjectViewModel
import app.drop.ui.spaces.ProjectsScreen
import app.drop.ui.templates.TemplateEditorScreen
import app.drop.ui.templates.TemplateEditorViewModel
import app.drop.ui.templates.TemplatesScreen
import app.drop.ui.theme.DropSnackbarHost
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.TwoActionSnackbarVisuals
import app.drop.ui.trash.TrashScreen
import app.drop.ui.vault.VaultEditorScreen
import app.drop.ui.vault.VaultEditorViewModel
import app.drop.ui.vault.VaultScreen
import app.drop.ui.voice.VoiceScreen
import kotlinx.coroutines.launch

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_NOTES = "notes"
const val ROUTE_TRASH = "trash"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_TEMPLATES = "templates"
private const val ARG_CREATE = "create"
private const val ROUTE_PROJECTS = "projects?$ARG_CREATE={$ARG_CREATE}"
private const val ROUTE_PROJECT = "project/{${ProjectViewModel.ARG_ID}}"
private const val ROUTE_CANVASES = "canvases"
private const val ROUTE_CANVAS = "canvas/{${CanvasViewModel.ARG_ID}}"
private const val ROUTE_PAPER = "paper?${PaperViewModel.ARG_NOTE_ID}={${PaperViewModel.ARG_NOTE_ID}}"
private const val ROUTE_ATTACHMENT = "attachment/{${AttachmentViewModel.ARG_ID}}"
private const val ARG_AUTO_START = "autoStart"
private const val ROUTE_VOICE = "voice?$ARG_AUTO_START={$ARG_AUTO_START}"
private const val ROUTE_VAULT = "vault"
private const val ROUTE_VAULT_NOTE = "vault/note/{${VaultEditorViewModel.ARG_ID}}"

private const val KEY_PENDING_FILTER = "pendingFilter"
private const val KEY_PENDING_SEARCH = "pendingSearch"

/** The spaces rebuilt so far; the others join the spaces menu as they return. */
private val AVAILABLE_SPACES = setOf(CommandId.Projects, CommandId.DailyLog, CommandId.Canvas, CommandId.Templates, CommandId.Collections, CommandId.Health, CommandId.Portability, CommandId.Review)

/** The commands rebuilt so far; the others join the command palette as they return. */
private val AVAILABLE_COMMANDS = AVAILABLE_SPACES + setOf(
    CommandId.NewNote, CommandId.NewTask, CommandId.Search, CommandId.ShowAll, CommandId.ShowTasks,
    CommandId.ShowLinks, CommandId.ShowPinned, CommandId.Trash, CommandId.Settings, CommandId.NewFromTemplate,
    CommandId.Vault, CommandId.PaperCapture, CommandId.VoiceDump, CommandId.Portability, CommandId.Review,
    CommandId.Resurface,
)

/** Opens the Library, optionally with a filter or with search open, as 0.10.0 did. */
private fun NavHostController.showLibrary(filter: HomeFilter? = null, search: Boolean = false) {
    showSection(ROUTE_NOTES)
    val handle = getBackStackEntry(ROUTE_NOTES).savedStateHandle
    if (filter != null) handle[KEY_PENDING_FILTER] = filter
    if (search) handle[KEY_PENDING_SEARCH] = true
}

/** Everything the command palette, the spaces menu and Home's buttons can run. */
private fun NavHostController.runCommand(id: CommandId) {
    when (id) {
        CommandId.Projects -> navigate("projects?$ARG_CREATE=false")
        CommandId.Canvas -> navigate(ROUTE_CANVASES)
        CommandId.Templates, CommandId.NewFromTemplate -> navigate(ROUTE_TEMPLATES)
        CommandId.NewNote -> openEditor(NoteEditorViewModel.NEW_NOTE_ID)
        CommandId.NewTask -> openEditor(NoteEditorViewModel.NEW_NOTE_ID, task = true)
        CommandId.Search -> showLibrary(search = true)
        CommandId.ShowAll -> showLibrary(HomeFilter.All)
        CommandId.ShowTasks -> showLibrary(HomeFilter.Tasks)
        CommandId.ShowLinks -> showLibrary(HomeFilter.Links)
        CommandId.ShowPinned -> showLibrary(HomeFilter.Pinned)
        CommandId.Trash -> navigate(ROUTE_TRASH)
        CommandId.Settings -> navigate(ROUTE_SETTINGS)
        CommandId.Vault -> navigate(ROUTE_VAULT)
        CommandId.PaperCapture -> navigate("paper")
        CommandId.VoiceDump -> navigate("voice")
        CommandId.Portability -> navigate(PORTABILITY_TAG)
        CommandId.Review -> navigate(REVIEW_TAG)
        CommandId.Collections -> navigate(COLLECTIONS_TAG)
        CommandId.Health -> navigate(HEALTH_TAG)
        CommandId.Resurface -> navigate(RESURFACE_TAG)
        CommandId.DailyLog -> navigate(DAILY_TAG)
        else -> Unit
    }
}
private const val ROUTE_TEMPLATE_EDIT = "template/{${TemplateEditorViewModel.ARG_ID}}?${TemplateEditorViewModel.ARG_FROM_NOTE}={${TemplateEditorViewModel.ARG_FROM_NOTE}}"
private const val ROUTE_EDITOR = "note/{${NoteEditorViewModel.ARG_NOTE_ID}}?${NoteEditorViewModel.ARG_TASK}={${NoteEditorViewModel.ARG_TASK}}"

fun editorRoute(noteId: Long, task: Boolean = false): String = "note/$noteId?${NoteEditorViewModel.ARG_TASK}=$task"

fun NavHostController.openEditor(noteId: Long, task: Boolean = false) = navigate(editorRoute(noteId, task))

/** Switches between Home and Library, keeping each section's state. */
fun NavHostController.showSection(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun DropNavHost(startAction: StartAction?, onStartActionHandled: () -> Unit) {
    val c = DropTheme.colors
    val nav = rememberNavController()
    val app = LocalContext.current.applicationContext as DropApplication
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    LaunchedEffect(startAction) {
        when (val action = startAction ?: return@LaunchedEffect) {
            StartAction.NewNote -> nav.openEditor(NoteEditorViewModel.NEW_NOTE_ID)
            is StartAction.OpenNote -> if (action.id > 0) nav.openEditor(action.id)
            StartAction.ShowTasks -> nav.showLibrary(HomeFilter.Tasks)
            StartAction.VoiceDump -> nav.navigate("voice?$ARG_AUTO_START=true")
            is StartAction.OpenResurfaced -> {
                val note = app.database.noteDao().getById(action.id)
                // The reminder has done its job: clear it so it is not shown again.
                runCatching { app.resurfacer.cancel(action.id) }
                if (note != null && note.deletedAt == null) {
                    nav.openEditor(action.id)
                } else {
                    nav.popBackStack(ROUTE_DASHBOARD, inclusive = false)
                    Toast.makeText(context, R.string.resurface_gone, Toast.LENGTH_SHORT).show()
                }
            }
        }
        onStartActionHandled()
    }

    val settings = app.settings
    val onboardingDone by settings.onboardingDone.collectAsStateWithLifecycle()
    val releaseNotesSeen by settings.releaseNotesSeen.collectAsStateWithLifecycle()
    val personalization by settings.personalization.collectAsStateWithLifecycle()
    // Opened from a shortcut, a share or a notification: go straight there and introduce DROP next time.
    val deferIntro = rememberSaveable { startAction != null }
    val startup = startupScreen(onboardingDone, releaseNotesSeen, app.versionName)
    if (startup == StartupScreen.Onboarding && !deferIntro) {
        OnboardingFlow(personalization) { answers ->
            settings.setPersonalization(answers)
            settings.completeOnboarding(app.versionName)
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            NavHost(nav, startDestination = ROUTE_DASHBOARD, modifier = Modifier.weight(1f)) {
                composable(ROUTE_DASHBOARD) {
                    Box {
                        DashboardScreen(
                            DashboardActions(
                                openNote = { nav.openEditor(it) },
                                newItem = { task -> nav.openEditor(NoteEditorViewModel.NEW_NOTE_ID, task) },
                                search = { nav.showLibrary(search = true) },
                                openTasks = { nav.showLibrary(HomeFilter.Tasks) },
                                openLibrary = { nav.showSection(ROUTE_NOTES) },
                                openTrash = { nav.navigate(ROUTE_TRASH) },
                                openSettings = { nav.navigate(ROUTE_SETTINGS) },
                                openProject = { nav.navigate("project/$it") },
                                openProjects = { create -> nav.navigate("projects?$ARG_CREATE=$create") },
                                command = { nav.runCommand(it) },
                                spaces = AVAILABLE_SPACES,
                                commands = AVAILABLE_COMMANDS,
                                openResurface = { nav.navigate(RESURFACE_TAG) },
                                openDaily = { nav.navigate(DAILY_TAG) },
                                saveLink = { url ->
                                    val now = System.currentTimeMillis()
                                    app.database.noteDao().insert(Note(title = "", body = url, createdAt = now, updatedAt = now).withDerivedFields())
                                },
                            ),
                        )
                    }
                }
                composable(ROUTE_NOTES) { notesEntry ->
                    val handle = notesEntry.savedStateHandle
                    val pendingFilter by handle.getStateFlow<HomeFilter?>(KEY_PENDING_FILTER, null).collectAsStateWithLifecycle()
                    val pendingSearch by handle.getStateFlow(KEY_PENDING_SEARCH, false).collectAsStateWithLifecycle()
                    val dueReminders by remember { app.database.reminderDao().observeDueCount() }.collectAsStateWithLifecycle(initialValue = 0)
                    NoteListScreen(
                        onOpen = { nav.openEditor(it) },
                        onNew = { task -> nav.openEditor(NoteEditorViewModel.NEW_NOTE_ID, task) },
                        onTrash = { nav.navigate(ROUTE_TRASH) },
                        onSettings = { nav.navigate(ROUTE_SETTINGS) },
                        onOpenSpace = { nav.runCommand(it) },
                        spaces = AVAILABLE_SPACES,
                        commands = AVAILABLE_COMMANDS,
                        initialFilter = pendingFilter,
                        onFilterConsumed = { handle[KEY_PENDING_FILTER] = null },
                        startSearch = pendingSearch,
                        onSearchConsumed = { handle[KEY_PENDING_SEARCH] = false },
                        dueReminders = dueReminders,
                        onOpenAttachment = { nav.navigate("attachment/$it") },
                        onOpenResurface = { nav.navigate(RESURFACE_TAG) },
                    )
                }
                composable(
                    ROUTE_EDITOR,
                    arguments = listOf(
                        navArgument(NoteEditorViewModel.ARG_NOTE_ID) { type = NavType.LongType },
                        navArgument(NoteEditorViewModel.ARG_TASK) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                ) {
                    NoteEditorScreen(
                        onOpenNote = { nav.openEditor(it) },
                        onOpenAttachment = { nav.navigate("attachment/$it") },
                        onAddScan = { noteId -> nav.navigate("paper?${PaperViewModel.ARG_NOTE_ID}=$noteId") },
                        onSaveAsTemplate = { id -> nav.navigate("template/-1?${TemplateEditorViewModel.ARG_FROM_NOTE}=$id") }, onClose = { result ->
                        nav.popBackStack()
                        val trashed = result.trashed ?: return@NoteEditorScreen
                        scope.launch {
                            val message = context.getString(if (trashed.wasEmpty) R.string.home_empty_note_moved_to_trash else R.string.home_moved_to_trash)
                            val visuals = TwoActionSnackbarVisuals(
                                message,
                                actionLabel = context.getString(R.string.home_undo),
                                secondaryLabel = context.getString(R.string.home_view_trash),
                                onSecondary = { nav.navigate(ROUTE_TRASH) },
                            )
                            val choice = snackbar.showSnackbar(visuals)
                            if (choice == SnackbarResult.ActionPerformed) app.database.noteDao().setDeletedAt(trashed.id, null)
                        }
                    })
                }
                composable(ROUTE_TRASH) { TrashScreen(onBack = { nav.popBackStack() }) }
                composable(ROUTE_SETTINGS) {
                    SettingsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenVault = { nav.navigate(ROUTE_VAULT) },
                        onOpenResurface = { nav.navigate(RESURFACE_TAG) },
                        onOpenPortability = { nav.navigate(PORTABILITY_TAG) },
                        onEditPersonalization = { nav.navigate(PERSONALIZE_TAG) },
                        onShowIntro = { nav.navigate(INTRO_TAG) },
                        onShowWhatsNew = if (ReleaseNotesCatalog.forVersion(app.versionName) != null) {
                            { nav.navigate(WHATS_NEW_TAG) }
                        } else {
                            null
                        },
                    )
                }
                composable(PERSONALIZE_TAG) {
                    PersonalizeQuestions(
                        initial = personalization,
                        editing = true,
                        onDone = { answers ->
                            settings.setPersonalization(answers)
                            nav.popBackStack()
                        },
                        onSkip = { nav.popBackStack() },
                    )
                }
                composable(INTRO_TAG) { IntroPages(personalization, onDone = { nav.popBackStack() }, allowSkip = false) }
                composable(WHATS_NEW_TAG) {
                    Box(Modifier.fillMaxSize().background(c.background).safeDrawingPadding(), contentAlignment = Alignment.Center) {
                        ReleaseNotesCatalog.forVersion(app.versionName)?.let { notes ->
                            WhatsNewCard(notes, onDismiss = { nav.popBackStack() }, modifier = Modifier.padding(20.dp).widthIn(max = 520.dp))
                        }
                    }
                }
                composable(REVIEW_TAG) { ReviewScreen(onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) }) }
                composable(PORTABILITY_TAG) { PortabilityScreen(onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) }) }
                composable(
                    ROUTE_PAPER,
                    arguments = listOf(
                        navArgument(PaperViewModel.ARG_NOTE_ID) {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                    ),
                ) {
                    PaperScreen(
                        onBack = { nav.popBackStack() },
                        onSaved = { noteId, attached ->
                            nav.popBackStack()
                            if (!attached) nav.openEditor(noteId)
                        },
                    )
                }
                composable(ROUTE_ATTACHMENT, arguments = listOf(navArgument(AttachmentViewModel.ARG_ID) { type = NavType.LongType })) {
                    AttachmentScreen(onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) })
                }
                composable(
                    ROUTE_VOICE,
                    arguments = listOf(
                        navArgument(ARG_AUTO_START) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                ) { entry ->
                    VoiceScreen(
                        autoStart = entry.arguments?.getBoolean(ARG_AUTO_START) ?: false,
                        onBack = { nav.popBackStack() },
                        onSaved = { noteId ->
                            nav.popBackStack()
                            nav.openEditor(noteId)
                        },
                    )
                }
                composable(ROUTE_VAULT) {
                    VaultScreen(
                        onBack = { nav.popBackStack() },
                        onOpenNote = { nav.navigate("vault/note/$it") },
                        onNewNote = { nav.navigate("vault/note/${VaultEditorViewModel.NEW}") },
                    )
                }
                composable(ROUTE_VAULT_NOTE) {
                    VaultEditorScreen(onClose = { nav.popBackStack(ROUTE_VAULT, inclusive = false) })
                }
                composable(
                    ROUTE_PROJECTS,
                    arguments = listOf(
                        navArgument(ARG_CREATE) {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                ) { entry ->
                    ProjectsScreen(
                        onBack = { nav.popBackStack() },
                        onOpen = { nav.navigate("project/$it") },
                        startCreating = entry.arguments?.getBoolean(ARG_CREATE) ?: false,
                    )
                }
                composable(ROUTE_PROJECT, arguments = listOf(navArgument(ProjectViewModel.ARG_ID) { type = NavType.LongType })) {
                    ProjectScreen(onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) })
                }
                composable(ROUTE_CANVASES) {
                    CanvasListScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate("canvas/$it") })
                }
                composable(ROUTE_CANVAS, arguments = listOf(navArgument(CanvasViewModel.ARG_ID) { type = NavType.LongType })) {
                    CanvasScreen(onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) })
                }
                composable(DAILY_TAG) { DailyLogScreen(onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) }) }
                composable(RESURFACE_TAG) { ResurfaceScreen(onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) }) }
                composable(HEALTH_TAG) { HealthScreen(onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) }) }
                composable(COLLECTIONS_TAG) {
                    CollectionsScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate("collection/$it") }, onNew = { nav.navigate("collection-edit/-1") })
                }
                composable("collection/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    val id = entry.arguments?.getLong("id") ?: -1L
                    CollectionScreen(id, onBack = { nav.popBackStack() }, onOpenNote = { nav.openEditor(it) }, onEdit = { nav.navigate("collection-edit/$id") })
                }
                composable(
                    "collection-edit/{${CollectionEditorViewModel.ARG_ID}}",
                    arguments = listOf(navArgument(CollectionEditorViewModel.ARG_ID) { type = NavType.LongType }),
                ) { entry ->
                    val isNew = (entry.arguments?.getLong(CollectionEditorViewModel.ARG_ID) ?: -1L) < 0
                    CollectionEditorScreen(onClose = { saved ->
                        nav.popBackStack()
                        if (saved != null && isNew) nav.navigate("collection/$saved")
                    })
                }
                composable(ROUTE_TEMPLATES) {
                    TemplatesScreen(
                        onBack = { nav.popBackStack() },
                        onCreated = { id ->
                            nav.popBackStack()
                            nav.openEditor(id)
                        },
                        onEdit = { id -> nav.navigate("template/$id") },
                        onNew = { nav.navigate("template/-1") },
                    )
                }
                composable(
                    ROUTE_TEMPLATE_EDIT,
                    arguments = listOf(
                        navArgument(TemplateEditorViewModel.ARG_ID) { type = NavType.LongType },
                        navArgument(TemplateEditorViewModel.ARG_FROM_NOTE) {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                    ),
                ) { TemplateEditorScreen(onClose = { nav.popBackStack() }) }
            }
            if (route == ROUTE_DASHBOARD || route == ROUTE_NOTES) SectionBar(route) { nav.showSection(it) }
        }
        DropSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }
    if (startup is StartupScreen.WhatsNew && !deferIntro) {
        WhatsNewDialog(startup.notes) { settings.markReleaseNotesSeen(app.versionName) }
    }
}

@Composable
private fun SectionBar(current: String?, onSelect: (String) -> Unit) {
    val c = DropTheme.colors
    val colors = NavigationBarItemDefaults.colors(
        selectedIconColor = c.onAccent,
        selectedTextColor = c.textPrimary,
        indicatorColor = c.accent,
        unselectedIconColor = c.textSecondary,
        unselectedTextColor = c.textSecondary,
    )
    NavigationBar(containerColor = c.surface, modifier = Modifier.testTag("section-bar")) {
        NavigationBarItem(
            selected = current == ROUTE_DASHBOARD,
            onClick = { onSelect(ROUTE_DASHBOARD) },
            icon = { Icon(Icons.Default.Home, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_home)) },
            colors = colors,
            modifier = Modifier.testTag("nav-home"),
        )
        NavigationBarItem(
            selected = current == ROUTE_NOTES,
            onClick = { onSelect(ROUTE_NOTES) },
            icon = { Icon(ActionIcons.Library, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_library)) },
            colors = colors,
            modifier = Modifier.testTag("nav-library"),
        )
    }
}
