package app.drop.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drop.DropApplication
import app.drop.R
import app.drop.backup.AutoBackupOutcome
import app.drop.backup.AutoBackupProblem
import app.drop.backup.AutoBackupSchedule
import app.drop.backup.BackupInterval
import app.drop.backup.KEEP_CHOICES
import app.drop.backup.TreeFolder
import app.drop.ui.notes.rememberTimestampFormatter
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Settings → Backup → Automatic backup. */
@Composable
internal fun AutoBackupSection(snackbar: SnackbarHostState) {
    val c = DropTheme.colors
    val context = LocalContext.current
    val app = context.applicationContext as DropApplication
    val settings = app.settings
    val state by settings.autoBackup.collectAsStateWithLifecycle()
    val formatter = rememberTimestampFormatter()
    var working by remember { mutableStateOf(false) }

    fun report(outcome: AutoBackupOutcome) {
        val text = when (outcome) {
            is AutoBackupOutcome.Done -> context.resources.getQuantityString(R.plurals.backup_exported, outcome.notes, outcome.notes)
            is AutoBackupOutcome.Failed -> context.getString(problemText(outcome.problem))
            AutoBackupOutcome.Off, AutoBackupOutcome.NotDue -> null
        }
        if (text != null) app.appScope.launch(Dispatchers.Main) { snackbar.showSnackbar(text) }
    }

    fun backUpNow() {
        if (working) return
        working = true
        app.appScope.launch(Dispatchers.Main) {
            try {
                report(app.autoBackup.runNow())
            } finally {
                working = false
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val previous = settings.autoBackupState.folder
        runCatching { TreeFolder.keep(context, uri) }
        settings.setAutoBackupFolder(uri.toString(), TreeFolder.displayName(uri.toString()))
        if (previous != null && previous != uri.toString()) TreeFolder.release(context, previous)
        AutoBackupSchedule.sync(context, true)
        backUpNow()
    }

    fun setEnabled(on: Boolean) {
        if (on && state.folder == null) {
            runCatching { folderPicker.launch(null) }
            return
        }
        settings.setAutoBackupEnabled(on)
        AutoBackupSchedule.sync(context, on)
        if (on) app.appScope.launch(Dispatchers.Main) { report(app.autoBackup.runIfDue()) }
    }

    Spacer(Modifier.size(4.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = state.enabled, role = Role.Switch, onValueChange = ::setEnabled)
            .testTag("auto-backup-toggle"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.auto_backup), color = c.textPrimary, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.auto_backup_body), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = state.enabled, onCheckedChange = null, colors = SwitchDefaults.colors(checkedThumbColor = c.onAccent, checkedTrackColor = c.accent))
    }
    if (!state.enabled) return

    Text(
        stringResource(R.string.auto_backup_folder, state.folderName ?: state.folder.orEmpty()),
        color = c.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("auto-backup-folder"),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BackupInterval.entries.forEach { interval ->
            FilterChip(
                selected = state.interval == interval,
                onClick = { settings.setAutoBackupInterval(interval) },
                label = { Text(stringResource(if (interval == BackupInterval.Daily) R.string.auto_backup_daily else R.string.auto_backup_weekly)) },
                colors = chipColors(),
                modifier = Modifier.testTag("auto-backup-${interval.name}"),
            )
        }
    }
    Text(stringResource(R.string.auto_backup_keep), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KEEP_CHOICES.forEach { n ->
            FilterChip(
                selected = state.keep == n,
                onClick = { settings.setAutoBackupKeep(n) },
                label = { Text(pluralStringResource(R.plurals.auto_backup_keep_n, n, n)) },
                colors = chipColors(),
                modifier = Modifier.testTag("auto-backup-keep-$n"),
            )
        }
    }
    val problem = state.problem
    if (problem != null && (state.lastAt == null || (state.problemAt ?: 0) >= state.lastAt!!)) {
        Text(stringResource(problemText(problem)), color = c.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("auto-backup-problem"))
    }
    Text(
        stringResource(R.string.auto_backup_last, state.lastAt?.let { formatter.format(it) } ?: stringResource(R.string.backup_never)),
        color = c.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("auto-backup-last"),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = ::backUpNow, enabled = !working, modifier = Modifier.testTag("auto-backup-now")) {
            Text(stringResource(R.string.auto_backup_now), color = c.textPrimary)
        }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = { runCatching { folderPicker.launch(null) } }, colors = accentTextButtonColors(), modifier = Modifier.testTag("auto-backup-change")) {
            Text(stringResource(R.string.auto_backup_change_folder))
        }
        if (working) CircularProgressIndicator(Modifier.size(20.dp), color = c.accentContent, strokeWidth = 2.dp)
    }
    Text(stringResource(R.string.auto_backup_tip), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
}

private fun problemText(problem: AutoBackupProblem): Int = when (problem) {
    AutoBackupProblem.FolderUnavailable -> R.string.auto_backup_problem_folder
    AutoBackupProblem.WriteFailed -> R.string.auto_backup_problem_write
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = DropTheme.colors.accent,
    selectedLabelColor = DropTheme.colors.onAccent,
    labelColor = DropTheme.colors.textPrimary,
)
