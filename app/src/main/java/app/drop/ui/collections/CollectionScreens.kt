package app.drop.ui.collections

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.drop.DropApplication
import app.drop.R
import app.drop.collections.LibraryFacts
import app.drop.collections.Rule
import app.drop.collections.RuleField
import app.drop.collections.RuleOp
import app.drop.collections.RuleSet
import app.drop.collections.SmartRules
import app.drop.data.ProjectRef
import app.drop.ui.notes.NoteCard
import app.drop.ui.notes.rememberTimestampFormatter
import app.drop.ui.spaces.Confirm
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.dropTextFieldColors
import kotlinx.coroutines.launch

const val COLLECTIONS_TAG = "collections"
const val COLLECTION_TAG = "collection"
const val COLLECTION_EDITOR_TAG = "collection_editor"
const val COLLECTION_NAME_TAG = "collection_name"
const val COLLECTION_PREVIEW_TAG = "collection_preview"
private const val PREVIEW_LIMIT = 8

@Composable
private fun rememberFacts(): LibraryFacts? {
    val app = LocalContext.current.applicationContext as DropApplication
    val facts by remember { app.collections.observeFacts() }.collectAsStateWithLifecycle(initialValue = null)
    return facts
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    val c = DropTheme.colors
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.textPrimary),
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.note_back), tint = c.textPrimary) }
        },
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = { actions() },
    )
}

/** Every collection with what its rules say and how many notes match now. */
@Composable
fun CollectionsScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, onNew: () -> Unit) {
    val c = DropTheme.colors
    val app = LocalContext.current.applicationContext as DropApplication
    val collections by remember { app.collections.observeAll() }.collectAsStateWithLifecycle(initialValue = null)
    val facts = rememberFacts()
    val now = remember(facts) { System.currentTimeMillis() }
    Scaffold(
        modifier = Modifier.testTag(COLLECTIONS_TAG),
        containerColor = c.background,
        topBar = { BackBar(stringResource(R.string.collections_title), onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.collections_new)) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                onClick = onNew,
                containerColor = c.accent,
                contentColor = c.onAccent,
                modifier = Modifier.testTag("collections-new"),
            )
        },
    ) { padding ->
        val list = collections ?: return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Text(stringResource(R.string.collections_explain), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium) }
            if (list.isEmpty()) {
                item { Text(stringResource(R.string.collections_empty), color = c.textPrimary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 16.dp)) }
            }
            items(list, key = { it.id }) { collection ->
                val rules = remember(collection.rules) { RuleSet.decode(collection.rules) }
                val count = remember(rules, facts) { if (rules == null || facts == null) null else SmartRules.evaluate(rules, facts, now).size }
                Surface(
                    onClick = { onOpen(collection.id) },
                    shape = RoundedCornerShape(12.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth().testTag("collection-${collection.id}"),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(collection.name, color = c.textPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (count != null) Text(pluralStringResource(R.plurals.collections_count, count, count), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(
                            if (rules == null) stringResource(R.string.collections_unreadable) else describe(rules),
                            color = c.textSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** The notes a collection's rules match right now. */
@Composable
fun CollectionScreen(collectionId: Long, onBack: () -> Unit, onOpenNote: (Long) -> Unit, onEdit: () -> Unit) {
    val c = DropTheme.colors
    val app = LocalContext.current.applicationContext as DropApplication
    val scope = rememberCoroutineScope()
    val formatter = rememberTimestampFormatter()
    val collection by remember(collectionId) { app.collections.observe(collectionId) }.collectAsStateWithLifecycle(initialValue = null)
    val facts = rememberFacts()
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val current = collection
    val rules = remember(current?.rules) { current?.rules?.let(RuleSet::decode) }
    val notes = remember(rules, facts) { if (rules == null || facts == null) emptyList() else SmartRules.evaluate(rules, facts, System.currentTimeMillis()) }

    Scaffold(
        modifier = Modifier.testTag(COLLECTION_TAG),
        containerColor = c.background,
        topBar = {
            BackBar(current?.name.orEmpty(), onBack) {
                IconButton(onClick = { menu = true }, modifier = Modifier.testTag("collection-menu")) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.note_more), tint = c.textPrimary)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.surfaceElevated) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.collections_edit_rules), color = c.textPrimary) }, onClick = { menu = false; onEdit() }, modifier = Modifier.testTag("collection-edit"))
                    DropdownMenuItem(text = { Text(stringResource(R.string.collections_rename), color = c.textPrimary) }, onClick = { menu = false; renaming = current?.name.orEmpty() }, modifier = Modifier.testTag("collection-rename"))
                    DropdownMenuItem(text = { Text(stringResource(R.string.collections_delete), color = c.error) }, onClick = { menu = false; deleting = true }, modifier = Modifier.testTag("collection-delete"))
                }
            }
        },
    ) { padding ->
        if (current == null) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    if (rules == null) stringResource(R.string.collections_unreadable) else describe(rules),
                    color = c.textSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("collection-rules"),
                )
            }
            if (rules != null && facts != null && notes.isEmpty()) {
                item { Text(stringResource(R.string.collections_no_match), color = c.textPrimary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 16.dp).testTag("collection-empty")) }
            }
            items(notes, key = { it.id }) { note ->
                NoteCard(note, meta = formatter.format(note.updatedAt), onClick = { onOpenNote(note.id) }, modifier = Modifier.testTag("collection-note-${note.id}"))
            }
        }
    }

    renaming?.let { value ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.collections_rename), color = c.textPrimary) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { renaming = it.replace('\n', ' ') },
                    label = { Text(stringResource(R.string.collections_name)) },
                    singleLine = true,
                    colors = dropTextFieldColors(),
                    modifier = Modifier.testTag("collection-rename-field"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renaming = null
                        scope.launch { app.collections.rename(collectionId, value) }
                    },
                    enabled = value.isNotBlank(),
                    colors = accentTextButtonColors(),
                ) { Text(stringResource(R.string.link_dialog_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_cancel)) } },
            containerColor = c.surfaceElevated,
        )
    }
    if (deleting) {
        Confirm(
            title = stringResource(R.string.collections_delete_title),
            body = stringResource(R.string.collections_delete_body, current?.name.orEmpty()),
            confirmLabel = stringResource(R.string.collections_delete),
            destructive = true,
            onConfirm = {
                deleting = false
                scope.launch {
                    app.collections.delete(collectionId)
                    onBack()
                }
            },
            onDismiss = { deleting = false },
        )
    }
}

