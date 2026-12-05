package app.drop.ui.settings

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.drop.DropApplication
import app.drop.R
import app.drop.data.BackupError
import app.drop.data.ExperienceStyle
import app.drop.data.Familiarity
import app.drop.data.NoteFont
import app.drop.data.ThemeMode
import app.drop.data.UseCase
import app.drop.ui.icons.ActionIcons
import app.drop.ui.notes.rememberTimestampFormatter
import app.drop.ui.theme.DropLogoTile
import app.drop.ui.theme.DropSnackbarHost
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.destructiveTextButtonColors
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenVault: () -> Unit = {},
    onOpenResurface: () -> Unit = {},
    onOpenPortability: () -> Unit = {},
    onEditPersonalization: () -> Unit = {},
    onShowIntro: () -> Unit = {},
    onShowWhatsNew: (() -> Unit)? = null,
    vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)) {
    val c = DropTheme.colors
    val app = LocalContext.current.applicationContext as DropApplication
    val settings = app.settings
    val theme by settings.themeMode.collectAsStateWithLifecycle()
    val font by settings.noteFont.collectAsStateWithLifecycle()
    val lastBackup by settings.lastBackupAt.collectAsStateWithLifecycle()
    val formatter = rememberTimestampFormatter()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(vm) {
        vm.messages.collect { message ->
            val text = when (message) {
                is BackupMessage.Exported -> context.resources.getQuantityString(R.plurals.backup_exported, message.count, message.count)
                BackupMessage.ExportFailed -> context.getString(R.string.backup_export_failed)
                is BackupMessage.Imported -> context.getString(R.string.backup_imported, message.added, message.skipped)
                is BackupMessage.ImportFailed -> when (val e = message.error) {
                    BackupError.NotADropBackup -> context.getString(R.string.backup_error_not_drop)
                    is BackupError.UnsupportedVersion -> context.getString(R.string.backup_error_version, e.version)
                    is BackupError.Malformed -> context.getString(R.string.backup_error_malformed)
                    BackupError.TooLarge -> context.getString(R.string.backup_error_too_large)
                    null -> context.getString(R.string.backup_error_read)
                }
            }
            snackbar.showSnackbar(text)
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::export) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }

    Scaffold(
        modifier = Modifier.testTag("settings"),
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
                title = { Text(stringResource(R.string.settings_title)) },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Section(stringResource(R.string.settings_appearance)) {
                Options(
                    ThemeMode.entries,
                    selected = theme,
                    label = {
                        when (it) {
                            ThemeMode.System -> stringResource(R.string.theme_system)
                            ThemeMode.Light -> stringResource(R.string.theme_light)
                            ThemeMode.Dark -> stringResource(R.string.theme_dark)
                        }
                    },
                    tag = { "theme-${it.name}" },
                    onSelect = vm::setThemeMode,
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.settings_note_font), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(stringResource(R.string.settings_note_font_body), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Options(
                    NoteFont.entries,
                    selected = font,
                    label = {
                        when (it) {
                            NoteFont.Default -> stringResource(R.string.note_font_default)
                            NoteFont.Serif -> stringResource(R.string.note_font_serif)
                            NoteFont.Mono -> stringResource(R.string.note_font_mono)
                        }
                    },
                    tag = { "note-font-${it.name}" },
                    onSelect = settings::setNoteFont,
                )
            }

            Section(stringResource(R.string.settings_personal)) {
                val personal by settings.personalization.collectAsStateWithLifecycle()
                val chosen = buildList {
                    listOf(
                        UseCase.Notes to R.string.use_notes, UseCase.Tasks to R.string.use_tasks, UseCase.Study to R.string.use_study,
                        UseCase.Projects to R.string.use_projects, UseCase.Research to R.string.use_research,
                    ).forEach { (u, label) -> if (u in personal.useCases) add(stringResource(label)) }
                    personal.style?.let {
                        add(
                            stringResource(
                                when (it) {
                                    ExperienceStyle.Simple -> R.string.style_simple
                                    ExperienceStyle.Organized -> R.string.style_organized
                                    ExperienceStyle.Explore -> R.string.style_explore
                                },
                            ),
                        )
                    }
                    personal.familiarity?.let {
                        add(
                            stringResource(
                                when (it) {
                                    Familiarity.New -> R.string.fam_new
                                    Familiarity.Regular -> R.string.fam_regular
                                    Familiarity.Experienced -> R.string.fam_experienced
                                },
                            ),
                        )
                    }
                    val more = personal.extras().size
                    if (more > 0) add(pluralStringResource(R.plurals.settings_personal_more, more, more))
                }
                Text(
                    if (chosen.isEmpty()) stringResource(R.string.settings_personal_none) else chosen.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textPrimary,
                    modifier = Modifier.testTag("personal-summary"),
                )
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.settings_personal_body), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onEditPersonalization,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.textPrimary),
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("edit-personalization"),
                ) { Text(stringResource(R.string.settings_personal_edit)) }
            }

            Section(stringResource(R.string.settings_vault)) {
                Text(stringResource(R.string.vault_settings_body), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenVault,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.textPrimary),
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.testTag("open-vault"),
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.vault_open))
                }
            }

            Section(stringResource(R.string.settings_resurface)) {
                Text(stringResource(R.string.settings_resurface_body), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenResurface,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.textPrimary),
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.testTag("open-resurface"),
                ) {
                    Icon(ActionIcons.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_resurface_open))
                }
            }

            Section(stringResource(R.string.echo_name)) {
                val echoOn by settings.echoEnabled.collectAsStateWithLifecycle()
                val hidden by app.echoMemory.suppressedUntil.collectAsStateWithLifecycle()
                val resetDone = stringResource(R.string.settings_echo_reset_done)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = echoOn, role = Role.Switch, onValueChange = settings::setEchoEnabled)
                        .testTag("echo-toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.settings_echo), color = c.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_echo_body), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = echoOn,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedThumbColor = c.onAccent, checkedTrackColor = c.accent),
                    )
                }
                if (hidden.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            app.echoMemory.clear()
                            scope.launch { snackbar.showSnackbar(resetDone) }
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.textPrimary),
                        modifier = Modifier.testTag("echo-reset"),
                    ) { Text(stringResource(R.string.settings_echo_reset)) }
                }
            }

            Section(stringResource(R.string.settings_voice)) {
                val allowSystem by settings.allowSystemSpeech.collectAsStateWithLifecycle()
                Text(stringResource(R.string.settings_voice_body), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = allowSystem, role = Role.Switch, onValueChange = settings::setAllowSystemSpeech)
                        .testTag("voice-system-toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.settings_voice_system), color = c.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.settings_voice_system_body), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = allowSystem,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedThumbColor = c.onAccent, checkedTrackColor = c.accent),
                    )
                }
            }

            Section(stringResource(R.string.settings_backup)) {
                Text(stringResource(R.string.backup_explainer), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                Text(stringResource(R.string.settings_backup_attachments), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Text(
                    stringResource(R.string.backup_last, lastBackup?.let { formatter.format(it) } ?: stringResource(R.string.backup_never)),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { exporter.launch("drop-backup-${LocalDate.now()}.json") },
                        enabled = !vm.busy,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        modifier = Modifier.testTag("backup-export"),
                    ) { Text(stringResource(R.string.backup_export)) }
                    OutlinedButton(
                        onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                        enabled = !vm.busy,
                        modifier = Modifier.testTag("backup-import"),
                    ) { Text(stringResource(R.string.backup_import), color = c.textPrimary) }
                    if (vm.busy) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = c.accentContent, strokeWidth = 2.dp)
                        Text(stringResource(R.string.backup_working), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(stringResource(R.string.backup_import_explainer), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                AutoBackupSection(snackbar)
                TextButton(onClick = onOpenPortability, colors = accentTextButtonColors(), modifier = Modifier.testTag("open-portability")) {
                    Text(stringResource(R.string.settings_open_portability))
                }
            }

            Section(stringResource(R.string.review_title)) {
                val reviewDay by settings.reviewDay.collectAsStateWithLifecycle()
                Text(stringResource(R.string.review_settings_body), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                ReviewDayChips(reviewDay, settings::setReviewDay)
            }

            Section(stringResource(R.string.settings_history)) {
                val count by app.history.observeCount().collectAsStateWithLifecycle(initialValue = 0)
                val chars by app.history.observeStoredChars().collectAsStateWithLifecycle(initialValue = 0L)
                var confirmClear by rememberSaveable { mutableStateOf(false) }
                val cleared = stringResource(R.string.settings_history_cleared)
                Text(
                    pluralStringResource(R.plurals.settings_history_body, count, count, Formatter.formatShortFileSize(context, chars)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textSecondary,
                    modifier = Modifier.testTag("history-summary"),
                )
                if (count > 0) {
                    TextButton(onClick = { confirmClear = true }, colors = destructiveTextButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("history-clear")) {
                        Text(stringResource(R.string.settings_history_clear))
                    }
                }
                if (confirmClear) {
                    AlertDialog(
                        onDismissRequest = { confirmClear = false },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmClear = false
                                scope.launch {
                                    app.history.clearAll()
                                    snackbar.showSnackbar(cleared)
                                }
                            }, colors = destructiveTextButtonColors(), modifier = Modifier.testTag("history-clear-confirm")) { Text(stringResource(R.string.settings_history_clear)) }
                        },
                        dismissButton = { TextButton(onClick = { confirmClear = false }, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_cancel)) } },
                        title = { Text(stringResource(R.string.settings_history_clear_title)) },
                        text = { Text(stringResource(R.string.settings_history_clear_body)) },
                        containerColor = c.surfaceElevated,
                        titleContentColor = c.textPrimary,
                        textContentColor = c.textSecondary,
                    )
                }
            }

            Section(stringResource(R.string.settings_your_data)) {
                listOf(R.string.data_local, R.string.data_no_account, R.string.data_google_backup, R.string.data_device_transfer, R.string.data_loss, R.string.data_backup_private)
                    .forEach { Text("• " + stringResource(it), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary) }
            }

            Section(stringResource(R.string.settings_about)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DropLogoTile(40.dp)
                    Column {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(stringResource(R.string.about_version, vm.appVersion), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                Text(stringResource(R.string.about_description), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onShowWhatsNew != null) {
                        TextButton(onClick = onShowWhatsNew, colors = accentTextButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("show-whats-new")) {
                            Text(stringResource(R.string.settings_whatsnew, vm.appVersion))
                        }
                    }
                    TextButton(onClick = onShowIntro, colors = accentTextButtonColors(), modifier = Modifier.heightIn(min = 48.dp).testTag("show-intro")) {
                        Text(stringResource(R.string.settings_intro))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = DropTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.accentContent)
        content()
        Spacer(Modifier.height(4.dp))
        HorizontalDivider(color = c.border)
    }
}

@Composable
internal fun <T> Options(values: List<T>, selected: T, label: @Composable (T) -> String, tag: (T) -> String, onSelect: (T) -> Unit) {
    val c = DropTheme.colors
    Column(Modifier.selectableGroup()) {
        values.forEach { value ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = value == selected, onClick = { onSelect(value) }, role = Role.RadioButton)
                    .padding(vertical = 6.dp)
                    .testTag(tag(value)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = value == selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.accentContent, unselectedColor = c.textSecondary))
                Text(label(value), modifier = Modifier.padding(start = 12.dp), color = c.textPrimary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewDayChips(selected: Int, onSelect: (Int) -> Unit) {
    val c = DropTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (day in 1..7) {
            FilterChip(
                selected = day == selected,
                onClick = { onSelect(day) },
                label = { Text(DayOfWeek.of(day).getDisplayName(TextStyle.SHORT, locale)) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent, selectedLabelColor = c.onAccent, labelColor = c.textPrimary),
                modifier = Modifier.testTag("review-day-$day"),
            )
        }
    }
}