/** Name and rules of a new or existing collection, with the notes they match below. */
@Composable
fun CollectionEditorScreen(onClose: (Long?) -> Unit, viewModel: CollectionEditorViewModel = viewModel(factory = CollectionEditorViewModel.Factory)) {
    val c = DropTheme.colors
    val app = LocalContext.current.applicationContext as DropApplication
    val facts = rememberFacts()
    val projects by remember { app.database.insightDao().observeProjects() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var confirmDiscard by remember { mutableStateOf(false) }
    val savedId = viewModel.savedId
    LaunchedEffect(savedId) { if (savedId != null) onClose(savedId) }
    val back = { if (viewModel.dirty) confirmDiscard = true else onClose(null) }
    BackHandler(onBack = back)
    val rules = viewModel.rules
    val preview = remember(rules, facts) { if (facts == null) emptyList() else SmartRules.evaluate(rules, facts, System.currentTimeMillis()) }

    Scaffold(
        modifier = Modifier.testTag(COLLECTION_EDITOR_TAG),
        containerColor = c.background,
        topBar = {
            BackBar(stringResource(if (viewModel.isNew) R.string.collections_new else R.string.collections_edit_rules), back) {
                Button(
                    onClick = viewModel::save,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    modifier = Modifier.padding(end = 8.dp).testTag("collection-save"),
                ) { Text(stringResource(R.string.template_save)) }
            }
        },
    ) { padding ->
        if (!viewModel.loaded) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = viewModel.name,
                    onValueChange = viewModel::onNameChange,
                    label = { Text(stringResource(R.string.collections_name)) },
                    singleLine = true,
                    isError = viewModel.nameError,
                    supportingText = if (viewModel.nameError) ({ Text(stringResource(R.string.collections_name_needed)) }) else null,
                    colors = dropTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag(COLLECTION_NAME_TAG),
                )
            }
            item { MatchRow(rules.matchAll, viewModel::setMatchAll) }
            rules.rules.forEachIndexed { index, rule ->
                item(key = "rule-$index") { RuleRow(index, rule, projects, viewModel) }
            }
            if (rules.rules.size < RuleSet.MAX_RULES) {
                item {
                    OutlinedButton(onClick = viewModel::addRule, modifier = Modifier.testTag("collection-add-rule")) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text(stringResource(R.string.collections_add_rule), modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            item {
                Text(describe(rules), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                if (rules.rules.any(SmartRules::isComplete)) {
                    Text(
                        if (preview.isEmpty()) stringResource(R.string.collections_no_match) else pluralStringResource(R.plurals.collections_preview, preview.size, preview.size),
                        color = c.textPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 8.dp).testTag(COLLECTION_PREVIEW_TAG),
                    )
                }
            }
            items(preview.take(PREVIEW_LIMIT), key = { "p${it.id}" }) { note ->
                NoteCard(note, meta = "", onClick = {})
            }
            if (preview.size > PREVIEW_LIMIT) {
                item {
                    val more = preview.size - PREVIEW_LIMIT
                    Text(pluralStringResource(R.plurals.collections_preview_more, more, more), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.template_discard_title), color = c.textPrimary) },
            text = { Text(stringResource(R.string.collections_discard_body), color = c.textSecondary) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onClose(null) }, colors = accentTextButtonColors(), modifier = Modifier.testTag("collection-discard")) {
                    Text(stringResource(R.string.template_discard))
                }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }, colors = accentTextButtonColors()) { Text(stringResource(R.string.template_keep_editing)) } },
            containerColor = c.surfaceElevated,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MatchRow(matchAll: Boolean, onChange: (Boolean) -> Unit) {
    val c = DropTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.collections_match), color = c.textSecondary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(stringResource(R.string.collections_match_all), matchAll, { onChange(true) }, "match-all")
            Chip(stringResource(R.string.collections_match_any), !matchAll, { onChange(false) }, "match-any")
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit, tag: String) {
    val c = DropTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent, selectedLabelColor = c.onAccent, labelColor = c.textPrimary),
        modifier = Modifier.testTag(tag),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleRow(index: Int, rule: Rule, projects: List<ProjectRef>, viewModel: CollectionEditorViewModel) {
    val c = DropTheme.colors
    Surface(shape = RoundedCornerShape(12.dp), color = c.surface, border = BorderStroke(1.dp, c.border), modifier = Modifier.fillMaxWidth().testTag("rule-$index")) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.collections_rule_n, index + 1), color = c.textSecondary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { viewModel.removeRule(index) }, modifier = Modifier.testTag("rule_remove_$index")) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.collections_remove_rule, index + 1), tint = c.textSecondary)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(end = 8.dp)) {
                Picker(stringResource(R.string.collections_field), stringResource(fieldLabel(rule.field)), RuleField.entries, { stringResource(fieldLabel(it)) }, { viewModel.setField(index, it) }, "rule_field_$index")
                Picker(stringResource(R.string.collections_op), stringResource(opLabel(rule.op)), SmartRules.opsFor(rule.field), { stringResource(opLabel(it)) }, { viewModel.setOp(index, it) }, "rule_op_$index")
            }
            Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rule.field == RuleField.Property) {
                    OutlinedTextField(
                        value = rule.property,
                        onValueChange = { viewModel.setProperty(index, it) },
                        label = { Text(stringResource(R.string.prop_name)) },
                        singleLine = true,
                        colors = dropTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("rule_property_$index"),
                    )
                }
                when {
                    rule.op == RuleOp.Is -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmartRules.choicesFor(rule.field).forEach { v -> Chip(stringResource(choiceLabel(v)), rule.value == v, { viewModel.setValue(index, v) }, "rule_choice_${index}_$v") }
                    }
                    rule.op == RuleOp.InProject || rule.op == RuleOp.NotInProject -> if (projects.isEmpty()) {
                        Text(stringResource(R.string.collections_no_projects), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    } else {
                        val current = projects.firstOrNull { it.uuid == rule.value }?.name
                            ?: if (rule.value.isEmpty()) stringResource(R.string.collections_choose) else stringResource(R.string.collections_missing_project)
                        Picker(stringResource(R.string.collections_project), current, projects, { it.name }, { viewModel.setValue(index, it.uuid) }, "rule_project_$index")
                    }
                    rule.op == RuleOp.WithinDays || rule.op == RuleOp.OlderThanDays -> OutlinedTextField(
                        value = rule.value,
                        onValueChange = { v -> viewModel.setValue(index, v.filter(Char::isDigit).take(5)) },
                        label = { Text(stringResource(R.string.collections_days)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = dropTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("rule_value_$index"),
                    )
                    rule.op in setOf(RuleOp.Contains, RuleOp.NotContains, RuleOp.Equals, RuleOp.NotEquals, RuleOp.GreaterThan, RuleOp.LessThan) -> OutlinedTextField(
                        value = rule.value,
                        onValueChange = { viewModel.setValue(index, it) },
                        label = { Text(stringResource(if (rule.op == RuleOp.GreaterThan || rule.op == RuleOp.LessThan) R.string.collections_value_compare else R.string.prop_value)) },
                        singleLine = true,
                        colors = dropTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("rule_value_$index"),
                    )
                    else -> Unit
                }
            }
        }
    }
}

/** A labelled button that opens a list of [options]. */
@Composable
private fun <T> Picker(label: String, current: String, options: List<T>, optionLabel: @Composable (T) -> String, onPick: (T) -> Unit, tag: String) {
    val c = DropTheme.colors
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.testTag(tag)) { Text(current, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = c.surfaceElevated) {
                options.forEach { option ->
                    val text = optionLabel(option)
                    DropdownMenuItem(
                        text = { Text(text, color = c.textPrimary) },
                        onClick = {
                            open = false
                            onPick(option)
                        },
                        modifier = Modifier.testTag("$tag-option"),
                    )
                }
            }
        }
    }
}

/** "All of: Title contains trip · Pinned is Yes", or that there are no complete rules yet. */
@Composable
fun describe(rules: RuleSet): String {
    val parts = rules.rules.filter(SmartRules::isComplete).map { ruleSummary(it) }
    if (parts.isEmpty()) return stringResource(R.string.collections_no_rules)
    return stringResource(if (rules.matchAll) R.string.collections_summary_all else R.string.collections_summary_any, parts.joinToString(" · "))
}

@Composable
private fun ruleSummary(r: Rule): String {
    val field = if (r.field == RuleField.Property) r.property else stringResource(fieldLabel(r.field))
    val value = when {
        r.op == RuleOp.Is -> stringResource(choiceLabel(r.value))
        r.field == RuleField.Project && r.value.isNotEmpty() -> projectName(r.value)
        else -> r.value
    }
    return listOf(field, stringResource(opLabel(r.op)), value).filter { it.isNotBlank() }.joinToString(" ")
}

@Composable
private fun projectName(uuid: String): String {
    val app = LocalContext.current.applicationContext as DropApplication
    val projects by remember { app.database.insightDao().observeProjects() }.collectAsStateWithLifecycle(initialValue = null)
    val list = projects ?: return ""
    return list.firstOrNull { it.uuid == uuid }?.name ?: stringResource(R.string.collections_missing_project)
}

fun fieldLabel(f: RuleField): Int = when (f) {
    RuleField.Text -> R.string.rule_field_text
    RuleField.Title -> R.string.rule_field_title
    RuleField.Kind -> R.string.rule_field_kind
    RuleField.TaskState -> R.string.rule_field_task
    RuleField.Pinned -> R.string.rule_field_pinned
    RuleField.Project -> R.string.rule_field_project
    RuleField.Created -> R.string.rule_field_created
    RuleField.Updated -> R.string.rule_field_updated
    RuleField.Attachment -> R.string.rule_field_attachment
    RuleField.Reminder -> R.string.rule_field_reminder
    RuleField.Links -> R.string.rule_field_links
    RuleField.Property -> R.string.rule_field_property
}

fun opLabel(o: RuleOp): Int = when (o) {
    RuleOp.Contains -> R.string.rule_op_contains
    RuleOp.NotContains -> R.string.rule_op_not_contains
    RuleOp.IsEmpty -> R.string.rule_op_empty
    RuleOp.Is -> R.string.rule_op_is
    RuleOp.InProject -> R.string.rule_op_in
    RuleOp.NotInProject -> R.string.rule_op_not_in
    RuleOp.NoProject -> R.string.rule_op_none
    RuleOp.AnyProject -> R.string.rule_op_any
    RuleOp.WithinDays -> R.string.rule_op_within_days
    RuleOp.OlderThanDays -> R.string.rule_op_older_than_days
    RuleOp.Exists -> R.string.rule_op_exists
    RuleOp.Missing -> R.string.rule_op_missing
    RuleOp.Equals -> R.string.rule_op_eq
    RuleOp.NotEquals -> R.string.rule_op_neq
    RuleOp.GreaterThan -> R.string.rule_op_gt
    RuleOp.LessThan -> R.string.rule_op_lt
    RuleOp.IsTrue -> R.string.rule_op_is_true
    RuleOp.IsFalse -> R.string.rule_op_is_false
}

fun choiceLabel(v: String): Int = when (v) {
    "note" -> R.string.rule_choice_note
    "task" -> R.string.rule_choice_task
    "link" -> R.string.rule_choice_link
    "open" -> R.string.rule_choice_open
    "done" -> R.string.rule_choice_done
    "true" -> R.string.prop_yes
    else -> R.string.prop_no
}
